package api_test

import (
	"bytes"
	"errors"
	"io"
	"net/http"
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
	cliente := &http.Client{Transport: roundTrip(func(*http.Request) (*http.Response, error) {
		return nil, errors.New("fora do ar")
	})}
	m, err := mapa.Novo(mapa.Config{Pasta: t.TempDir() + "/mapa", Cliente: cliente})
	if err != nil {
		t.Fatal(err)
	}
	a, _, pc := empresaDoMapa(t, apitest.ComMapa(m))
	e := esperarErro(t, a.Pedir(pc, "GET", "/api/v1/mapa/3/2/5.png", nil), 503, "mapa")
	_ = e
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
