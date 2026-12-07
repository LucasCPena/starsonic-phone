package agenda

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

// O leitor lê a planilha de cada empresa com link e guarda a lista no banco. Os logs dele levam só o id da empresa, o
// tipo do link (NomeDoTipo), a quantidade de contatos e o tipo do erro (num pânico, também o lugar no código): nunca o
// link, um nome, um número ou uma observação.

// Os tipos de erro guardados no banco (banco.ListaDeContatos.Erro).
const (
	ErroLink       = "link"
	ErroFechado    = "fechado"
	ErroEndereco   = "endereco" // o leitor recusou o endereço da conexão: um endereço interno ou desta máquina
	ErroSemConexao = "conexao"
	ErroGrande     = "grande"
	ErroIlegivel   = "ilegivel"
)

// TextoDoErro é o texto do erro para a página da empresa, os mesmos do app do PC; vazio para um tipo que não é nenhum
// desses. O endereço recusado tem o texto do link fechado.
func TextoDoErro(erro string) string {
	switch erro {
	case ErroLink:
		return "Use um link https://."
	case ErroFechado, ErroEndereco:
		return "Não consegui abrir o link. Confira se a planilha está compartilhada para qualquer pessoa com o link."
	case ErroSemConexao:
		return "Sem conexão com a planilha. Fica a última lista."
	case ErroGrande:
		return "A planilha é grande demais (o máximo é 10.000 contatos)."
	case ErroIlegivel:
		return "Não consegui ler a planilha. Ela precisa das colunas Nome e Número."
	}
	return ""
}

// maxLeiturasJuntas é quantas planilhas o leitor lê de uma vez, somando todas as empresas.
const maxLeiturasJuntas = 4

// Os limites e os intervalos do leitor. São variáveis para os testes poderem encurtar.
var (
	// maxJSON é o maior JSON de uma lista: uma lista maior vale como grande demais.
	maxJSON = 16 << 20
	// intervaloDaLeitura é de quanto em quanto tempo o leitor lê a planilha de cada empresa, contado da última
	// tentativa (de qualquer leitura).
	intervaloDaLeitura = 15 * time.Minute
	// intervaloDaVarredura é de quanto em quanto tempo o Rodar procura as empresas cuja leitura venceu.
	intervaloDaVarredura = time.Minute
	// lerPlanilha é o LerPlanilha das leituras. É uma variável para o teste poder pôr uma que entra em pânico.
	lerPlanilha = LerPlanilha
)

// Config é o que o NovoLeitor usa.
type Config struct {
	Banco   *banco.Banco
	Relogio tempo.Relogio // nil vale o do sistema
	Versao  string        // a do servidor, para o User-Agent
	Teste   bool          // o modo de teste: também o http://127.0.0.1
	Avisos  Avisos        // quem leva o aviso da lista aos celulares; nil: sem avisos
}

// Avisos leva um evento aos computadores (PCs e celulares) com os ids dados. O *eventos.Hub cumpre.
type Avisos interface {
	ParaComputadores(ids []int64, ev any)
}

// TipoDaLista é o tipo do evento que avisa os celulares de que a lista da empresa mudou.
const TipoDaLista = "listaDeContatos"

// EventoDaLista é o aviso aos celulares da empresa: a versão da lista guardada agora, ou "" quando a empresa ficou
// sem lista. O celular confere a lista com o pedido de sempre.
type EventoDaLista struct {
	Tipo   string `json:"tipo"`
	Versao string `json:"versao"`
}

// Leitor lê as planilhas das empresas: uma leitura por vez em cada empresa e no máximo maxLeiturasJuntas de uma vez,
// somando todas. É seguro entre goroutines.
type Leitor struct {
	banco   *banco.Banco
	rel     tempo.Relogio
	versao  string
	teste   bool
	avisos  Avisos
	cliente *http.Client
	vagas   chan struct{} // as vagas das leituras (maxLeiturasJuntas)
	// ctx é o das leituras; o Parar o cancela.
	ctx      context.Context
	cancelar context.CancelFunc

	mu     sync.Mutex
	acabou *sync.Cond // avisa o Esperar quando uma empresa sai de leituras
	parado bool
	// leituras são as empresas com uma leitura aberta ou esperando a vez. O valor diz se um Pedir chegou no meio dela:
	// a empresa é lida de novo, uma vez, quando ela acaba.
	leituras map[int64]bool
	// ultima é quando a última tentativa de cada empresa começou, no relógio do leitor. Ela some com o processo: na
	// partida, todas as empresas com link são lidas.
	ultima map[int64]time.Time
}

// NovoLeitor cria o leitor, sem nenhuma leitura. As leituras começam com o Pedir, o Varrer ou o Rodar.
func NovoLeitor(c Config) *Leitor {
	if c.Relogio == nil {
		c.Relogio = tempo.Real()
	}
	ctx, cancelar := context.WithCancel(context.Background())
	l := &Leitor{banco: c.Banco, rel: c.Relogio, versao: c.Versao, teste: c.Teste, avisos: c.Avisos,
		cliente: novoCliente(c.Teste), vagas: make(chan struct{}, maxLeiturasJuntas), ctx: ctx, cancelar: cancelar,
		leituras: map[int64]bool{},
		ultima:   map[int64]time.Time{}}
	l.acabou = sync.NewCond(&l.mu)
	return l
}

// Pedir pede a leitura da planilha da empresa e volta na hora. Com uma leitura da empresa aberta (ou esperando a vez),
// a empresa é lida de novo quando ela acaba, uma vez só, por mais pedidos que cheguem no meio. Depois do Parar, não faz
// nada.
func (l *Leitor) Pedir(empresaID int64) {
	l.mu.Lock()
	defer l.mu.Unlock()
	l.pedir(empresaID)
}

// pedir é o Pedir, com l.mu travado.
func (l *Leitor) pedir(empresaID int64) {
	if l.parado {
		return
	}
	if _, aberta := l.leituras[empresaID]; aberta {
		l.leituras[empresaID] = true
		return
	}
	l.leituras[empresaID] = false
	go l.ler(empresaID)
}

// Lendo diz se a empresa tem uma leitura aberta ou esperando a vez: a página mostra "Lendo a planilha…".
func (l *Leitor) Lendo(empresaID int64) bool {
	l.mu.Lock()
	defer l.mu.Unlock()
	_, aberta := l.leituras[empresaID]
	return aberta
}

// Varrer pede a leitura das empresas com link cuja última tentativa começou há intervaloDaLeitura ou mais, ou que
// ainda não tiveram nenhuma. As que já têm uma leitura aberta ou esperando a vez ficam como estão.
func (l *Leitor) Varrer(ctx context.Context) {
	ids, err := l.banco.EmpresasComLista(ctx)
	if err != nil {
		if ctx.Err() == nil {
			slog.Warn("lista da empresa: varrer", "erro", "banco")
		}
		return
	}
	agora := l.rel.Agora()
	l.mu.Lock()
	defer l.mu.Unlock()
	for _, id := range ids {
		if _, aberta := l.leituras[id]; aberta {
			continue
		}
		if ultima, tentou := l.ultima[id]; tentou && agora.Sub(ultima) < intervaloDaLeitura {
			continue
		}
		l.pedir(id)
	}
}

// Rodar chama o Varrer na partida e a cada intervaloDaVarredura, até o ctx acabar; aí chama o Parar e volta depois
// dele.
func (l *Leitor) Rodar(ctx context.Context) {
	defer l.Parar()
	t := time.NewTicker(intervaloDaVarredura)
	defer t.Stop()
	l.Varrer(ctx)
	for {
		select {
		case <-ctx.Done():
			return
		case <-t.C:
			l.Varrer(ctx)
		}
	}
}

// Esperar espera as leituras abertas, e as pedidas de novo no meio delas, acabarem.
func (l *Leitor) Esperar() {
	l.mu.Lock()
	defer l.mu.Unlock()
	for len(l.leituras) > 0 {
		l.acabou.Wait()
	}
}

// Parar cancela as leituras abertas (elas não gravam nada) e espera elas acabarem. Depois dele, o Pedir não faz nada.
func (l *Leitor) Parar() {
	l.mu.Lock()
	l.parado = true
	l.mu.Unlock()
	l.cancelar()
	l.Esperar()
}

// ler faz as leituras da empresa: a pedida e, enquanto um Pedir chegar no meio, mais uma. Cada uma espera uma das
// vagas.
func (l *Leitor) ler(empresaID int64) {
	for {
		select {
		case l.vagas <- struct{}{}:
			l.lerUmaVez(empresaID)
			<-l.vagas
		case <-l.ctx.Done():
		}
		l.mu.Lock()
		if l.leituras[empresaID] && !l.parado {
			l.leituras[empresaID] = false
			l.mu.Unlock()
			continue
		}
		delete(l.leituras, empresaID)
		l.acabou.Broadcast()
		l.mu.Unlock()
		return
	}
}

// lerUmaVez lê a planilha da empresa e guarda a lista ou, se a leitura falha, o tipo do erro, com a última lista como
// estava. A gravação só vale se o link guardado ainda é o lido no começo: com o link trocado ou tirado no meio, nada
// se grava. A leitura cancelada pelo Parar também não grava nada. Um pânico na leitura não passa daqui
// (depoisDoPanico): o ler segue, e as outras empresas e as próximas leituras também.
func (l *Leitor) lerUmaVez(empresaID int64) {
	ctx := l.ctx
	if ctx.Err() != nil {
		return
	}
	link, leuOLink := "", false // o link lido no começo: o erro de um pânico vai para ele
	defer func() {
		if recover() != nil {
			l.depoisDoPanico(ctx, empresaID, link, leuOLink)
		}
	}()
	l.mu.Lock()
	l.ultima[empresaID] = l.rel.Agora()
	l.mu.Unlock()
	lista, temLink, err := l.banco.ListaDaEmpresa(ctx, empresaID)
	if err != nil {
		l.avisarErroDoBanco(ctx, empresaID)
		return
	}
	if !temLink {
		return
	}
	link, leuOLink = lista.Link, true
	fonte, ok := FonteDe(link, l.teste)
	if !ok {
		l.guardarErro(ctx, empresaID, link, "", ErroLink)
		return
	}
	contatos, quantos, erro := l.lerDoEndereco(ctx, fonte.Endereco)
	if ctx.Err() != nil {
		return
	}
	tipo := NomeDoTipo(fonte.Tipo)
	if erro != "" {
		l.guardarErro(ctx, empresaID, link, tipo, erro)
		return
	}
	soma := sha256.Sum256(contatos)
	versao := hex.EncodeToString(soma[:16])
	gravou, mudou, err := l.banco.GuardarLeituraDaLista(ctx, empresaID, link, string(contatos), versao, quantos,
		l.rel.Agora().UnixMilli())
	switch {
	case err != nil:
		l.avisarErroDoBanco(ctx, empresaID)
	case gravou:
		slog.Info("lista da empresa: lida", "empresa", empresaID, "tipo", tipo, "contatos", quantos)
		if mudou {
			l.avisarOsCelulares(ctx, empresaID, versao)
		}
	}
}

// ListaTirada avisa os celulares da empresa de que ela ficou sem lista (o aviso com a versão ""). Quem tira a lista
// chama depois de tirar.
func (l *Leitor) ListaTirada(ctx context.Context, empresaID int64) {
	l.avisarOsCelulares(ctx, empresaID, "")
}

// avisarOsCelulares leva o aviso da lista aos celulares ativos da empresa; sem Avisos ou sem celular, nada. O ctx
// cancelado não corta o aviso (ele vem depois do que já foi gravado). O log leva só a empresa e quantos celulares.
func (l *Leitor) avisarOsCelulares(ctx context.Context, empresaID int64, versao string) {
	if l.avisos == nil {
		return
	}
	ids, err := l.banco.CelularesDaEmpresa(context.WithoutCancel(ctx), empresaID)
	if err != nil {
		slog.Warn("lista da empresa: aviso aos celulares", "empresa", empresaID, "erro", "banco")
		return
	}
	if len(ids) == 0 {
		return
	}
	l.avisos.ParaComputadores(ids, EventoDaLista{Tipo: TipoDaLista, Versao: versao})
	slog.Info("lista da empresa: aviso aos celulares", "empresa", empresaID, "celulares", len(ids))
}

// guardarErro grava o tipo do erro da leitura, com a última lista como estava, se o link guardado ainda é o lido, e o
// põe no log. tipo é o NomeDoTipo do link; vazio no link que não vale.
func (l *Leitor) guardarErro(ctx context.Context, empresaID int64, link, tipo, erro string) {
	gravou, err := l.banco.GuardarErroDaLista(ctx, empresaID, link, erro)
	switch {
	case err != nil:
		l.avisarErroDoBanco(ctx, empresaID)
	case gravou && tipo == "":
		slog.Warn("lista da empresa: erro", "empresa", empresaID, "erro", erro)
	case gravou:
		slog.Warn("lista da empresa: erro", "empresa", empresaID, "tipo", tipo, "erro", erro)
	}
}

// avisarErroDoBanco põe no log a falha do banco numa leitura, a não ser a do Parar (o ctx cancelado).
func (l *Leitor) avisarErroDoBanco(ctx context.Context, empresaID int64) {
	if ctx.Err() == nil {
		slog.Warn("lista da empresa: erro", "empresa", empresaID, "erro", "banco")
	}
}

// depoisDoPanico roda no defer de uma leitura que entrou em pânico (a planilha vem de fora, e o pânico derrubaria o
// chat de todas as empresas). O log leva só a empresa, o tipo "pânico" e o lugar no código, nunca o valor do pânico,
// que pode levar um pedaço da planilha. Com o link já lido (leuOLink), a leitura vale como a planilha ilegível, com as
// regras do guardarErro: com a última lista como estava, e só se o link guardado ainda é o lido.
func (l *Leitor) depoisDoPanico(ctx context.Context, empresaID int64, link string, leuOLink bool) {
	slog.Error("lista da empresa: erro", "empresa", empresaID, "erro", "pânico", "lugar", lugarDoPanico())
	if !leuOLink {
		return
	}
	if _, err := l.banco.GuardarErroDaLista(ctx, empresaID, link, ErroIlegivel); err != nil {
		l.avisarErroDoBanco(ctx, empresaID)
	}
}

// lugarDoPanico é o arquivo (sem a pasta) e a linha onde começou o pânico que o defer de quem a chama pegou: na pilha,
// o primeiro lugar fora do runtime abaixo do runtime.gopanic. "?" se não acha.
func lugarDoPanico() string {
	pcs := make([]uintptr, 64)
	quadros := runtime.CallersFrames(pcs[:runtime.Callers(1, pcs)])
	abaixoDoPanico := false
	for {
		quadro, mais := quadros.Next()
		switch {
		case quadro.Function == "runtime.gopanic":
			abaixoDoPanico = true
		case abaixoDoPanico && !strings.HasPrefix(quadro.Function, "runtime."):
			return filepath.Base(quadro.File) + ":" + strconv.Itoa(quadro.Line)
		}
		if !mais {
			return "?"
		}
	}
}

// lerDoEndereco busca a planilha no endereço e a lê: a lista em JSON e quantos contatos ela tem, ou o tipo do erro.
func (l *Leitor) lerDoEndereco(ctx context.Context, endereco string) (contatos []byte, quantos int, erro string) {
	pedido, err := http.NewRequestWithContext(ctx, http.MethodGet, endereco, nil)
	if err != nil {
		return nil, 0, ErroLink // um endereço que o Go não sabe pedir
	}
	pedido.Header.Set("User-Agent", "StarsonicChat/"+l.versao+" (+https://github.com/LucasCPena/starsonic-phone)")
	status, corpo, err := l.buscar(pedido)
	if errors.Is(err, errEnderecoRecusado) {
		return nil, 0, ErroEndereco
	}
	switch ResultadoHTTP(status, err != nil, len(corpo) > MaxBytes, corpo) {
	case BuscaFechada:
		return nil, 0, ErroFechado
	case BuscaSemConexao:
		return nil, 0, ErroSemConexao
	case BuscaGrande:
		return nil, 0, ErroGrande
	}
	lidos, erroDaPlanilha := lerPlanilha(corpo)
	switch erroDaPlanilha {
	case PlanilhaIlegivel:
		return nil, 0, ErroIlegivel
	case PlanilhaGrande:
		return nil, 0, ErroGrande
	}
	if lidos == nil {
		lidos = []Contato{} // "[]", e não "null"
	}
	contatos, err = json.Marshal(lidos)
	if err != nil || len(contatos) > maxJSON { // o Marshal de textos não falha
		return nil, 0, ErroGrande
	}
	return contatos, len(lidos), ""
}

// buscar faz o pedido e lê o corpo até MaxBytes+1 bytes: o byte a mais diz que a planilha passou do limite, e a
// leitura para nele (a conexão fecha sem ler o resto). O status é o da última resposta (a 3xx, com um
// redirecionamento recusado); o erro é o da rede, também o do corpo cortado no meio e o do prazo.
func (l *Leitor) buscar(pedido *http.Request) (status int, corpo []byte, err error) {
	resposta, err := l.cliente.Do(pedido)
	if err != nil {
		return 0, nil, err
	}
	defer resposta.Body.Close()
	corpo, err = io.ReadAll(io.LimitReader(resposta.Body, MaxBytes+1))
	return resposta.StatusCode, corpo, err
}
