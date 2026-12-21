package api

import (
	"context"
	"log/slog"
	"slices"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/aviso"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
)

// Avisos é quem leva os envios à Apple: o *aviso.Apple, ou o falso dos testes.
type Avisos interface {
	Enfileirar(aviso.Envio) bool
}

// paradaPorAmbiente é o que o *aviso.Apple tem a mais: diz se a Apple recusou a chave num ambiente.
type paradaPorAmbiente interface {
	Parada(ambiente string) bool
}

const tamanhoDaFilaDoIphone = 1000

// trabalhoDoIphone é o que um pedido deixa para a fila: o pedido só põe o trabalho na fila, e o laço consulta o
// banco, monta os envios e passa à Apple, fora do caminho do pedido.
type trabalhoDoIphone struct {
	tipo aviso.Tipo

	// Mensagem: a mensagem nova, com a empresa, a conversa e quem escreveu.
	empresaID, autorID, conversaID int64
	mensagem                       banco.Mensagem

	// Numero (o lido) e ComputadorNovo: a pessoa e o aparelho que marcou ou que entrou.
	pessoaID, computadorID int64
	outros                 []int64 // ComputadorNovo: os outros aparelhos da pessoa
	nomeDoComputador       string  // ComputadorNovo: o nome do aparelho novo
}

// filaDoIphone é a fila dos trabalhos do aviso do iPhone: um canal e um só laço, na ordem dos pedidos. Uma fila nil
// (sem o Deps.Aviso) não faz nada.
type filaDoIphone struct {
	banco  *banco.Banco
	avisos Avisos
	ch     chan trabalhoDoIphone

	recusados int // os envios do trabalho da vez que a Apple não aceitou; só o laço mexe nele
}

// novaFilaDoIphone sobe a fila e o laço dela, até o ctx acabar. Sem avisos, devolve nil.
func novaFilaDoIphone(ctx context.Context, b *banco.Banco, av Avisos) *filaDoIphone {
	if av == nil {
		return nil
	}
	if ctx == nil {
		ctx = context.Background()
	}
	f := &filaDoIphone{banco: b, avisos: av, ch: make(chan trabalhoDoIphone, tamanhoDaFilaDoIphone)}
	go f.rodar(ctx)
	return f
}

func (f *filaDoIphone) por(t trabalhoDoIphone) {
	if f == nil {
		return
	}
	select {
	case f.ch <- t:
	default:
		slog.Warn("aviso do iPhone: fila cheia, trabalho descartado")
	}
}

// mensagem põe na fila o aviso da mensagem nova (de texto ou de arquivo).
func (f *filaDoIphone) mensagem(empresaID, autorID, conversaID int64, m banco.Mensagem) {
	if m.Tipo == "aviso" {
		return
	}
	f.por(trabalhoDoIphone{tipo: aviso.Mensagem, empresaID: empresaID, autorID: autorID, conversaID: conversaID,
		mensagem: m})
}

// lida põe na fila o número novo da pessoa, para os iPhones dela menos o aparelho que marcou.
func (f *filaDoIphone) lida(pessoaID, computadorID int64) {
	f.por(trabalhoDoIphone{tipo: aviso.Numero, pessoaID: pessoaID, computadorID: computadorID})
}

// computadorNovo põe na fila o aviso do computador novo, para os outros iPhones da pessoa.
func (f *filaDoIphone) computadorNovo(pessoaID int64, outros []int64, nome string) {
	f.por(trabalhoDoIphone{tipo: aviso.ComputadorNovo, pessoaID: pessoaID, outros: slices.Clone(outros),
		nomeDoComputador: nome})
}

func (f *filaDoIphone) rodar(ctx context.Context) {
	for {
		select {
		case <-ctx.Done():
			return
		case t := <-f.ch:
			if f.parada() {
				continue // a Apple já disse no log que parou; o trabalho nem consulta o banco
			}
			f.recusados = 0
			var n int
			var err error
			switch t.tipo {
			case aviso.Mensagem:
				n, err = f.daMensagem(ctx, t)
			case aviso.Numero:
				n, err = f.doLido(ctx, t)
			case aviso.ComputadorNovo:
				n, err = f.doComputadorNovo(ctx, t)
			}
			if err != nil {
				slog.Error("aviso do iPhone: o banco falhou", "erro", err)
			} else if n > 0 {
				slog.Info("aviso do iPhone: envios", "tipo", int(t.tipo), "mensagem", t.mensagem.ID, "envios", n)
			}
			if f.recusados > 0 {
				// Uma linha por trabalho, e não por aparelho: com a fila da Apple cheia, o log não enche junto.
				slog.Warn("aviso do iPhone: envios recusados", "tipo", int(t.tipo), "mensagem", t.mensagem.ID,
					"recusados", f.recusados)
			}
		}
	}
}

// parada diz se a Apple parou os dois ambientes: então nenhum envio sairia.
func (f *filaDoIphone) parada() bool {
	p, ok := f.avisos.(paradaPorAmbiente)
	return ok && p.Parada("producao") && p.Parada("teste")
}

// enfileirar passa o envio à Apple e diz se foi; o que não foi conta nos recusados do trabalho.
func (f *filaDoIphone) enfileirar(e aviso.Envio) int {
	if f.avisos.Enfileirar(e) {
		return 1
	}
	f.recusados++
	return 0
}

func envioDoRegistro(r banco.RegistroDoAviso, tipo aviso.Tipo) aviso.Envio {
	return aviso.Envio{ComputadorID: r.ComputadorID, Token: r.Token, Ambiente: r.Ambiente, Chave: r.Chave, Tipo: tipo}
}

func (f *filaDoIphone) daMensagem(ctx context.Context, t trabalhoDoIphone) (int, error) {
	// Quem estava na conversa quando a mensagem foi escrita: quem entrou depois não recebe, mesmo com a fila atrasada.
	pessoas, err := f.banco.PessoasParaAvisar(ctx, t.conversaID, t.mensagem.CriadaEm)
	if err != nil {
		return 0, err
	}
	pessoas = slices.DeleteFunc(pessoas, func(p int64) bool { return p == t.autorID })
	regs, err := f.banco.AvisosDasPessoas(ctx, pessoas)
	if err != nil || len(regs) == 0 {
		return 0, err
	}
	conv, err := f.banco.Conversa(ctx, t.empresaID, t.autorID, t.conversaID)
	if err != nil {
		return 0, err
	}
	autor := ""
	if t.mensagem.Autor != nil {
		autor = t.mensagem.Autor.Nome
	}
	titulo, texto := tituloDoAviso(conv.Tipo, conv.Nome, autor), textoDoAviso(t.mensagem)
	numeros := map[int64]int{}
	n := 0
	for _, r := range regs {
		numero, ok := numeros[r.PessoaID]
		if !ok {
			if numero, err = f.banco.NaoLidasDaPessoa(ctx, r.PessoaID); err != nil {
				return n, err
			}
			numeros[r.PessoaID] = numero
		}
		var e aviso.Envio
		if r.NaoPerturbe {
			e = envioDoRegistro(r, aviso.Numero)
		} else {
			e = envioDoRegistro(r, aviso.Mensagem)
			e.Conversa, e.Mensagem, e.Titulo, e.Texto = t.conversaID, t.mensagem.ID, titulo, texto
		}
		e.Numero = numero
		n += f.enfileirar(e)
	}
	return n, nil
}

func (f *filaDoIphone) doLido(ctx context.Context, t trabalhoDoIphone) (int, error) {
	regs, err := f.banco.AvisosDasPessoas(ctx, []int64{t.pessoaID})
	if err != nil {
		return 0, err
	}
	regs = slices.DeleteFunc(regs, func(r banco.RegistroDoAviso) bool { return r.ComputadorID == t.computadorID })
	if len(regs) == 0 {
		return 0, nil
	}
	numero, err := f.banco.NaoLidasDaPessoa(ctx, t.pessoaID)
	if err != nil {
		return 0, err
	}
	n := 0
	for _, r := range regs {
		e := envioDoRegistro(r, aviso.Numero)
		e.Numero = numero
		n += f.enfileirar(e)
	}
	return n, nil
}

func (f *filaDoIphone) doComputadorNovo(ctx context.Context, t trabalhoDoIphone) (int, error) {
	regs, err := f.banco.AvisosDasPessoas(ctx, []int64{t.pessoaID})
	if err != nil {
		return 0, err
	}
	n := 0
	for _, r := range regs {
		if r.NaoPerturbe || !slices.Contains(t.outros, r.ComputadorID) {
			continue
		}
		e := envioDoRegistro(r, aviso.ComputadorNovo)
		e.Titulo, e.Texto = aviso.TituloGenerico, textoDoComputadorNovo(t.nomeDoComputador)
		n += f.enfileirar(e)
	}
	return n, nil
}
