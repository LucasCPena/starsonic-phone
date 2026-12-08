package agenda

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

// Os testes do leitor. As planilhas vêm de servidores de teste no 127.0.0.1, com o leitor no modo de teste: nenhum
// teste sai para a internet.

func TestMain(m *testing.M) {
	slog.SetDefault(slog.New(slog.DiscardHandler)) // os testes não imprimem o log
	os.Exit(m.Run())
}

// csvPadrao é a planilha dos testes: três contatos, um com observação.
const csvPadrao = "Nome;Número;Observação\nHelena Costa;2005;Financeiro\nIgor Mendes;2006;\n" +
	"Carla Dias;(11) 3456-7890;\n"

// contatosPadrao é a lista que o csvPadrao dá, em JSON.
const contatosPadrao = `[{"nome":"Helena Costa","numero":"2005","obs":"Financeiro"},` +
	`{"nome":"Igor Mendes","numero":"2006"},{"nome":"Carla Dias","numero":"(11) 3456-7890"}]`

// versaoDe é a versão de uma lista: os 16 primeiros bytes do SHA-256 do JSON, em hexadecimal.
func versaoDe(contatos string) string {
	soma := sha256.Sum256([]byte(contatos))
	return hex.EncodeToString(soma[:16])
}

// encurtar troca uma variável do pacote (um prazo, um limite) até o fim do teste. Vem antes do novoAmbiente: o leitor
// para antes de ela voltar ao que era.
func encurtar[T any](t *testing.T, variavel *T, valor T) {
	t.Helper()
	antes := *variavel
	*variavel = valor
	t.Cleanup(func() { *variavel = antes })
}

// ambiente é o banco, o relógio e o leitor (no modo de teste) de um teste. O leitor para no fim do teste, antes de o
// banco fechar.
type ambiente struct {
	t       *testing.T
	banco   *banco.Banco
	relogio *tempo.Teste
	leitor  *Leitor
	avisos  *avisosFalsos
}

// avisosFalsos guarda cada chamada do ParaComputadores, para o teste conferir.
type avisosFalsos struct {
	mu       sync.Mutex
	chamadas []chamadaDeAviso
}

type chamadaDeAviso struct {
	ids []int64
	ev  any
}

func (f *avisosFalsos) ParaComputadores(ids []int64, ev any) {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.chamadas = append(f.chamadas, chamadaDeAviso{ids: append([]int64(nil), ids...), ev: ev})
}

// feitas são as chamadas até agora, em ordem.
func (f *avisosFalsos) feitas() []chamadaDeAviso {
	f.mu.Lock()
	defer f.mu.Unlock()
	return append([]chamadaDeAviso(nil), f.chamadas...)
}

func novoAmbiente(t *testing.T) *ambiente {
	t.Helper()
	relogio := tempo.NovoTeste(time.Date(2026, 12, 4, 12, 0, 0, 0, time.UTC))
	b, err := banco.Abrir(filepath.Join(t.TempDir(), "chat.db"), relogio)
	if err != nil {
		t.Fatalf("abrir o banco: %v", err)
	}
	t.Cleanup(func() { b.Fechar() })
	avisos := &avisosFalsos{}
	leitor := NovoLeitor(Config{Banco: b, Relogio: relogio, Versao: "0.5.0-teste", Teste: true, Avisos: avisos})
	t.Cleanup(leitor.Parar)
	return &ambiente{t: t, banco: b, relogio: relogio, leitor: leitor, avisos: avisos}
}

// empresa cria uma empresa com o link da planilha e devolve o id dela.
func (a *ambiente) empresa(link string) int64 {
	a.t.Helper()
	e, err := a.banco.CriarEmpresa(context.Background(), "ACME Comércio Ltda")
	if err != nil {
		a.t.Fatalf("criar a empresa: %v", err)
	}
	if err := a.banco.GuardarLinkDaLista(context.Background(), e.ID, link); err != nil {
		a.t.Fatalf("guardar o link: %v", err)
	}
	return e.ID
}

// lista é a lista guardada da empresa; o teste falha se ela não tem link.
func (a *ambiente) lista(empresaID int64) banco.ListaDeContatos {
	a.t.Helper()
	l, ok, err := a.banco.ListaDaEmpresa(context.Background(), empresaID)
	if err != nil || !ok {
		a.t.Fatalf("ListaDaEmpresa = %v, %v; queria a lista", ok, err)
	}
	return l
}

// ler pede a leitura da planilha da empresa, espera ela acabar e devolve a lista guardada.
func (a *ambiente) ler(empresaID int64) banco.ListaDeContatos {
	a.t.Helper()
	a.leitor.Pedir(empresaID)
	a.leitor.Esperar()
	return a.lista(empresaID)
}

// servir põe o manipulador num servidor de teste no 127.0.0.1, que fecha no fim do teste.
func servir(t *testing.T, manipulador http.HandlerFunc) *httptest.Server {
	t.Helper()
	srv := httptest.NewServer(manipulador)
	t.Cleanup(srv.Close)
	return srv
}

// planilha é um servidor de teste que responde cada GET com o status e o corpo da vez (de começo, o 200 e o
// csvPadrao) e conta os GETs.
type planilha struct {
	srv  *httptest.Server
	gets atomic.Int32

	mu     sync.Mutex
	status int
	corpo  string
}

func novaPlanilha(t *testing.T) *planilha {
	t.Helper()
	p := &planilha{status: http.StatusOK, corpo: csvPadrao}
	p.srv = servir(t, func(w http.ResponseWriter, r *http.Request) {
		p.gets.Add(1)
		p.mu.Lock()
		status, corpo := p.status, p.corpo
		p.mu.Unlock()
		w.WriteHeader(status)
		io.WriteString(w, corpo)
	})
	return p
}

// responder troca o status e o corpo dos próximos GETs.
func (p *planilha) responder(status int, corpo string) {
	p.mu.Lock()
	defer p.mu.Unlock()
	p.status, p.corpo = status, corpo
}

// link é o link da planilha, como o técnico cola.
func (p *planilha) link() string { return p.srv.URL + "/contatos.csv" }

// segurador segura cada pedido que chega até o teste soltar, até o leitor desistir dele ou até o teste acabar (antes
// de o servidor de teste fechar, que espera os pedidos abertos).
type segurador struct {
	fim    context.Context // o do teste
	chegou chan struct{}   // um aviso por pedido que chega
	solto  chan struct{}
	uma    sync.Once
}

func novoSegurador(t *testing.T) *segurador {
	return &segurador{fim: t.Context(), chegou: make(chan struct{}, 100), solto: make(chan struct{})}
}

// segurar segura o pedido; falso se ele não foi solto pelo teste.
func (s *segurador) segurar(r *http.Request) bool {
	s.chegou <- struct{}{}
	select {
	case <-s.solto:
		return true
	case <-r.Context().Done():
	case <-s.fim.Done():
	}
	return false
}

func (s *segurador) soltar() { s.uma.Do(func() { close(s.solto) }) }

// esperarChegada espera um pedido chegar.
func (s *segurador) esperarChegada(t *testing.T) {
	t.Helper()
	select {
	case <-s.chegou:
	case <-time.After(10 * time.Second):
		t.Fatal("nenhum pedido chegou em 10 s")
	}
}

// esperarAte espera a condição valer, por até 10 s.
func esperarAte(t *testing.T, oQue string, condicao func() bool) {
	t.Helper()
	limite := time.Now().Add(10 * time.Second)
	for !condicao() {
		if time.Now().After(limite) {
			t.Fatalf("%s não aconteceu em 10 s", oQue)
		}
		time.Sleep(5 * time.Millisecond)
	}
}

// registro é o log de um teste, seguro entre goroutines.
type registro struct {
	mu sync.Mutex
	b  bytes.Buffer
}

func (r *registro) Write(p []byte) (int, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	return r.b.Write(p)
}

func (r *registro) String() string {
	r.mu.Lock()
	defer r.mu.Unlock()
	return r.b.String()
}

// capturarLog troca o log do slog por um registro, sem a hora, até o fim do teste. Vem antes do novoAmbiente.
func capturarLog(t *testing.T) *registro {
	t.Helper()
	r := &registro{}
	antes := slog.Default()
	semHora := func(_ []string, a slog.Attr) slog.Attr {
		if a.Key == slog.TimeKey {
			return slog.Attr{}
		}
		return a
	}
	slog.SetDefault(slog.New(slog.NewTextHandler(r, &slog.HandlerOptions{ReplaceAttr: semHora})))
	t.Cleanup(func() { slog.SetDefault(antes) })
	return r
}

func TestLeitor_LeCSVEGuarda(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	id := a.empresa(p.link())

	l := a.ler(id)
	quer := banco.ListaDeContatos{Link: p.link(), Contatos: contatosPadrao, Versao: versaoDe(contatosPadrao),
		Quantos: 3, LidaEm: a.relogio.Agora().UnixMilli()}
	if l != quer {
		t.Fatalf("lista = %+v;\nqueria %+v", l, quer)
	}
	if len(l.Versao) != 32 {
		t.Fatalf("a versão %q tem %d caracteres; queria 32", l.Versao, len(l.Versao))
	}
}

// A planilha só com o cabeçalho é uma lista vazia, que vale: ela tem versão, e o celular fica sem contatos da empresa.
func TestLeitor_PlanilhaSoComCabecalho(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	p.responder(http.StatusOK, "Nome;Número;Observação\n")
	id := a.empresa(p.link())
	quer := banco.ListaDeContatos{Link: p.link(), Contatos: "[]", Versao: versaoDe("[]"), Quantos: 0,
		LidaEm: a.relogio.Agora().UnixMilli()}
	if l := a.ler(id); l != quer {
		t.Fatalf("lista = %+v;\nqueria %+v", l, quer)
	}
}

func TestLeitor_MesmaPlanilhaMesmaVersao(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	id := a.empresa(p.link())

	primeira := a.ler(id).Versao
	a.relogio.Avancar(time.Minute)
	if segunda := a.ler(id).Versao; segunda != primeira {
		t.Fatalf("a mesma planilha deu a versão %q e depois %q", primeira, segunda)
	}
	p.responder(http.StatusOK, csvPadrao+"Bruno Lima;2007;\n")
	if outra := a.ler(id); outra.Versao == primeira || len(outra.Versao) != 32 || outra.Quantos != 4 {
		t.Fatalf("outra planilha deu a versão %q, com %d contatos; queria outra versão, de 32 caracteres, e 4",
			outra.Versao, outra.Quantos)
	}
}

func TestLeitor_FalhaDeixaAUltimaLista(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	id := a.empresa(p.link())
	boa := a.ler(id)
	if boa.Quantos != 3 || boa.Erro != "" {
		t.Fatalf("a primeira leitura deu %+v; queria 3 contatos, sem erro", boa)
	}

	a.relogio.Avancar(20 * time.Minute)
	p.responder(http.StatusInternalServerError, "fora do ar")
	quer := boa
	quer.Erro = "conexao"
	if l := a.ler(id); l != quer {
		t.Fatalf("depois do 500, lista = %+v;\nqueria %+v", l, quer)
	}
}

func TestLeitor_Fechado(t *testing.T) {
	casos := []struct {
		nome   string
		status int
		corpo  string
	}{
		{"403", http.StatusForbidden, "proibido"},
		{"página HTML no lugar da planilha", http.StatusOK, "<!DOCTYPE html><html>"},
	}
	for _, c := range casos {
		t.Run(c.nome, func(t *testing.T) {
			a := novoAmbiente(t)
			p := novaPlanilha(t)
			p.responder(c.status, c.corpo)
			id := a.empresa(p.link())
			if l := a.ler(id); l.Erro != "fechado" || l.Versao != "" {
				t.Fatalf("lista = %+v; queria o erro fechado, sem lista", l)
			}
		})
	}
}

func TestLeitor_Ilegivel(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	p.responder(http.StatusOK, "so,uma,coluna\nsem,numero,aqui\n")
	id := a.empresa(p.link())
	if l := a.ler(id); l.Erro != "ilegivel" || l.Versao != "" {
		t.Fatalf("lista = %+v; queria o erro ilegivel, sem lista", l)
	}
}

func TestLeitor_Grande(t *testing.T) {
	t.Run("corpo sem fim", func(t *testing.T) {
		// Um leitor que não parasse no limite ficaria lendo até o prazo, e o erro seria o "conexao".
		encurtar(t, &prazoLeitura, 10*time.Second)
		a := novoAmbiente(t)
		escritos := make(chan int, 1)
		srv := servir(t, func(w http.ResponseWriter, r *http.Request) {
			pedaco := bytes.Repeat([]byte("x"), 64<<10)
			total := 0
			// O corpo só acaba quando a conexão fecha. Os buffers do sistema, dos dois lados, aceitam muitos MiB a
			// mais do que o leitor lê; por isso, passado o limite do leitor, o manipulador dá uma pausa: o leitor que
			// para no limite fecha a conexão nela, e o que não para espera mais, e o corpo segue.
			for r.Context().Err() == nil {
				if total == 11<<20 {
					select {
					case <-r.Context().Done():
						continue
					case <-time.After(5 * time.Second):
					}
				}
				n, err := w.Write(pedaco)
				total += n
				if err != nil {
					break
				}
			}
			escritos <- total
		})
		id := a.empresa(srv.URL + "/contatos.csv")
		if l := a.ler(id); l.Erro != "grande" || l.Versao != "" {
			t.Fatalf("lista = %+v; queria o erro grande, sem lista", l)
		}
		select {
		case n := <-escritos:
			if n >= 12<<20 {
				t.Fatalf("o servidor escreveu %d bytes antes de ver a conexão fechada; queria menos de 12 MiB", n)
			}
		case <-time.After(10 * time.Second):
			t.Fatal("o servidor não viu a conexão fechada em 10 s")
		}
	})
	t.Run("JSON grande demais", func(t *testing.T) {
		encurtar(t, &maxJSON, len(contatosPadrao))
		a := novoAmbiente(t)
		p := novaPlanilha(t)
		id := a.empresa(p.link())
		if l := a.ler(id); l.Erro != "" || l.Quantos != 3 {
			t.Fatalf("com o JSON do tamanho do limite, lista = %+v; queria os 3 contatos", l)
		}
		maxJSON = len(contatosPadrao) - 1
		if l := a.ler(id); l.Erro != "grande" || l.Quantos != 3 {
			t.Fatalf("com o JSON 1 byte maior que o limite, lista = %+v; queria o erro grande e a última lista", l)
		}
	})
}

func TestLeitor_Tempo(t *testing.T) {
	encurtar(t, &prazoLeitura, 200*time.Millisecond)
	for _, comCorpo := range []bool{false, true} {
		nome := "sem resposta"
		if comCorpo {
			nome = "o corpo para no meio"
		}
		t.Run(nome, func(t *testing.T) {
			a := novoAmbiente(t)
			srv := servir(t, func(w http.ResponseWriter, r *http.Request) {
				if comCorpo {
					io.WriteString(w, "Nome;Número\n")
					w.(http.Flusher).Flush()
				}
				select {
				case <-r.Context().Done():
				case <-time.After(10 * time.Second):
				}
			})
			id := a.empresa(srv.URL + "/contatos.csv")
			if l := a.ler(id); l.Erro != "conexao" {
				t.Fatalf("lista = %+v; queria o erro conexao", l)
			}
		})
	}
}

func TestLeitor_Redirecionamentos(t *testing.T) {
	srv := servir(t, func(w http.ResponseWriter, r *http.Request) {
		if resto, ok := strings.CutPrefix(r.URL.Path, "/r/"); ok {
			// O /r/<n> manda para o /r/<n-1>; o /r/0 é a planilha.
			n, _ := strconv.Atoi(resto)
			if n == 0 {
				io.WriteString(w, csvPadrao)
				return
			}
			http.Redirect(w, r, "/r/"+strconv.Itoa(n-1), http.StatusFound)
			return
		}
		switch r.URL.Path {
		case "/esquema":
			_, porta, _ := net.SplitHostPort(r.Host)
			http.Redirect(w, r, "http://127.0.0.2:"+porta+"/x.csv", http.StatusFound)
		case "/interno":
			http.Redirect(w, r, "https://10.0.0.1/x.csv", http.StatusFound)
		}
	})
	casos := []struct {
		nome, caminho, erro string
		quantos             int
	}{
		{"5 redirecionamentos", "/r/5", "", 3},
		{"6 redirecionamentos", "/r/6", "conexao", 0},
		{"para um http que não é o do 127.0.0.1", "/esquema", "conexao", 0},
		{"para um endereço interno", "/interno", "endereco", 0},
	}
	for _, c := range casos {
		t.Run(c.nome, func(t *testing.T) {
			a := novoAmbiente(t)
			id := a.empresa(srv.URL + c.caminho)
			if l := a.ler(id); l.Erro != c.erro || l.Quantos != c.quantos {
				t.Fatalf("lista = %+v; queria o erro %q e %d contatos", l, c.erro, c.quantos)
			}
		})
	}
}

func TestLeitor_UserAgent(t *testing.T) {
	agentes := make(chan string, 10)
	srv := servir(t, func(w http.ResponseWriter, r *http.Request) {
		agentes <- r.UserAgent()
		if r.URL.Path == "/ir" {
			http.Redirect(w, r, "/contatos.csv", http.StatusFound)
			return
		}
		io.WriteString(w, csvPadrao)
	})
	a := novoAmbiente(t)
	if l := a.ler(a.empresa(srv.URL + "/ir")); l.Quantos != 3 {
		t.Fatalf("lista = %+v; queria os 3 contatos", l)
	}
	quer := "StarsonicChat/0.5.0-teste (+https://github.com/LucasCPena/starsonic-phone)"
	for _, pedido := range []string{"do primeiro pedido", "do pedido do redirecionamento"} {
		if got := <-agentes; got != quer {
			t.Errorf("User-Agent %s = %q; queria %q", pedido, got, quer)
		}
	}
}

func TestLeitor_UmaPorVezEDeNovo(t *testing.T) {
	a := novoAmbiente(t)
	s := novoSegurador(t)
	var gets atomic.Int32
	srv := servir(t, func(w http.ResponseWriter, r *http.Request) {
		gets.Add(1)
		if s.segurar(r) {
			io.WriteString(w, csvPadrao)
		}
	})
	id := a.empresa(srv.URL + "/contatos.csv")

	a.leitor.Pedir(id)
	s.esperarChegada(t)
	if !a.leitor.Lendo(id) {
		t.Fatal("Lendo = false no meio da leitura")
	}
	a.leitor.Pedir(id)
	a.leitor.Pedir(id)
	// Uma leitura por vez na empresa: nenhum GET sai com a primeira aberta.
	select {
	case <-s.chegou:
		t.Fatal("um segundo GET chegou com a primeira leitura aberta")
	case <-time.After(200 * time.Millisecond):
	}
	s.soltar()
	a.leitor.Esperar()
	if n := gets.Load(); n != 2 {
		t.Fatalf("%d GETs; queria 2 (a leitura aberta e uma de novo)", n)
	}
	if a.leitor.Lendo(id) {
		t.Fatal("Lendo = true depois do Esperar")
	}
	if l := a.lista(id); l.Quantos != 3 {
		t.Fatalf("lista = %+v; queria os 3 contatos", l)
	}
}

func TestLeitor_LinkTrocadoNoMeio(t *testing.T) {
	const csvDoB = "Nome;Número\nBruno Lima;2007\n"
	const contatosDoB = `[{"nome":"Bruno Lima","numero":"2007"}]`
	a := novoAmbiente(t)
	segurarA, segurarB := novoSegurador(t), novoSegurador(t)
	srv := servir(t, func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/a.csv":
			if segurarA.segurar(r) {
				io.WriteString(w, csvPadrao)
			}
		case "/b.csv":
			if segurarB.segurar(r) {
				io.WriteString(w, csvDoB)
			}
		}
	})
	id := a.empresa(srv.URL + "/a.csv")

	a.leitor.Pedir(id)
	segurarA.esperarChegada(t)
	// No meio da leitura do A, a página salva o link B e pede a leitura dele.
	if err := a.banco.GuardarLinkDaLista(context.Background(), id, srv.URL+"/b.csv"); err != nil {
		t.Fatal(err)
	}
	a.leitor.Pedir(id)
	segurarA.soltar()
	// A leitura do B só começa quando a do A acabou: o que ela deixou no banco já está lá, e é nada.
	segurarB.esperarChegada(t)
	if l := a.lista(id); l.Contatos != "[]" || l.Versao != "" || l.Quantos != 0 || l.LidaEm != 0 || l.Erro != "" {
		t.Fatalf("depois da leitura do A, lista = %+v; queria nada gravado", l)
	}
	segurarB.soltar()
	a.leitor.Esperar()
	quer := banco.ListaDeContatos{Link: srv.URL + "/b.csv", Contatos: contatosDoB, Versao: versaoDe(contatosDoB),
		Quantos: 1, LidaEm: a.relogio.Agora().UnixMilli()}
	if l := a.lista(id); l != quer {
		t.Fatalf("lista = %+v;\nqueria a do B, %+v", l, quer)
	}
}

func TestLeitor_TirarNoMeio(t *testing.T) {
	a := novoAmbiente(t)
	s := novoSegurador(t)
	srv := servir(t, func(w http.ResponseWriter, r *http.Request) {
		if s.segurar(r) {
			io.WriteString(w, csvPadrao)
		}
	})
	id := a.empresa(srv.URL + "/contatos.csv")

	a.leitor.Pedir(id)
	s.esperarChegada(t)
	if _, err := a.banco.TirarListaDaEmpresa(context.Background(), id); err != nil {
		t.Fatal(err)
	}
	s.soltar()
	a.leitor.Esperar()
	if l, ok, err := a.banco.ListaDaEmpresa(context.Background(), id); ok || err != nil {
		t.Fatalf("depois de tirar a lista no meio da leitura, ListaDaEmpresa = %+v, %v, %v; queria sem link",
			l, ok, err)
	}
}

func TestLeitor_Varrer(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	ids := []int64{a.empresa(p.link()), a.empresa(p.link())}
	if _, err := a.banco.CriarEmpresa(context.Background(), "Empresa sem lista"); err != nil {
		t.Fatal(err)
	}
	varrer := func(depois time.Duration, gets int32) {
		t.Helper()
		a.relogio.Avancar(depois)
		a.leitor.Varrer(t.Context())
		a.leitor.Esperar()
		if n := p.gets.Load(); n != gets {
			t.Fatalf("%v depois: %d GETs; queria %d", depois, n, gets)
		}
	}

	varrer(0, 2)
	for _, id := range ids {
		if l := a.lista(id); l.Quantos != 3 {
			t.Fatalf("empresa %d: lista = %+v; queria os 3 contatos", id, l)
		}
	}
	varrer(14*time.Minute, 2)
	varrer(time.Minute, 4)
}

// Uma leitura pedida (o Salvar, o Atualizar agora) também conta para os 15 minutos.
func TestLeitor_VarrerContaAsLeiturasPedidas(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	pedida, outra := a.empresa(p.link()), a.empresa(p.link())
	a.leitor.Varrer(t.Context())
	a.leitor.Esperar()

	a.relogio.Avancar(10 * time.Minute)
	a.ler(pedida)
	a.relogio.Avancar(5 * time.Minute)
	a.leitor.Varrer(t.Context())
	a.leitor.Esperar()
	if n := p.gets.Load(); n != 4 {
		t.Fatalf("%d GETs; queria 4 (as duas da partida, a pedida e a da outra empresa)", n)
	}
	agora := a.relogio.Agora()
	if l := a.lista(outra); l.LidaEm != agora.UnixMilli() {
		t.Fatalf("a outra empresa foi lida em %d; queria agora (%d)", l.LidaEm, agora.UnixMilli())
	}
	if l := a.lista(pedida); l.LidaEm != agora.Add(-5*time.Minute).UnixMilli() {
		t.Fatalf("a empresa pedida foi lida em %d; queria há 5 min, e não de novo", l.LidaEm)
	}
}

func TestLeitor_QuatroDeUmaVez(t *testing.T) {
	a := novoAmbiente(t)
	s := novoSegurador(t)
	var mu sync.Mutex
	gets, abertos, maximo := 0, 0, 0 // os GETs, os abertos agora e o máximo deles de uma vez
	srv := servir(t, func(w http.ResponseWriter, r *http.Request) {
		mu.Lock()
		gets++
		abertos++
		maximo = max(maximo, abertos)
		mu.Unlock()
		defer func() {
			mu.Lock()
			abertos--
			mu.Unlock()
		}()
		if s.segurar(r) {
			io.WriteString(w, csvPadrao)
		}
	})
	var ids []int64
	for range 6 {
		ids = append(ids, a.empresa(srv.URL+"/contatos.csv"))
	}

	for _, id := range ids {
		a.leitor.Pedir(id)
	}
	for range 4 {
		s.esperarChegada(t)
	}
	select {
	case <-s.chegou:
		t.Fatal("um quinto GET chegou com os quatro abertos")
	case <-time.After(200 * time.Millisecond):
	}
	for _, id := range ids {
		if !a.leitor.Lendo(id) {
			t.Fatalf("empresa %d: Lendo = false com a leitura aberta ou esperando a vez", id)
		}
	}
	// A varredura não pede de novo as empresas que estão sendo lidas, nem as que esperam a vez.
	a.leitor.Varrer(t.Context())
	s.soltar()
	a.leitor.Esperar()
	mu.Lock()
	n, m := gets, maximo
	mu.Unlock()
	if m != 4 {
		t.Fatalf("%d GETs abertos de uma vez; queria no máximo 4 (e os 4)", m)
	}
	if n != 6 {
		t.Fatalf("%d GETs; queria 6, um por empresa", n)
	}
	for _, id := range ids {
		if l := a.lista(id); l.Quantos != 3 {
			t.Fatalf("empresa %d: lista = %+v; queria os 3 contatos", id, l)
		}
	}
}

func TestLeitor_LogSemLinkNemContatos(t *testing.T) {
	log := capturarLog(t)
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	id := a.empresa(p.link())
	a.ler(id)
	p.responder(http.StatusInternalServerError, "fora do ar")
	a.ler(id)

	saida := log.String()
	for _, quer := range []string{`msg="lista da empresa: lida"`, `msg="lista da empresa: erro"`,
		fmt.Sprintf("empresa=%d ", id), `tipo="outro site"`, "contatos=3", "erro=conexao"} {
		if !strings.Contains(saida, quer) {
			t.Errorf("falta %s no log:\n%s", quer, saida)
		}
	}
	for _, proibido := range []string{p.link(), "/contatos.csv", "Helena", "2005"} {
		if strings.Contains(saida, proibido) {
			t.Errorf("o log tem %q:\n%s", proibido, saida)
		}
	}
}

// Um pânico na leitura (a planilha vem de fora) não derruba o servidor do chat de todas as empresas: a leitura vale
// como a planilha ilegível, o log diz só a empresa, o tipo e o lugar do pânico (nunca o valor dele, que pode levar um
// pedaço da planilha), e a leitura seguinte, com o LerPlanilha de verdade, lê a lista.
func TestLeitor_PanicoNaLeitura(t *testing.T) {
	log := capturarLog(t)
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	id := a.empresa(p.link())
	const valor = "Helena Costa;2005;Financeiro" // um pedaço da planilha no valor do pânico
	_, _, linha, _ := runtime.Caller(0)
	encurtar(t, &lerPlanilha, func([]byte) ([]Contato, ErroDaPlanilha) {
		panic(valor) // a linha + 2
	})

	if l := a.ler(id); l.Erro != ErroIlegivel || l.Versao != "" {
		t.Fatalf("depois do pânico, lista = %+v; queria o erro ilegivel, sem lista", l)
	}
	saida := log.String()
	for _, quer := range []string{`msg="lista da empresa: erro"`, fmt.Sprintf("empresa=%d ", id), "erro=pânico",
		fmt.Sprintf("lugar=leitor_test.go:%d", linha+2)} {
		if !strings.Contains(saida, quer) {
			t.Errorf("falta %s no log:\n%s", quer, saida)
		}
	}
	for _, proibido := range []string{"Helena", "2005", "Financeiro", p.link()} {
		if strings.Contains(saida, proibido) {
			t.Errorf("o log tem %q:\n%s", proibido, saida)
		}
	}

	// A leitura seguinte, com o LerPlanilha de verdade, lê a lista.
	lerPlanilha = LerPlanilha
	if l := a.ler(id); l.Erro != "" || l.Quantos != 3 || l.Contatos != contatosPadrao {
		t.Fatalf("a leitura seguinte deu %+v; queria os 3 contatos, sem erro", l)
	}
}

func TestLeitor_PararEsperaAsLeituras(t *testing.T) {
	a := novoAmbiente(t)
	var gets atomic.Int32
	chegou := make(chan struct{}, 10)
	cancelados := make(chan struct{}, 10)
	srv := servir(t, func(w http.ResponseWriter, r *http.Request) {
		gets.Add(1)
		chegou <- struct{}{}
		select {
		case <-r.Context().Done():
			cancelados <- struct{}{}
		case <-time.After(10 * time.Second):
			io.WriteString(w, csvPadrao)
		}
	})
	id := a.empresa(srv.URL + "/contatos.csv")

	a.leitor.Pedir(id)
	select {
	case <-chegou:
	case <-time.After(10 * time.Second):
		t.Fatal("o GET não chegou em 10 s")
	}
	parou := make(chan struct{})
	go func() {
		a.leitor.Parar()
		close(parou)
	}()
	select {
	case <-parou:
	case <-time.After(5 * time.Second):
		t.Fatal("o Parar não voltou em 5 s com uma leitura aberta")
	}
	select {
	case <-cancelados:
	case <-time.After(5 * time.Second):
		t.Fatal("o servidor não viu a leitura cancelada")
	}
	if a.leitor.Lendo(id) {
		t.Fatal("Lendo = true depois do Parar")
	}
	// A leitura cancelada não grava nada: nem a lista, nem um erro.
	if l := a.lista(id); l.Versao != "" || l.Erro != "" {
		t.Fatalf("depois do Parar, lista = %+v; queria nada gravado", l)
	}

	// Depois do Parar, o Pedir não faz nada.
	a.leitor.Pedir(id)
	if a.leitor.Lendo(id) {
		t.Fatal("Lendo = true num Pedir depois do Parar")
	}
	a.leitor.Esperar()
	if n := gets.Load(); n != 1 {
		t.Fatalf("%d GETs; queria só o de antes do Parar", n)
	}
}

func TestLeitor_Rodar(t *testing.T) {
	encurtar(t, &intervaloDaVarredura, 10*time.Millisecond)
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	id := a.empresa(p.link())
	ctx, cancelar := context.WithCancel(t.Context())
	defer cancelar()
	rodou := make(chan struct{})
	go func() {
		defer close(rodou)
		a.leitor.Rodar(ctx)
	}()

	// Na partida, as empresas com link são lidas; as varreduras seguintes não leem de novo antes dos 15 min.
	esperarAte(t, "a leitura da partida", func() bool { return p.gets.Load() == 1 && !a.leitor.Lendo(id) })
	time.Sleep(50 * time.Millisecond)
	if n := p.gets.Load(); n != 1 {
		t.Fatalf("%d GETs antes dos 15 min; queria 1", n)
	}
	a.relogio.Avancar(intervaloDaLeitura)
	esperarAte(t, "a leitura dos 15 min", func() bool { return p.gets.Load() == 2 })

	// No fim do ctx, o Rodar para o leitor e volta.
	cancelar()
	select {
	case <-rodou:
	case <-time.After(5 * time.Second):
		t.Fatal("o Rodar não voltou em 5 s depois do fim do ctx")
	}
	a.leitor.Pedir(id)
	if a.leitor.Lendo(id) {
		t.Fatal("Lendo = true num Pedir depois do Rodar")
	}
}

// Um link guardado que não vale dá o erro do link, sem pedido nenhum.
func TestLeitor_LinkQueNaoVale(t *testing.T) {
	t.Run("o http://127.0.0.1 fora do modo de teste", func(t *testing.T) {
		a := novoAmbiente(t)
		p := novaPlanilha(t)
		id := a.empresa(p.link()) // guardado no modo de teste
		leitor := NovoLeitor(Config{Banco: a.banco, Relogio: a.relogio, Versao: "0.5.0-teste"})
		t.Cleanup(leitor.Parar)

		leitor.Pedir(id)
		leitor.Esperar()
		if l := a.lista(id); l.Erro != "link" || l.Versao != "" {
			t.Fatalf("lista = %+v; queria o erro link, sem lista", l)
		}
		if n := p.gets.Load(); n != 0 {
			t.Fatalf("%d GETs; queria nenhum", n)
		}
	})
	t.Run("um endereço que não se pede (um escape estragado)", func(t *testing.T) {
		a := novoAmbiente(t)
		p := novaPlanilha(t)
		id := a.empresa(p.srv.URL + "/contatos%zz.csv")
		if l := a.ler(id); l.Erro != "link" || l.Versao != "" {
			t.Fatalf("lista = %+v; queria o erro link, sem lista", l)
		}
		if n := p.gets.Load(); n != 0 {
			t.Fatalf("%d GETs; queria nenhum", n)
		}
	})
}

func TestTextoDoErro(t *testing.T) {
	fechado := "Não consegui abrir o link. Confira se a planilha está compartilhada para qualquer pessoa com o link."
	casos := []struct{ erro, texto string }{
		{ErroLink, "Use um link https://."},
		{ErroFechado, fechado},
		{ErroEndereco, fechado},
		{ErroSemConexao, "Sem conexão com a planilha. Fica a última lista."},
		{ErroGrande, "A planilha é grande demais (o máximo é 10.000 contatos)."},
		{ErroIlegivel, "Não consegui ler a planilha. Ela precisa das colunas Nome e Número."},
		{"", ""},
		{"outro", ""},
	}
	for _, c := range casos {
		if got := TextoDoErro(c.erro); got != c.texto {
			t.Errorf("TextoDoErro(%q) = %q; queria %q", c.erro, got, c.texto)
		}
	}
}

// aparelhos liga à empresa um aparelho de cada nome e tipo, e devolve os ids deles, na ordem.
func (a *ambiente) aparelhos(empresaID int64, tipos ...string) []int64 {
	a.t.Helper()
	var ids []int64
	for i, tipo := range tipos {
		c, err := a.banco.LigarComputador(context.Background(), empresaID, fmt.Sprintf("APARELHO-%d-%d", empresaID, i),
			[]byte(fmt.Sprintf("chave-%d-%d", empresaID, i)), tipo)
		if err != nil {
			a.t.Fatalf("ligar o aparelho: %v", err)
		}
		ids = append(ids, c.ID)
	}
	return ids
}

// avisosFeitos confere que houve exatamente n chamadas ao Avisos e devolve a última.
func (a *ambiente) avisosFeitos(n int) []chamadaDeAviso {
	a.t.Helper()
	feitas := a.avisos.feitas()
	if len(feitas) != n {
		a.t.Fatalf("%d chamadas ao Avisos; queria %d: %+v", len(feitas), n, feitas)
	}
	return feitas
}

func TestLeitor_AvisaOsCelularesQuandoAVersaoMuda(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	id := a.empresa(p.link())
	celulares := a.aparelhos(id, banco.TipoCelular, banco.TipoComputador, banco.TipoCelular)
	outra, err := a.banco.CriarEmpresa(context.Background(), "Outra Ltda")
	if err != nil {
		t.Fatal(err)
	}
	a.aparelhos(outra.ID, banco.TipoCelular)

	l := a.ler(id)
	feitas := a.avisosFeitos(1)
	if quer := []int64{celulares[0], celulares[2]}; fmt.Sprint(feitas[0].ids) != fmt.Sprint(quer) {
		t.Fatalf("ids avisados = %v; queria só os dois celulares da empresa, %v", feitas[0].ids, quer)
	}
	if quer := (EventoDaLista{Tipo: "listaDeContatos", Versao: l.Versao}); feitas[0].ev != any(quer) {
		t.Fatalf("evento = %+v; queria %+v", feitas[0].ev, quer)
	}
	json, err := json.Marshal(feitas[0].ev)
	if err != nil {
		t.Fatal(err)
	}
	if quer := `{"tipo":"listaDeContatos","versao":"` + l.Versao + `"}`; string(json) != quer {
		t.Fatalf("JSON = %s; queria %s", json, quer)
	}
}

func TestLeitor_NaoAvisaComAMesmaVersao(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	id := a.empresa(p.link())
	a.aparelhos(id, banco.TipoCelular)
	a.ler(id)
	a.ler(id)
	a.avisosFeitos(1)
}

func TestLeitor_AvisaQuandoAPlanilhaMuda(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	id := a.empresa(p.link())
	a.aparelhos(id, banco.TipoCelular)
	a.ler(id)
	p.responder(http.StatusOK, csvPadrao+"Diego Rocha;2008;\n")
	l := a.ler(id)
	feitas := a.avisosFeitos(2)
	primeiro, _ := feitas[0].ev.(EventoDaLista)
	if ev, _ := feitas[1].ev.(EventoDaLista); ev.Versao != l.Versao || ev.Versao == primeiro.Versao {
		t.Fatalf("segundo aviso = %+v; queria a versão nova %s", feitas[1].ev, l.Versao)
	}
}

func TestLeitor_NaoAvisaNoErro(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	p.responder(http.StatusInternalServerError, "erro")
	id := a.empresa(p.link())
	a.aparelhos(id, banco.TipoCelular)
	a.ler(id)
	a.avisosFeitos(0)
}

func TestLeitor_SemCelularesNaoChamaOHub(t *testing.T) {
	a := novoAmbiente(t)
	p := novaPlanilha(t)
	id := a.empresa(p.link())
	a.aparelhos(id, banco.TipoComputador)
	a.ler(id)
	a.avisosFeitos(0)
}

func TestLeitor_ListaTiradaAvisaComVersaoVazia(t *testing.T) {
	a := novoAmbiente(t)
	id := a.empresa("https://exemplo.com.br/a.csv")
	celulares := a.aparelhos(id, banco.TipoCelular, banco.TipoComputador)
	a.leitor.ListaTirada(context.Background(), id)
	feitas := a.avisosFeitos(1)
	if fmt.Sprint(feitas[0].ids) != fmt.Sprint(celulares[:1]) {
		t.Fatalf("ids = %v; queria %v", feitas[0].ids, celulares[:1])
	}
	if quer := (EventoDaLista{Tipo: "listaDeContatos", Versao: ""}); feitas[0].ev != any(quer) {
		t.Fatalf("evento = %+v; queria %+v", feitas[0].ev, quer)
	}
}

// Com a leitura do link velho em andamento, a lista é tirada; a leitura que chega depois não devolve a lista nem
// avisa com a versão velha.
func TestLeitor_TiradaNoMeioDaLeituraNaoAvisaAVersaoVelha(t *testing.T) {
	a := novoAmbiente(t)
	s := novoSegurador(t)
	srv := servir(t, func(w http.ResponseWriter, r *http.Request) {
		if s.segurar(r) {
			io.WriteString(w, csvPadrao)
		}
	})
	id := a.empresa(srv.URL + "/contatos.csv")
	a.aparelhos(id, banco.TipoCelular)

	a.leitor.Pedir(id)
	s.esperarChegada(t)
	if _, err := a.banco.TirarListaDaEmpresa(context.Background(), id); err != nil {
		t.Fatal(err)
	}
	a.leitor.ListaTirada(context.Background(), id)
	s.soltar()
	a.leitor.Esperar()

	feitas := a.avisosFeitos(1)
	if ev, _ := feitas[0].ev.(EventoDaLista); ev.Versao != "" {
		t.Fatalf("aviso = %+v; queria só o da lista tirada (versão vazia)", feitas[0].ev)
	}
	if l, ok, err := a.banco.ListaDaEmpresa(context.Background(), id); ok || err != nil {
		t.Fatalf("depois da leitura atrasada, ListaDaEmpresa = %+v, %v, %v; queria a lista tirada", l, ok, err)
	}
}

func TestLeitor_SemAvisosNaoQuebra(t *testing.T) {
	a := novoAmbiente(t)
	leitor := NovoLeitor(Config{Banco: a.banco, Relogio: a.relogio, Versao: "0.5.0-teste", Teste: true})
	t.Cleanup(leitor.Parar)
	p := novaPlanilha(t)
	id := a.empresa(p.link())
	a.aparelhos(id, banco.TipoCelular)
	leitor.Pedir(id)
	leitor.Esperar()
	if l := a.lista(id); l.Quantos != 3 {
		t.Fatalf("lista = %+v; queria os 3 contatos", l)
	}
	leitor.ListaTirada(context.Background(), id) // também sem Avisos
}
