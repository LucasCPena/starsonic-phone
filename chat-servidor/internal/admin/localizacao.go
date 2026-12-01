package admin

import (
	"fmt"
	"log/slog"
	"net/http"
	"net/url"
	"strings"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/expediente"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/localizacao"
)

// A localização dos motoristas na página da empresa: o cartão que liga e desliga e guarda o expediente, a marca
// "Manda a localização" de cada pessoa, a marca "Mostra o mapa" de cada computador e o celular entre os aparelhos.
// Os textos são os do quadro "Starsonic — localização". A página nunca mostra onde uma pessoa está: só há quanto
// tempo chegou a posição do celular dela. Sem o serviço (Deps.Localizacao nil), nada disto existe.
//
// Toda rota confirma no banco primeiro e só depois apaga da memória e avisa: a rota da posição do celular grava e
// confere o banco de novo (Servico.Conferir), e isso só vale se quem muda o banco confirma antes de apagar.

// Os textos da página de erro de um expediente que não vale.
const (
	tituloExpedienteInvalido = "Expediente inválido"
	textoExpedienteInvalido  = "Confira os horários do expediente: use horas e minutos, como 08:00, " +
		"e um início diferente do fim."
)

// diasDaSemana são os nomes dos dias, na ordem do time.Weekday (0 é o domingo).
var diasDaSemana = [7]string{"Domingo", "Segunda-feira", "Terça-feira", "Quarta-feira", "Quinta-feira", "Sexta-feira",
	"Sábado"}

// nomesDosFusos são os nomes dos fusos aceitos, na ordem do quadro. O − é o sinal de menos (U+2212).
var nomesDosFusos = []struct{ Valor, Nome string }{
	{"America/Sao_Paulo", "Brasília (UTC−3)"},
	{"America/Noronha", "Fernando de Noronha (UTC−2)"},
	{"America/Manaus", "Manaus (UTC−4)"},
	{"America/Rio_Branco", "Rio Branco (UTC−5)"},
}

// linhaDia é um dia do expediente no formulário. Um dia sem expediente leva o horário padrão nos campos, que ficam
// escondidos até a caixa ser marcada.
type linhaDia struct {
	Indice      int
	Nome        string
	Minusculo   string // para o leitor de tela: "Início, segunda-feira"
	Marcado     bool
	Inicio, Fim string
}

type opcaoFuso struct {
	Valor, Nome string
	Escolhido   bool
}

// quadroExpediente é o expediente do cartão: aparece quando a empresa já ligou a localização alguma vez.
type quadroExpediente struct {
	Dias  []linhaDia
	Fusos []opcaoFuso
}

type cartaoLocalizacao struct {
	Ligada     bool
	Expediente *quadroExpediente // nil enquanto a empresa nunca ligou a localização
}

// marcaPessoa é a marca "Manda a localização" de uma pessoa e, quando cabe, a linha de estado dela.
type marcaPessoa struct {
	Acao   string
	Manda  bool
	Estado string // vazio: sem linha de estado
}

// marcaMapa é a marca "Mostra o mapa" de um computador.
type marcaMapa struct {
	Acao   string
	Mostra bool
}

// cartaoDaLocalizacao monta o cartão da empresa. O expediente que a empresa nunca teve não aparece.
func cartaoDaLocalizacao(e banco.Empresa) *cartaoLocalizacao {
	c := &cartaoLocalizacao{Ligada: e.Localizacao}
	if e.Expediente == nil {
		return c
	}
	q := &quadroExpediente{}
	padrao := expediente.Padrao().Dias[time.Monday]
	for i, nome := range diasDaSemana {
		d := linhaDia{Indice: i, Nome: nome, Minusculo: strings.ToLower(nome), Inicio: padrao.Inicio, Fim: padrao.Fim}
		if t := e.Expediente.Dias[i]; t != nil {
			d.Marcado, d.Inicio, d.Fim = true, t.Inicio, t.Fim
		}
		q.Dias = append(q.Dias, d)
	}
	for _, f := range nomesDosFusos {
		q.Fusos = append(q.Fusos, opcaoFuso{Valor: f.Valor, Nome: f.Nome, Escolhido: f.Valor == e.Expediente.Fuso})
	}
	c.Expediente = q
	return c
}

// estadoDaLocalizacao é a linha de estado de uma pessoa marcada, com a localização da empresa ligada: um destes,
// nesta ordem. Nunca diz o lugar. Fora do expediente (dentro false) não há posição, mesmo que a varredura ainda não
// a tenha apagado da memória: é o que os mapas também mostram.
func estadoDaLocalizacao(p banco.PessoaComComputadores, memoria map[int64]localizacao.Dado, agora time.Time,
	dentro bool) string {
	if p.PausadaEm != 0 {
		return "pausada pelo gerente"
	}
	if d, ok := memoria[p.ID]; ok && dentro && d.Posicao != nil {
		return "posição " + ha(agora.Sub(d.Chegou))
	}
	return "sem posição"
}

// lerMarca lê o campo de uma marca: "1" é marcada, "0" é desmarcada. A marca do formulário manda o "0" escondido e,
// marcada, o "1" depois dele: vale o último valor. Qualquer outra coisa não é um pedido.
func lerMarca(f url.Values, campo string) (marcada, ok bool) {
	v := f[campo]
	if len(v) == 0 {
		return false, false
	}
	switch v[len(v)-1] {
	case "1":
		return true, true
	case "0":
		return false, true
	}
	return false, false
}

func (p *painel) pedidoInvalido(w http.ResponseWriter, s sessao) {
	p.erro(w, s, http.StatusBadRequest, "Pedido inválido", "O pedido não está completo. Volte e tente de novo.")
}

// POST /admin/empresas/{id}/localizacao: liga (ligar=1) ou desliga (ligar=0) a localização da empresa. Ao desligar,
// as posições da empresa saem da memória (a memória, e não a empresa: o banco.ApagarEmpresa apaga a empresa). Os
// mapas abertos leem de novo nos dois casos.
func (p *painel) ligarLocalizacao(w http.ResponseWriter, r *http.Request, s sessao) {
	id, ok := idDe(r, "id")
	if !ok {
		p.naoEncontrada(w, r, s)
		return
	}
	ligar, ok := lerMarca(r.PostForm, "ligar")
	if !ok {
		p.pedidoInvalido(w, s)
		return
	}
	if err := p.banco.LigarLocalizacao(r.Context(), id, ligar); err != nil {
		p.erroDoBanco(w, r, s, err)
		return
	}
	if !ligar {
		p.localizacao.Memoria().ApagarEmpresa(id)
	}
	p.localizacao.MudouEmpresa(r.Context(), id, nil)
	slog.Info("admin: localização da empresa", "usuario", s.Usuario, "empresa", id, "ligada", ligar)
	http.Redirect(w, r, enderecoEmpresa(id), http.StatusSeeOther)
}

// lerExpediente lê o formulário do expediente: dia_<0..6>=on marca o dia, e inicio_<0..6> e fim_<0..6> são os
// horários dele ("HH:MM"); os de um dia sem marca não contam. O que não vale (um horário fora do formato, um início
// igual ao fim, um fuso fora da lista) devolve false.
func lerExpediente(f url.Values) (expediente.Expediente, bool) {
	e := expediente.Expediente{Fuso: f.Get("fuso")}
	for d := range e.Dias {
		if f.Get(fmt.Sprintf("dia_%d", d)) != "on" {
			continue
		}
		e.Dias[d] = &expediente.Turno{
			Inicio: strings.TrimSpace(f.Get(fmt.Sprintf("inicio_%d", d))),
			Fim:    strings.TrimSpace(f.Get(fmt.Sprintf("fim_%d", d))),
		}
	}
	return e, e.Validar() == nil
}

// POST /admin/empresas/{id}/expediente: guarda o expediente. Um que não vale mostra a página de erro e não muda nada.
func (p *painel) guardarExpediente(w http.ResponseWriter, r *http.Request, s sessao) {
	e, ok := p.empresaDoCaminho(w, r, s)
	if !ok {
		return
	}
	novo, ok := lerExpediente(r.PostForm)
	if !ok {
		p.erro(w, s, http.StatusBadRequest, tituloExpedienteInvalido, textoExpedienteInvalido)
		return
	}
	if err := p.banco.GuardarExpediente(r.Context(), e.ID, novo); err != nil {
		p.erroDoBanco(w, r, s, err)
		return
	}
	p.localizacao.MudouEmpresa(r.Context(), e.ID, nil)
	slog.Info("admin: expediente guardado", "usuario", s.Usuario, "empresa", e.ID, "fuso", novo.Fuso)
	http.Redirect(w, r, enderecoEmpresa(e.ID), http.StatusSeeOther)
}

// POST /admin/empresas/{id}/pessoas/{pid}/localizacao: marca (manda=1) ou desmarca (manda=0) a pessoa como quem manda
// a localização. Sem a marca, a posição dela sai da memória e os mapas recebem o motoristaSaiu (o ApagarPessoa não
// avisaria de quem deixou de ser motorista). Com a marca, os mapas leem de novo.
func (p *painel) marcarManda(w http.ResponseWriter, r *http.Request, s sessao) {
	id, ok1 := idDe(r, "id")
	pid, ok2 := idDe(r, "pid")
	if !ok1 || !ok2 {
		p.naoEncontrada(w, r, s)
		return
	}
	manda, ok := lerMarca(r.PostForm, "manda")
	if !ok {
		p.pedidoInvalido(w, s)
		return
	}
	if err := p.banco.MarcarManda(r.Context(), id, pid, manda); err != nil {
		p.erroDoBanco(w, r, s, err)
		return
	}
	if manda {
		p.localizacao.MudouEmpresa(r.Context(), id, nil)
	} else {
		p.localizacao.PessoaSaiu(r.Context(), id, pid)
	}
	slog.Info("admin: pessoa que manda a localização", "usuario", s.Usuario, "empresa", id, "pessoa", pid, "manda", manda)
	http.Redirect(w, r, enderecoEmpresa(id), http.StatusSeeOther)
}

// POST /admin/empresas/{id}/computadores/{cid}/mapa: marca (mostra=1) ou desmarca (mostra=0) o computador para mostrar
// o mapa. Um celular, um computador de outra empresa, um que não existe ou que saiu é a página "não encontrada". O
// computador que perde a marca também recebe o aviso, para saber que perdeu o mapa.
func (p *painel) marcarMapa(w http.ResponseWriter, r *http.Request, s sessao) {
	id, ok1 := idDe(r, "id")
	cid, ok2 := idDe(r, "cid")
	if !ok1 || !ok2 {
		p.naoEncontrada(w, r, s)
		return
	}
	mostra, ok := lerMarca(r.PostForm, "mostra")
	if !ok {
		p.pedidoInvalido(w, s)
		return
	}
	if err := p.banco.MarcarMapa(r.Context(), id, cid, mostra); err != nil {
		p.erroDoBanco(w, r, s, err)
		return
	}
	var tambem []int64
	if !mostra {
		tambem = []int64{cid} // o MarcarMapa só deu certo para um computador da empresa: o id é de confiança
	}
	p.localizacao.MudouEmpresa(r.Context(), id, tambem)
	slog.Info("admin: computador que mostra o mapa", "usuario", s.Usuario, "empresa", id, "computador", cid,
		"mostra", mostra)
	http.Redirect(w, r, enderecoEmpresa(id), http.StatusSeeOther)
}
