// Package apitest é o ambiente de teste da API: uma pasta temporária, o banco, o relógio
// de teste, o hub dos eventos e um servidor HTTP de verdade. Só os testes usam.
package apitest

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"net/url"
	"path/filepath"
	"testing"
	"time"

	"github.com/coder/websocket"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/api"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/armazem"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/eventos"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/localizacao"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/mapa"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/reunioes"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/video/videotest"
)

// Ambiente é um servidor de teste inteiro.
type Ambiente struct {
	T        testing.TB
	Dir      string
	Caminho  string // o arquivo do banco
	Banco    *banco.Banco
	Relogio  *tempo.Teste
	Hub      *eventos.Hub // com a Config padrão
	Armazem  *armazem.Armazem
	Arquivos string // a pasta dos arquivos no disco (<Dir>/arquivos)
	Servidor *httptest.Server
	Video    *videotest.Falso  // o agente de vídeo falso, ligado ao Gerente e no ar; usa o Relogio
	Gerente  *reunioes.Gerente // o gerente das reuniões, o mesmo da API
	Base     string            // o começo do link das reuniões: o endereço do Servidor, em http
	// Localizacao é o serviço da localização, o mesmo da API; usa o Relogio.
	Localizacao *localizacao.Servico
	// Mapa são as imagens do mapa, as mesmas da API: por padrão, o do modo de teste, que entrega só a imagem de
	// teste e nunca busca fora. Nil com SemMapa.
	Mapa *mapa.Mapa
}

// Opcao muda o ambiente que o Novo monta.
type Opcao func(*opcoes)

type opcoes struct {
	mapa    *mapa.Mapa
	semMapa bool
	aviso   api.Avisos
}

// ComAviso passa av como o Deps.Aviso da API: o aviso do iPhone vai para ele.
func ComAviso(av api.Avisos) Opcao { return func(o *opcoes) { o.aviso = av } }

// ComMapa põe m no lugar do mapa de teste.
func ComMapa(m *mapa.Mapa) Opcao { return func(o *opcoes) { o.mapa = m } }

// SemMapa monta a API sem o mapa (Deps.Mapa nil): a rota das imagens não existe.
func SemMapa() Opcao { return func(o *opcoes) { o.semMapa = true } }

// chaveVideo é a chave do agente falso: os bytes 0 a 31, a do vetor do docs/video-agente.md.
func chaveVideo() []byte {
	b := make([]byte, 32)
	for i := range b {
		b[i] = byte(i)
	}
	return b
}

// Pessoa é a pessoa como a API devolve (seção 4 do protocolo).
type Pessoa struct {
	ID    int64  `json:"id"`
	Ramal string `json:"ramal"`
	Nome  string `json:"nome"`
	Saiu  bool   `json:"saiu"`
}

// Arquivo é o arquivo como a API devolve (seção 4 do protocolo).
type Arquivo struct {
	ID        string `json:"id"`
	Nome      string `json:"nome"`
	Tipo      string `json:"tipo"`
	Tamanho   int64  `json:"tamanho"`
	Foto      bool   `json:"foto"`
	Miniatura bool   `json:"miniatura"`
	Expirado  bool   `json:"expirado"`
}

// Novo monta o ambiente; o t.Cleanup desmonta.
func Novo(t *testing.T, opcoesDoTeste ...Opcao) *Ambiente {
	t.Helper()
	var op opcoes
	for _, o := range opcoesDoTeste {
		o(&op)
	}
	slog.SetDefault(slog.New(slog.DiscardHandler)) // os testes não imprimem o log de pedidos
	dir := t.TempDir()
	rel := tempo.NovoTeste(time.Date(2026, 11, 4, 12, 0, 0, 0, time.UTC))
	caminho := filepath.Join(dir, "chat.db")
	b, err := banco.Abrir(caminho, rel)
	if err != nil {
		t.Fatalf("apitest: abrir o banco: %v", err)
	}
	hub := eventos.NovoHub(eventos.Config{})
	pastaArquivos := filepath.Join(dir, "arquivos")
	arm, err := armazem.Novo(pastaArquivos)
	if err != nil {
		t.Fatalf("apitest: abrir o armazém: %v", err)
	}
	// O endereço do servidor é conhecido antes de ele começar: o Base é o dele.
	srv := httptest.NewUnstartedServer(nil)
	base := "http://" + srv.Listener.Addr().String()
	falso := videotest.NovoFalso(chaveVideo(), rel.Agora)
	g := reunioes.Novo(reunioes.Deps{Banco: b, Avisos: hub, Relogio: rel})
	g.Ligar(falso)
	loc := localizacao.Novo(b, hub, rel)
	mp := op.mapa
	if mp == nil && !op.semMapa {
		if mp, err = mapa.Novo(mapa.Config{Teste: true, Relogio: rel}); err != nil {
			t.Fatalf("apitest: criar o mapa: %v", err)
		}
	}
	srv.Config.Handler = api.Novo(api.Deps{Banco: b, Hub: hub, Armazem: arm, Gerente: g, Base: base, Localizacao: loc,
		Mapa: mp, Aviso: op.aviso, Contexto: t.Context()})
	srv.Start()
	t.Cleanup(func() {
		srv.Close()
		g.Ligar(nil) // para o laço dos eventos antes de o banco fechar
		b.Fechar()
	})
	return &Ambiente{T: t, Dir: dir, Caminho: caminho, Banco: b, Relogio: rel, Hub: hub,
		Armazem: arm, Arquivos: pastaArquivos, Servidor: srv, Video: falso, Gerente: g, Base: base,
		Localizacao: loc, Mapa: mp}
}

// LigarComPessoa liga um computador na empresa e faz ele agir como a pessoa do ramal. Devolve a chave do
// computador e a pessoa.
func (a *Ambiente) LigarComPessoa(empresa banco.Empresa, ramal, nome string) (chave string, p Pessoa) {
	a.T.Helper()
	chave = a.Ligar(empresa.Codigo, "PC-"+ramal)
	return chave, a.Entrar(chave, ramal, nome)
}

// LiberarReunioes libera as reuniões com link na empresa, direto no banco.
func (a *Ambiente) LiberarReunioes(empresaID int64) {
	a.T.Helper()
	if err := a.Banco.LiberarReunioes(a.T.Context(), empresaID, true); err != nil {
		a.T.Fatalf("apitest: liberar as reuniões: %v", err)
	}
}

// Com devolve uma cópia ligada ao t (um subteste, por exemplo), com o mesmo servidor,
// banco e relógio. Os métodos chamam o Fatalf do t que o Ambiente guarda, e só o
// teste dono da goroutine pode chamá-lo: dentro de t.Run, use a.Com(t).
func (a *Ambiente) Com(t testing.TB) *Ambiente {
	c := *a
	c.T = t
	return &c
}

// Empresa cria uma empresa direto no banco.
func (a *Ambiente) Empresa(nome string) banco.Empresa {
	a.T.Helper()
	e, err := a.Banco.CriarEmpresa(a.T.Context(), nome)
	if err != nil {
		a.T.Fatalf("apitest: criar empresa: %v", err)
	}
	return e
}

// Ligar liga um computador pela API e devolve a chave. Falha o teste se não for 201.
func (a *Ambiente) Ligar(codigo, computador string) string {
	a.T.Helper()
	resp := a.Pedir("", "POST", "/api/v1/computadores", map[string]string{"codigo": codigo, "computador": computador})
	if resp.StatusCode != http.StatusCreated {
		a.T.Fatalf("apitest: ligar respondeu %d", resp.StatusCode)
	}
	return LerJSON[struct {
		Chave string `json:"chave"`
	}](a.T, resp).Chave
}

// Entrar faz o computador da chave agir como a pessoa (POST /api/v1/pessoas/eu). Falha o
// teste se não for 200.
func (a *Ambiente) Entrar(chave, ramal, nome string) Pessoa {
	a.T.Helper()
	resp := a.Pedir(chave, "POST", "/api/v1/pessoas/eu", map[string]string{"ramal": ramal, "nome": nome})
	if resp.StatusCode != http.StatusOK {
		a.T.Fatalf("apitest: entrar respondeu %d", resp.StatusCode)
	}
	return LerJSON[struct {
		Pessoa Pessoa `json:"pessoa"`
	}](a.T, resp).Pessoa
}

// Bilhete pede um bilhete do WebSocket para o computador da chave. Falha o teste se não
// for 200.
func (a *Ambiente) Bilhete(chave string) string {
	a.T.Helper()
	resp := a.Pedir(chave, "POST", "/api/v1/eventos/bilhete", nil)
	if resp.StatusCode != http.StatusOK {
		a.T.Fatalf("apitest: bilhete respondeu %d", resp.StatusCode)
	}
	return LerJSON[struct {
		Bilhete string `json:"bilhete"`
	}](a.T, resp).Bilhete
}

// Discar abre o WebSocket com o bilhete, com o cabeçalho Origin se a origem não for vazia.
// Sem o 101, o resp traz o status e o começo do corpo. A conexão que abrir fecha no fim
// do teste. Não chama o Fatalf: pode rodar em outras goroutines.
func (a *Ambiente) Discar(bilhete, origem string) (*websocket.Conn, *http.Response, error) {
	cab := http.Header{}
	if origem != "" {
		cab.Set("Origin", origem)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	conn, resp, err := websocket.Dial(ctx, a.Servidor.URL+"/api/v1/eventos?bilhete="+url.QueryEscape(bilhete),
		&websocket.DialOptions{HTTPClient: a.Servidor.Client(), HTTPHeader: cab})
	if conn != nil {
		a.T.Cleanup(func() { conn.CloseNow() })
	}
	return conn, resp, err
}

// AbrirPagina faz o "abrir" da página (POST /api/v1/pagina/reunioes/{codigo}, sem chave). Devolve o status e, no 200,
// o bilhete do canal. Não chama o Fatalf, a não ser que o pedido nem saia.
func (a *Ambiente) AbrirPagina(codigo string) (status int, bilhete string) {
	a.T.Helper()
	resp := a.Pedir("", "POST", "/api/v1/pagina/reunioes/"+url.PathEscape(codigo), nil)
	if resp.StatusCode != http.StatusOK {
		return resp.StatusCode, ""
	}
	return resp.StatusCode, LerJSON[struct {
		Bilhete string `json:"bilhete"`
	}](a.T, resp).Bilhete
}

// CanalDaPagina abre o WebSocket da página (GET /api/v1/pagina/canal) com o bilhete, com o cabeçalho Origin se a
// origem não for vazia. Sem o 101, o resp traz o status e o começo do corpo. A conexão que abrir fecha no fim do
// teste. Não chama o Fatalf: pode rodar em outras goroutines.
func (a *Ambiente) CanalDaPagina(bilhete, origem string) (*websocket.Conn, *http.Response, error) {
	cab := http.Header{}
	if origem != "" {
		cab.Set("Origin", origem)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	conn, resp, err := websocket.Dial(ctx, a.Servidor.URL+"/api/v1/pagina/canal?bilhete="+url.QueryEscape(bilhete),
		&websocket.DialOptions{HTTPClient: a.Servidor.Client(), HTTPHeader: cab})
	if conn != nil {
		a.T.Cleanup(func() { conn.CloseNow() })
	}
	return conn, resp, err
}

// Conectar pede um bilhete e abre o WebSocket do computador da chave. Quando ele volta, o
// computador já está no hub, com a pessoa da vez: o servidor só responde o 101 depois.
func (a *Ambiente) Conectar(chave string) *websocket.Conn {
	a.T.Helper()
	conn, resp, err := a.Discar(a.Bilhete(chave), "")
	if err != nil {
		status := 0
		if resp != nil {
			status = resp.StatusCode
		}
		a.T.Fatalf("apitest: conectar (status %d): %v", status, err)
	}
	return conn
}

// LerEvento lê o próximo evento da conexão, em JSON, como T. Falha o teste se nada chegar
// em 5 s.
func LerEvento[T any](t testing.TB, c *websocket.Conn) T {
	t.Helper()
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	tipo, dados, err := c.Read(ctx)
	if err != nil {
		t.Fatalf("apitest: ler evento: %v", err)
	}
	if tipo != websocket.MessageText {
		t.Fatalf("apitest: evento %v; queria texto", tipo)
	}
	var v T
	if err := json.Unmarshal(dados, &v); err != nil {
		t.Fatalf("apitest: evento %s: %v", dados, err)
	}
	return v
}

// SemEvento confere que nada chega pela conexão em d. Depois disso ela fica fechada: o
// coder/websocket fecha a conexão quando o prazo de uma leitura acaba.
func SemEvento(t testing.TB, c *websocket.Conn, d time.Duration) {
	t.Helper()
	ctx, cancel := context.WithTimeout(context.Background(), d)
	defer cancel()
	_, dados, err := c.Read(ctx)
	if err == nil {
		t.Fatalf("apitest: chegou %s; não queria nada", dados)
	}
	if !errors.Is(err, context.DeadlineExceeded) {
		t.Fatalf("apitest: a conexão fechou, em vez de ficar quieta: %v", err)
	}
}

// Fechamento lê até a conexão fechar, pulando os eventos, e devolve o código do
// fechamento (-1 se ela caiu sem um). Falha o teste se ela não fechar em 5 s.
func Fechamento(t testing.TB, c *websocket.Conn) websocket.StatusCode {
	t.Helper()
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	for {
		if _, _, err := c.Read(ctx); err != nil {
			if ctx.Err() != nil {
				t.Fatal("apitest: a conexão não fechou em 5 s")
			}
			return websocket.CloseStatus(err)
		}
	}
}

// Exec roda um comando direto no arquivo do banco, por outra conexão, para pôr o banco num
// estado que a API ainda não cria (uma pessoa que saiu, por exemplo).
func (a *Ambiente) Exec(q string, args ...any) {
	a.T.Helper()
	db, err := sql.Open("sqlite", "file:"+a.Caminho+"?_pragma=foreign_keys(1)&_pragma=busy_timeout(5000)")
	if err != nil {
		a.T.Fatalf("apitest: abrir o banco: %v", err)
	}
	defer db.Close()
	if _, err := db.Exec(q, args...); err != nil {
		a.T.Fatalf("apitest: %s: %v", q, err)
	}
}

// Contar roda uma consulta que devolve um número (um COUNT(*), por exemplo) no arquivo do
// banco, por outra conexão.
func (a *Ambiente) Contar(q string, args ...any) int {
	a.T.Helper()
	db, err := sql.Open("sqlite", "file:"+a.Caminho+"?_pragma=foreign_keys(1)&_pragma=busy_timeout(5000)")
	if err != nil {
		a.T.Fatalf("apitest: abrir o banco: %v", err)
	}
	defer db.Close()
	var n int
	if err := db.QueryRow(q, args...).Scan(&n); err != nil {
		a.T.Fatalf("apitest: %s: %v", q, err)
	}
	return n
}

// Pedir faz um pedido à API. A chave vazia não manda Authorization. O corpo nil não manda
// corpo; []byte e string vão como estão; o resto vira JSON.
func (a *Ambiente) Pedir(chave, metodo, caminho string, corpo any) *http.Response {
	a.T.Helper()
	var dados []byte
	switch c := corpo.(type) {
	case nil:
	case []byte:
		dados = c
	case string:
		dados = []byte(c)
	default:
		var err error
		if dados, err = json.Marshal(c); err != nil {
			a.T.Fatalf("apitest: corpo: %v", err)
		}
	}
	req, err := http.NewRequestWithContext(a.T.Context(), metodo, a.Servidor.URL+caminho, bytes.NewReader(dados))
	if err != nil {
		a.T.Fatalf("apitest: pedido: %v", err)
	}
	if dados != nil {
		req.Header.Set("Content-Type", "application/json")
	}
	if chave != "" {
		req.Header.Set("Authorization", "Bearer "+chave)
	}
	resp, err := a.Servidor.Client().Do(req)
	if err != nil {
		a.T.Fatalf("apitest: %s %s: %v", metodo, caminho, err)
	}
	a.T.Cleanup(func() { resp.Body.Close() })
	return resp
}

// Enviar envia um arquivo pelo POST /api/v1/arquivos, com o nome em percent-encoding e o tipo
// dado, e devolve o Arquivo. Falha o teste se não for 201.
func (a *Ambiente) Enviar(chave, nome, tipo string, dados []byte) Arquivo {
	a.T.Helper()
	req, err := http.NewRequestWithContext(a.T.Context(), "POST", a.Servidor.URL+"/api/v1/arquivos", bytes.NewReader(dados))
	if err != nil {
		a.T.Fatalf("apitest: pedido: %v", err)
	}
	req.Header.Set("Authorization", "Bearer "+chave)
	req.Header.Set("Content-Type", tipo)
	req.Header.Set("X-Arquivo-Nome", url.PathEscape(nome))
	resp, err := a.Servidor.Client().Do(req)
	if err != nil {
		a.T.Fatalf("apitest: enviar %q: %v", nome, err)
	}
	if resp.StatusCode != http.StatusCreated {
		a.T.Fatalf("apitest: enviar %q respondeu %d", nome, resp.StatusCode)
	}
	return LerJSON[struct {
		Arquivo Arquivo `json:"arquivo"`
	}](a.T, resp).Arquivo
}

// LerJSON lê o corpo da resposta como T.
func LerJSON[T any](t testing.TB, resp *http.Response) T {
	t.Helper()
	defer resp.Body.Close()
	var v T
	if err := json.NewDecoder(resp.Body).Decode(&v); err != nil {
		t.Fatalf("apitest: ler o JSON da resposta: %v", err)
	}
	return v
}
