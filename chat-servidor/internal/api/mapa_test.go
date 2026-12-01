package api_test

import (
	"bytes"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/mapa"
)

var assinaturaPNG = []byte("\x89PNG\r\n\x1a\n")

// empresaDoMapa monta uma empresa com a localização ligada e um PC marcado com "Mostra o mapa".
func empresaDoMapa(t *testing.T, opcoes ...apitest.Opcao) (a *apitest.Ambiente, e banco.Empresa, pc string) {
	t.Helper()
	a = apitest.Novo(t, opcoes...)
	e = a.Empresa("ACME Comércio Ltda")
	if err := a.Banco.LigarLocalizacao(t.Context(), e.ID, true); err != nil {
		t.Fatal(err)
	}
	return a, e, pcDoMapa(a, e, "PC-MAPA", "", "")
}

func TestRotaMapa_SoNoPCMarcado(t *testing.T) {
	a, e, pc := empresaDoMapa(t)
	resp := a.Pedir(pc, "GET", "/api/v1/mapa/3/2/5.png", nil)
	corpo, _ := io.ReadAll(resp.Body)
	if resp.StatusCode != 200 || resp.Header.Get("Content-Type") != "image/png" ||
		resp.Header.Get("Cache-Control") != "private, max-age=86400" || !bytes.HasPrefix(corpo, assinaturaPNG) {
		t.Fatalf("PC marcado: %d %q %q %d bytes", resp.StatusCode, resp.Header.Get("Content-Type"),
			resp.Header.Get("Cache-Control"), len(corpo))
	}

	// Um PC da mesma empresa sem a marca, mesmo com uma pessoa nele.
	sem := a.Ligar(e.Codigo, "PC-SEM-MARCA")
	a.Entrar(sem, "2005", "Fulano da Silva")
	esperarErro(t, a.Pedir(sem, "GET", "/api/v1/mapa/3/2/5.png", nil), 403, "semMapa")
	// O 403 vem antes do 400.
	esperarErro(t, a.Pedir(sem, "GET", "/api/v1/mapa/3/2/abc.png", nil), 403, "semMapa")

	// O celular nunca.
	cel, _ := ligarCelular(a, e, "CELULAR-02")
	esperarErro(t, a.Pedir(cel, "GET", "/api/v1/mapa/3/2/5.png", nil), 403, "semMapa")

	// Sem chave e com chave que não existe: 401.
	esperarErro(t, a.Pedir("", "GET", "/api/v1/mapa/3/2/5.png", nil), 401, "chave")
	esperarErro(t, a.Pedir("nao-existe", "GET", "/api/v1/mapa/3/2/5.png", nil), 401, "chave")

	// Outra empresa, com o PC marcado mas a localização desligada: 403.
	b := a.Empresa("Beta Transportes Ltda")
	pcB := pcDoMapa(a, b, "PC-MAPA-B", "", "")
	esperarErro(t, a.Pedir(pcB, "GET", "/api/v1/mapa/3/2/5.png", nil), 403, "semMapa")
	// Ligada, o PC marcado da outra empresa passa.
	if err := a.Banco.LigarLocalizacao(t.Context(), b.ID, true); err != nil {
		t.Fatal(err)
	}
	if st := a.Pedir(pcB, "GET", "/api/v1/mapa/3/2/5.png", nil).StatusCode; st != 200 {
		t.Fatalf("outra empresa ligada: %d", st)
	}
	// Desligando a localização da empresa A, o PC dela perde o mapa.
	if err := a.Banco.LigarLocalizacao(t.Context(), e.ID, false); err != nil {
		t.Fatal(err)
	}
	esperarErro(t, a.Pedir(pc, "GET", "/api/v1/mapa/3/2/5.png", nil), 403, "semMapa")
}

func TestRotaMapa_Invalido(t *testing.T) {
	a, _, pc := empresaDoMapa(t)
	for _, caminho := range []string{
		"/api/v1/mapa/3/2/abc.png", "/api/v1/mapa/3/2/5", "/api/v1/mapa/3/2/5.jpg", "/api/v1/mapa/3/2/.png",
		"/api/v1/mapa/3/2/-1.png", "/api/v1/mapa/3/2/+1.png", "/api/v1/mapa/3/2/05.png", "/api/v1/mapa/3/2/5.PNG",
		"/api/v1/mapa/3/2/5.png.png", "/api/v1/mapa/3/2/1e1.png", "/api/v1/mapa/3/2/99999999999999999999.png",
		"/api/v1/mapa/3/8/0.png", "/api/v1/mapa/3/0/8.png", "/api/v1/mapa/20/0/0.png", "/api/v1/mapa/-1/0/0.png",
		"/api/v1/mapa/x/0/0.png", "/api/v1/mapa/3/x/0.png", "/api/v1/mapa/0/1/0.png",
	} {
		t.Run(caminho, func(t *testing.T) {
			esperarErro(t, a.Pedir(pc, "GET", caminho, nil), 400, "invalido")
		})
	}
	for _, caminho := range []string{"/api/v1/mapa/0/0/0.png", "/api/v1/mapa/19/524287/524287.png",
		"/api/v1/mapa/3/7/7.png"} {
		if st := a.Pedir(pc, "GET", caminho, nil).StatusCode; st != 200 {
			t.Errorf("%s: %d", caminho, st)
		}
	}
	// Só o GET.
	if st := a.Pedir(pc, "POST", "/api/v1/mapa/3/2/5.png", nil).StatusCode; st == 200 {
		t.Fatalf("POST: %d", st)
	}
}

func TestRotaMapa_Indisponivel(t *testing.T) {
	entrou := make(chan struct{}, 10)
	solta := make(chan struct{})
	var chamadas atomic.Int32
	cliente := &http.Client{Transport: roundTrip(func(*http.Request) (*http.Response, error) {
		chamadas.Add(1)
		entrou <- struct{}{}
		<-solta
		return nil, errors.New("fora do ar")
	})}
	m, err := mapa.Novo(mapa.Config{Pasta: t.TempDir() + "/mapa", Cliente: cliente})
	if err != nil {
		t.Fatal(err)
	}
	a, e, pc := empresaDoMapa(t, apitest.ComMapa(m))
	log := capturarLog(t) // depois do apitest.Novo, que o silencia
	// Um motorista na lista, para a resposta ter o que mostrar.
	cel, _ := ligarCelular(a, e, "CELULAR-LISTA")
	pessoa := a.Entrar(cel, "2007", "Motorista Sete").ID
	if err := a.Banco.MarcarManda(t.Context(), e.ID, pessoa, true); err != nil {
		t.Fatal(err)
	}
	lista := func() {
		t.Helper()
		resp := a.Pedir(pc, "GET", rotaMotoristas, nil)
		if resp.StatusCode != 200 {
			t.Fatalf("a lista dos motoristas respondeu %d", resp.StatusCode)
		}
		if r := apitest.LerJSON[respostaMotoristas](t, resp); len(r.Motoristas) != 1 {
			t.Fatalf("lista = %+v", r)
		}
	}

	// A busca fica pendurada no servidor de fora...
	fim := make(chan int, 1)
	go func() {
		req, _ := http.NewRequestWithContext(t.Context(), "GET", a.Servidor.URL+"/api/v1/mapa/3/2/5.png", nil)
		req.Header.Set("Authorization", "Bearer "+pc)
		resp, err := a.Servidor.Client().Do(req)
		if err != nil {
			fim <- -1
			return
		}
		defer resp.Body.Close()
		fim <- resp.StatusCode
	}()
	select {
	case <-entrou:
	case <-time.After(5 * time.Second):
		t.Fatal("a busca não chegou ao servidor de fora")
	}
	// ... e a lista dos motoristas segue respondendo.
	lista()
	close(solta)
	select {
	case st := <-fim:
		if st != 503 {
			t.Fatalf("a imagem respondeu %d; queria 503", st)
		}
	case <-time.After(5 * time.Second):
		t.Fatal("a imagem não respondeu")
	}

	// Dentro da pausa de 30 s: outra imagem responde 503 mapa na hora, sem ir ao servidor de fora.
	esperarErro(t, a.Pedir(pc, "GET", "/api/v1/mapa/3/3/3.png", nil), 503, "mapa")
	lista()
	if n := chamadas.Load(); n != 1 {
		t.Fatalf("chamadas ao servidor de fora = %d; queria 1", n)
	}
	// O log não leva a posição da imagem.
	for _, l := range log.todas() {
		if strings.Contains(l, "3/2/5") || strings.Contains(l, "/3/3") {
			t.Fatalf("o log leva a posição: %q", l)
		}
	}
}

type roundTrip func(*http.Request) (*http.Response, error)

func (f roundTrip) RoundTrip(r *http.Request) (*http.Response, error) { return f(r) }

func TestRotaMapa_LimiteProprio(t *testing.T) {
	a, _, pc := empresaDoMapa(t)
	// Gasta os 600 do limite geral: as imagens do mapa não dependem dele.
	for i := 1; i <= 600; i++ {
		if st := a.Pedir(pc, "GET", rotaLocalizacao, nil).StatusCode; st != 200 {
			t.Fatalf("pedido %d: %d", i, st)
		}
	}
	esperarErro(t, a.Pedir(pc, "GET", rotaLocalizacao, nil), 429, "limite")
	for i := 1; i <= 1200; i++ {
		resp := a.Pedir(pc, "GET", "/api/v1/mapa/3/2/5.png", nil)
		io.Copy(io.Discard, resp.Body)
		if resp.StatusCode != 200 {
			t.Fatalf("imagem %d: %d", i, resp.StatusCode)
		}
	}
	e := esperarErro(t, a.Pedir(pc, "GET", "/api/v1/mapa/3/2/5.png", nil), 429, "limite")
	if e.EsperarSegundos < 1 || e.EsperarSegundos > 60 {
		t.Fatalf("esperarSegundos = %d", e.EsperarSegundos)
	}
	// Um minuto depois, tudo volta.
	a.Relogio.Avancar(time.Minute)
	if st := a.Pedir(pc, "GET", "/api/v1/mapa/3/2/5.png", nil).StatusCode; st != 200 {
		t.Fatalf("um minuto depois: %d", st)
	}
}

// As imagens não contam nos 600: depois de 700 imagens (mais do que o geral deixaria), o resto da API responde.
func TestRotaMapa_NaoContaNosSeiscentos(t *testing.T) {
	a, _, pc := empresaDoMapa(t)
	for i := 1; i <= 700; i++ {
		resp := a.Pedir(pc, "GET", "/api/v1/mapa/3/2/5.png", nil)
		io.Copy(io.Discard, resp.Body)
		if resp.StatusCode != 200 {
			t.Fatalf("imagem %d: %d", i, resp.StatusCode)
		}
	}
	if st := a.Pedir(pc, "GET", rotaLocalizacao, nil).StatusCode; st != 200 {
		t.Fatalf("GET /localizacao depois de 700 imagens: %d", st)
	}
}

func TestRotaMapa_SemMapaNaoHaRota(t *testing.T) {
	a, _, pc := empresaDoMapa(t, apitest.SemMapa())
	esperarErro(t, a.Pedir(pc, "GET", "/api/v1/mapa/3/2/5.png", nil), 404, "naoEncontrado")
	r := apitest.LerJSON[respostaLocalizacao](t, a.Pedir(pc, "GET", rotaLocalizacao, nil))
	if r.CreditoMapa != "© OpenStreetMap" {
		t.Fatalf("creditoMapa sem mapa = %q", r.CreditoMapa)
	}
}

func TestRotaMapa_Credito(t *testing.T) {
	m, err := mapa.Novo(mapa.Config{Teste: true, Credito: "© Mapa de Teste"})
	if err != nil {
		t.Fatal(err)
	}
	a, _, pc := empresaDoMapa(t, apitest.ComMapa(m))
	r := apitest.LerJSON[respostaLocalizacao](t, a.Pedir(pc, "GET", rotaLocalizacao, nil))
	if r.CreditoMapa != "© Mapa de Teste" {
		t.Fatalf("creditoMapa = %q", r.CreditoMapa)
	}
}

// todas devolve as linhas do log, cada uma como "mensagem chave=valor ...".
func (r *registroLog) todas() []string {
	r.mu.Lock()
	defer r.mu.Unlock()
	var out []string
	for _, rec := range r.linhas {
		s := rec.Message
		rec.Attrs(func(a slog.Attr) bool {
			s += " " + a.Key + "=" + a.Value.String()
			return true
		})
		out = append(out, s)
	}
	return out
}

// A cópia é de cada empresa: a imagem que a empresa A guardou não sai para a B, nem na pausa depois de uma falha.
func TestRotaMapa_CopiaPorEmpresa(t *testing.T) {
	var chamadas atomic.Int32
	var fora atomic.Bool
	cliente := &http.Client{Transport: roundTrip(func(*http.Request) (*http.Response, error) {
		chamadas.Add(1)
		if fora.Load() {
			return nil, errors.New("fora do ar")
		}
		return &http.Response{StatusCode: 200, Header: http.Header{},
			Body: io.NopCloser(bytes.NewReader(append(append([]byte{}, assinaturaPNG...), 1, 2, 3)))}, nil
	})}
	m, err := mapa.Novo(mapa.Config{Pasta: t.TempDir() + "/mapa", Cliente: cliente})
	if err != nil {
		t.Fatal(err)
	}
	a, ea, pcA := empresaDoMapa(t, apitest.ComMapa(m))
	_ = ea
	eb := a.Empresa("Beta Transportes Ltda")
	if err := a.Banco.LigarLocalizacao(t.Context(), eb.ID, true); err != nil {
		t.Fatal(err)
	}
	pcB := pcDoMapa(a, eb, "PC-MAPA-B", "", "")

	if st := a.Pedir(pcA, "GET", "/api/v1/mapa/3/2/5.png", nil).StatusCode; st != 200 || chamadas.Load() != 1 {
		t.Fatalf("A: %d, %d chamadas", st, chamadas.Load())
	}
	if st := a.Pedir(pcB, "GET", "/api/v1/mapa/3/2/5.png", nil).StatusCode; st != 200 || chamadas.Load() != 2 {
		t.Fatalf("B: %d, %d chamadas; a imagem da A não podia sair para a B", st, chamadas.Load())
	}
	// Na pausa: só a A tem a imagem 3/6/6.
	if st := a.Pedir(pcA, "GET", "/api/v1/mapa/3/6/6.png", nil).StatusCode; st != 200 {
		t.Fatalf("A 3/6/6: %d", st)
	}
	fora.Store(true)
	esperarErro(t, a.Pedir(pcB, "GET", "/api/v1/mapa/3/1/1.png", nil), 503, "mapa") // começa a pausa
	n := chamadas.Load()
	esperarErro(t, a.Pedir(pcB, "GET", "/api/v1/mapa/3/6/6.png", nil), 503, "mapa")
	if st := a.Pedir(pcA, "GET", "/api/v1/mapa/3/6/6.png", nil).StatusCode; st != 200 {
		t.Fatalf("A na pausa: %d", st)
	}
	if chamadas.Load() != n {
		t.Fatal("a pausa chamou o servidor de fora")
	}
}
