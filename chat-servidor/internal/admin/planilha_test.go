package admin_test

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"net/url"
	"regexp"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/coder/websocket"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/agenda"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
)

// A planilha dos testes: três contatos inventados, e a de quatro.
const (
	csvDeTres = "Nome;Número;Observação\nHelena Costa;2005;Financeiro\nIgor Mendes;2006;\n" +
		"Carla Dias;(11) 3456-7890;\n"
	csvDeQuatro = csvDeTres + "Bruno Lima;2007;\n"

	textoLinkInvalido    = "Use um link https://."
	textoSemConexao      = "Sem conexão com a planilha. Fica a última lista."
	textoAjudaDaPlanilha = "Cole o link do Google Planilhas, do Google Drive, do OneDrive/SharePoint ou do Dropbox, " +
		"compartilhado para qualquer pessoa com o link."
)

// planilhaDeTeste é um servidor no 127.0.0.1 que responde cada GET com o status e o CSV da vez. Com o segurar ligado,
// cada GET espera o teste soltar (ou o pedido ser cancelado).
type planilhaDeTeste struct {
	srv *httptest.Server

	mu       sync.Mutex
	status   int
	corpo    string
	segurar  chan struct{} // nil: não segura
	chegadas chan struct{}
}

func (p *planilhaDeTeste) link() string { return p.srv.URL + "/contatos.csv" }

func (p *planilhaDeTeste) responder(status int, corpo string) {
	p.mu.Lock()
	defer p.mu.Unlock()
	p.status, p.corpo = status, corpo
}

// segurarOsPedidos faz os próximos GETs esperarem; o que ele devolve solta todos.
func (p *planilhaDeTeste) segurarOsPedidos() (soltar func()) {
	p.mu.Lock()
	defer p.mu.Unlock()
	p.segurar = make(chan struct{})
	var uma sync.Once
	canal := p.segurar
	return func() { uma.Do(func() { close(canal) }) }
}

// painelDaLista é um painel com o leitor das planilhas (no modo de teste), e a planilha de teste de três contatos.
func painelDaLista(t *testing.T) (*painel, *planilhaDeTeste, *agenda.Leitor) {
	t.Helper()
	var leitor *agenda.Leitor
	p := novoPainelComAgenda(t, func(a *apitest.Ambiente) *agenda.Leitor {
		leitor = agenda.NovoLeitor(agenda.Config{Banco: a.Banco, Relogio: a.Relogio, Versao: "teste", Teste: true,
			Avisos: a.Hub})
		return leitor
	})
	pl := &planilhaDeTeste{status: http.StatusOK, corpo: csvDeTres, chegadas: make(chan struct{}, 100)}
	pl.srv = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		pl.mu.Lock()
		status, corpo, segurar := pl.status, pl.corpo, pl.segurar
		pl.mu.Unlock()
		if segurar != nil {
			pl.chegadas <- struct{}{}
			select {
			case <-segurar:
			case <-r.Context().Done():
				return
			}
		}
		w.WriteHeader(status)
		io.WriteString(w, corpo)
	}))
	// Os Cleanup correm do último para o primeiro: o leitor para (e solta os pedidos abertos) antes de o servidor de
	// teste fechar, que espera por eles.
	t.Cleanup(pl.srv.Close)
	t.Cleanup(leitor.Parar)
	return p, pl, leitor
}

func listaDoBanco(t *testing.T, p *painel, id int64) (banco.ListaDeContatos, bool) {
	t.Helper()
	l, tem, err := p.a.Banco.ListaDaEmpresa(t.Context(), id)
	if err != nil {
		t.Fatal(err)
	}
	return l, tem
}

// salvarLink manda o Salvar e espera a leitura acabar.
func salvarLink(t *testing.T, n *navegador, leitor *agenda.Leitor, pagina, link string) {
	t.Helper()
	resp, corpo := n.acao(pagina+"/planilha", url.Values{"link": {link}})
	esperarIr(t, resp, pagina)
	_ = corpo
	leitor.Esperar()
}

func paginaDe(t *testing.T, n *navegador, pagina string) string {
	t.Helper()
	resp, corpo := n.get(pagina)
	esperarStatus(t, resp, corpo, http.StatusOK)
	return corpo
}

func esperarTextos(t *testing.T, corpo string, textos ...string) {
	t.Helper()
	for _, texto := range textos {
		if !strings.Contains(corpo, texto) {
			t.Fatalf("a página não tem %q:\n%s", texto, corpo)
		}
	}
}

func esperarSemTextos(t *testing.T, corpo string, textos ...string) {
	t.Helper()
	for _, texto := range textos {
		if strings.Contains(corpo, texto) {
			t.Fatalf("a página tem %q:\n%s", texto, corpo)
		}
	}
}

func TestPlanilha_SalvarLeEMostra(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)

	resp, corpo := n.acao(pagina+"/planilha", url.Values{"link": {pl.link()}})
	esperarIr(t, resp, pagina)
	_ = corpo
	leitor.Esperar()

	got := paginaDe(t, n, pagina)
	esperarTextos(t, got, "LISTA DE CONTATOS", "Planilha da empresa", `name="link"`, `value="`+pl.link()+`"`,
		"Atualizada às 09:00 · 3 contatos", "Atualizar agora", "Tirar a lista", "Salvar", textoAjudaDaPlanilha,
		`data-ao-vivo="lista"`)
	if l, tem := listaDoBanco(t, p, e.ID); !tem || l.Link != pl.link() || l.Quantos != 3 {
		t.Fatalf("lista guardada: %+v %v", l, tem)
	}
}

func TestPlanilha_SalvarTiraOsBrancosDasPontas(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)

	colado := "\u00a0 \"" + pl.link() + "\" \u00a0"
	salvarLink(t, n, leitor, pagina, colado)

	l, tem := listaDoBanco(t, p, e.ID)
	if !tem || l.Link != pl.link() {
		t.Fatalf("o link guardado = %q; queria o colado sem os brancos e sem as aspas das pontas", l.Link)
	}
	if l.Quantos != 3 || l.Erro != "" {
		t.Fatalf("a leitura não aconteceu: %+v", l)
	}
	// O campo mostra o link limpo.
	esperarTextos(t, paginaDe(t, n, pagina), `value="`+pl.link()+`"`)
}

func TestPlanilha_LinkInvalidoNaoMudaNada(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	salvarLink(t, n, leitor, pagina, pl.link())
	antes, _ := listaDoBanco(t, p, e.ID)

	longo := "https://exemplo.com.br/"
	longo += strings.Repeat("a", 2049-len(longo))
	for _, link := range []string{`\\servidor\pasta\contatos.csv`, `C:\contatos.csv`, "file:///C:/contatos.csv",
		"http://exemplo.com.br/x.csv", longo, "https://exemplo.com.br/x%zz.csv"} {
		resp, corpo := n.acao(pagina+"/planilha", url.Values{"link": {link}})
		esperarStatus(t, resp, corpo, http.StatusBadRequest)
		esperarTextos(t, corpo, "Link inválido", textoLinkInvalido)
		leitor.Esperar()
		if depois, _ := listaDoBanco(t, p, e.ID); depois != antes {
			t.Fatalf("o link %.30q mudou a lista:\nantes  %+v\ndepois %+v", link, antes, depois)
		}
	}
}

func TestPlanilha_SalvarVazioTiraALista(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	salvarLink(t, n, leitor, pagina, pl.link())

	resp, _ := n.acao(pagina+"/planilha", url.Values{"link": {" \u00a0 "}})
	esperarIr(t, resp, pagina)
	if _, tem := listaDoBanco(t, p, e.ID); tem {
		t.Fatal("o Salvar com o campo vazio não tirou a lista")
	}
}

func TestPlanilha_AtualizarAgora(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	salvarLink(t, n, leitor, pagina, pl.link())
	pl.responder(http.StatusOK, csvDeQuatro)

	resp, _ := n.acao(pagina+"/planilha/atualizar", nil)
	esperarIr(t, resp, pagina)
	leitor.Esperar()
	esperarTextos(t, paginaDe(t, n, pagina), "Atualizada às 09:00 · 4 contatos")
}

func TestPlanilha_AtualizarSemLinkNaoFazNada(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)

	resp, _ := n.acao(pagina+"/planilha/atualizar", nil)
	esperarIr(t, resp, pagina)
	leitor.Esperar()
	if leitor.Lendo(e.ID) {
		t.Fatal("o Atualizar agora de uma empresa sem link abriu uma leitura")
	}
	_ = pl
}

func TestPlanilha_Tirar(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	salvarLink(t, n, leitor, pagina, pl.link())

	resp, _ := n.acao(pagina+"/planilha/tirar", nil)
	esperarIr(t, resp, pagina)
	if _, tem := listaDoBanco(t, p, e.ID); tem {
		t.Fatal("a empresa continua com a lista")
	}
	got := paginaDe(t, n, pagina)
	esperarTextos(t, got, "LISTA DE CONTATOS", `name="link"`, "Salvar")
	esperarSemTextos(t, got, pl.link(), "Atualizar agora", "Tirar a lista", "Atualizada", "Última lista",
		"Lendo a planilha")
}

func TestPlanilha_ErroEUltimaLista(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	salvarLink(t, n, leitor, pagina, pl.link())
	pl.responder(http.StatusInternalServerError, "")

	resp, _ := n.acao(pagina+"/planilha/atualizar", nil)
	esperarIr(t, resp, pagina)
	leitor.Esperar()
	got := paginaDe(t, n, pagina)
	esperarTextos(t, got, textoSemConexao, "Última lista: às 09:00 · 3 contatos")
	esperarSemTextos(t, got, "Atualizada")
}

func TestPlanilha_Lendo(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	soltar := pl.segurarOsPedidos()
	t.Cleanup(soltar)

	resp, _ := n.acao(pagina+"/planilha", url.Values{"link": {pl.link()}})
	esperarIr(t, resp, pagina)
	<-pl.chegadas // a leitura está aberta
	esperarTextos(t, paginaDe(t, n, pagina), "Lendo a planilha…")

	soltar()
	leitor.Esperar()
	got := paginaDe(t, n, pagina)
	esperarTextos(t, got, "Atualizada às 09:00 · 3 contatos")
	esperarSemTextos(t, got, "Lendo a planilha")
}

func TestPlanilha_CsrfErrado(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	salvarLink(t, n, leitor, pagina, pl.link())
	antes, _ := listaDoBanco(t, p, e.ID)

	pedidos := map[string]url.Values{
		pagina + "/planilha":           {"link": {"https://exemplo.com.br/outra.csv"}},
		pagina + "/planilha/atualizar": {},
		pagina + "/planilha/tirar":     {},
	}
	for caminho, campos := range pedidos {
		resp, corpo := n.post(caminho, campos) // sem o csrf
		esperarStatus(t, resp, corpo, http.StatusForbidden)
		campos.Set("csrf", "errado")
		resp, corpo = n.post(caminho, campos)
		esperarStatus(t, resp, corpo, http.StatusForbidden)
	}
	leitor.Esperar()
	if depois, tem := listaDoBanco(t, p, e.ID); !tem || depois != antes {
		t.Fatalf("um pedido sem o csrf mudou a lista:\nantes  %+v\ndepois %+v", antes, depois)
	}
}

func TestPlanilha_EmpresaQueNaoExiste(t *testing.T) {
	p, pl, _ := painelDaLista(t)
	n := p.logado(t)
	for _, caminho := range []string{"/admin/empresas/9999/planilha", "/admin/empresas/9999/planilha/atualizar",
		"/admin/empresas/9999/planilha/tirar"} {
		resp, corpo := n.acao(caminho, url.Values{"link": {pl.link()}})
		esperarStatus(t, resp, corpo, http.StatusNotFound)
	}
}

func TestPlanilha_SemOLeitor(t *testing.T) {
	p := novoPainel(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)

	esperarSemTextos(t, paginaDe(t, n, pagina), "LISTA DE CONTATOS", "Planilha da empresa")
	for _, caminho := range []string{pagina + "/planilha", pagina + "/planilha/atualizar", pagina + "/planilha/tirar"} {
		resp, corpo := n.acao(caminho, url.Values{"link": {"https://exemplo.com.br/x.csv"}})
		esperarStatus(t, resp, corpo, http.StatusNotFound)
	}
	if _, tem := listaDoBanco(t, p, e.ID); tem {
		t.Fatal("a rota que não devia existir guardou um link")
	}
}

// registroDeTudo guarda cada registro do log, com a mensagem e os atributos.
type registroDeTudo struct {
	mu     sync.Mutex
	linhas []string
}

func (r *registroDeTudo) Enabled(context.Context, slog.Level) bool { return true }

func (r *registroDeTudo) Handle(_ context.Context, rec slog.Record) error {
	linha := rec.Message
	rec.Attrs(func(a slog.Attr) bool {
		linha += fmt.Sprintf(" %s=%v", a.Key, a.Value)
		return true
	})
	r.mu.Lock()
	r.linhas = append(r.linhas, linha)
	r.mu.Unlock()
	return nil
}

func (r *registroDeTudo) WithAttrs([]slog.Attr) slog.Handler { return r }
func (r *registroDeTudo) WithGroup(string) slog.Handler      { return r }

func TestPlanilha_LogSemLink(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	reg := &registroDeTudo{}
	slog.SetDefault(slog.New(reg))
	t.Cleanup(func() { slog.SetDefault(slog.New(slog.DiscardHandler)) })

	salvarLink(t, n, leitor, pagina, pl.link())
	resp, _ := n.acao(pagina+"/planilha/tirar", nil)
	esperarIr(t, resp, pagina)

	reg.mu.Lock()
	defer reg.mu.Unlock()
	todo := strings.Join(reg.linhas, "\n")
	for _, quero := range []string{"admin: planilha da empresa", "usuario=" + usuarioTeste,
		fmt.Sprintf("empresa=%d", e.ID), "tipo=outro site", "admin: lista da empresa tirada"} {
		if !strings.Contains(todo, quero) {
			t.Fatalf("o log não tem %q:\n%s", quero, todo)
		}
	}
	for _, nao := range []string{pl.link(), pl.srv.URL, "contatos.csv"} {
		if strings.Contains(todo, nao) {
			t.Fatalf("o log tem o link (%q):\n%s", nao, todo)
		}
	}
}

// O campo do link não é type="url": o navegador barraria as aspas e os brancos colados antes de o servidor vê-los, e é o
// servidor quem limpa e valida.
func TestPlanilha_CampoDoLinkAceitaOQueFoiColado(t *testing.T) {
	p, _, _ := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	corpo := paginaDe(t, n, fmt.Sprintf("/admin/empresas/%d", e.ID))

	campo := regexp.MustCompile(`<input[^>]*name="link"[^>]*>`).FindString(corpo)
	if campo == "" {
		t.Fatalf("a página não tem o campo do link:\n%s", corpo)
	}
	if strings.Contains(campo, `type="url"`) {
		t.Fatalf("o campo do link é type=\"url\": %s", campo)
	}
	esperarTextos(t, campo, `type="text"`, `inputmode="url"`, `autocomplete="off"`, `spellcheck="false"`)
}

// eventoDaLista é o aviso da lista aos celulares; Versao nil quando o evento não tem o campo.
type eventoDaLista struct {
	Tipo   string  `json:"tipo"`
	Versao *string `json:"versao"`
}

// avisosDaLista lê os eventos da conexão até o prazo e devolve os que são da lista de contatos (outros tipos podem
// chegar por motivos legítimos). Depois disso a conexão fica fechada (o prazo de uma leitura fecha o coder/websocket).
func avisosDaLista(t *testing.T, c *websocket.Conn, prazo time.Duration) []eventoDaLista {
	t.Helper()
	ctx, cancel := context.WithTimeout(context.Background(), prazo)
	defer cancel()
	var avisos []eventoDaLista
	for {
		_, dados, err := c.Read(ctx)
		if err != nil {
			if ctx.Err() == nil {
				t.Fatalf("a conexão fechou antes do prazo, em vez de ficar quieta: %v", err)
			}
			return avisos
		}
		var ev eventoDaLista
		if json.Unmarshal(dados, &ev) == nil && ev.Tipo == "listaDeContatos" {
			avisos = append(avisos, ev)
		}
	}
}

// celularDaEmpresa liga um celular da empresa, entra como uma pessoa e conecta o canal de eventos.
func celularDaEmpresa(t *testing.T, p *painel, e banco.Empresa, aparelho, ramal, nome string) *websocket.Conn {
	t.Helper()
	resp := p.a.Pedir("", "POST", "/api/v1/computadores",
		map[string]string{"codigo": e.Codigo, "computador": aparelho, "tipo": "celular"})
	if resp.StatusCode != http.StatusCreated {
		t.Fatalf("ligar o celular: %d", resp.StatusCode)
	}
	chave := apitest.LerJSON[struct {
		Chave string `json:"chave"`
	}](t, resp).Chave
	p.a.Entrar(chave, ramal, nome)
	return p.a.Conectar(chave)
}

func TestPlanilha_SalvarAvisaOCelularConectado(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	celular := celularDaEmpresa(t, p, e, "CELULAR-ANA", "2001", "Ana Souza")
	pc := p.a.Conectar(p.a.Ligar(e.Codigo, "PC-ANA"))

	salvarLink(t, n, leitor, pagina, pl.link())

	l, tem := listaDoBanco(t, p, e.ID)
	if !tem || len(l.Versao) != 32 {
		t.Fatalf("lista = %+v, %v; queria a lista lida", l, tem)
	}
	ev := apitest.LerEvento[eventoDaLista](t, celular)
	if ev.Tipo != "listaDeContatos" || ev.Versao == nil || *ev.Versao != l.Versao {
		t.Fatalf("evento do celular = %+v; queria listaDeContatos com a versão %s", ev, l.Versao)
	}
	if avisos := avisosDaLista(t, pc, 500*time.Millisecond); len(avisos) != 0 {
		t.Fatalf("o PC recebeu %+v; queria nada da lista", avisos)
	}
}

func TestPlanilha_TirarAvisaComVersaoVazia(t *testing.T) {
	p, pl, leitor := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	salvarLink(t, n, leitor, pagina, pl.link())
	celular := celularDaEmpresa(t, p, e, "CELULAR-ANA", "2001", "Ana Souza")

	resp, _ := n.acao(pagina+"/planilha/tirar", nil)
	esperarIr(t, resp, pagina)
	ev := apitest.LerEvento[eventoDaLista](t, celular)
	if ev.Tipo != "listaDeContatos" || ev.Versao == nil || *ev.Versao != "" {
		t.Fatalf("evento do celular = %+v; queria listaDeContatos com a versão vazia", ev)
	}
}

func TestPlanilha_TirarSemListaNaoAvisa(t *testing.T) {
	p, _, _ := painelDaLista(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	// Só o link, sem nenhuma leitura boa.
	if err := p.a.Banco.GuardarLinkDaLista(t.Context(), e.ID, "https://exemplo.com.br/a.csv"); err != nil {
		t.Fatal(err)
	}
	celular := celularDaEmpresa(t, p, e, "CELULAR-ANA", "2001", "Ana Souza")

	resp, _ := n.acao(pagina+"/planilha/tirar", nil)
	esperarIr(t, resp, pagina)
	if _, tem := listaDoBanco(t, p, e.ID); tem {
		t.Fatal("a empresa continua com o link")
	}
	if avisos := avisosDaLista(t, celular, 500*time.Millisecond); len(avisos) != 0 {
		t.Fatalf("o celular recebeu %+v; queria nada", avisos)
	}
}
