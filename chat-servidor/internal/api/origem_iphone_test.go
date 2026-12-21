package api_test

import (
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/api"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
)

// pedirComOrigem faz o pedido com a Origin e, se a chave não é vazia, com o Authorization.
func pedirComOrigem(t *testing.T, base, chave, origem, metodo, caminho string) *http.Response {
	t.Helper()
	req, err := http.NewRequest(metodo, base+caminho, nil)
	if err != nil {
		t.Fatal(err)
	}
	if chave != "" {
		req.Header.Set("Authorization", "Bearer "+chave)
	}
	req.Header.Set("Origin", origem)
	req.Header.Set("Access-Control-Request-Method", "GET")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { resp.Body.Close() })
	return resp
}

// A origem do app do iPhone vale no CORS, ao lado da do Windows.
func TestOrigemIphone_CORS(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	chave, _ := a.LigarComPessoa(e, "2001", "Ana")
	resp := pedirComOrigem(t, a.Servidor.URL, chave, api.OrigemIphone, "GET", "/api/v1/conversas")
	if resp.StatusCode != 200 {
		t.Fatalf("GET: %d", resp.StatusCode)
	}
	if got := resp.Header.Get("Access-Control-Allow-Origin"); got != "starsonic-app://app" {
		t.Fatalf("Access-Control-Allow-Origin = %q", got)
	}
	resp = pedirComOrigem(t, a.Servidor.URL, "", api.OrigemIphone, "OPTIONS", "/api/v1/conversas")
	if resp.StatusCode != 204 || resp.Header.Get("Access-Control-Allow-Origin") != "starsonic-app://app" {
		t.Fatalf("OPTIONS: %d, %v", resp.StatusCode, resp.Header)
	}
}

// O canal dos eventos aceita a origem do app do iPhone.
func TestOrigemIphone_WebSocket(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	chave := a.Ligar(e.Codigo, "CEL-1")
	if _, _, err := a.Discar(a.Bilhete(chave), "starsonic-app://app"); err != nil {
		t.Fatalf("a origem do iPhone não conectou: %v", err)
	}
}

// Uma lista de origens da configuração troca a padrão inteira, como antes: o iPhone fica de fora.
func TestOrigemIphone_ForaComOrigensDaConfiguracao(t *testing.T) {
	a := apitest.Novo(t)
	srv := httptest.NewServer(api.Novo(api.Deps{Banco: a.Banco, Hub: a.Hub, Armazem: a.Armazem,
		Origens: []string{"http://127.0.0.1:5173"}}))
	t.Cleanup(srv.Close)
	resp := pedirComOrigem(t, srv.URL, "", api.OrigemIphone, "OPTIONS", "/api/v1/conversas")
	if got := resp.Header.Get("Access-Control-Allow-Origin"); got != "" {
		t.Fatalf("Access-Control-Allow-Origin = %q; queria vazio", got)
	}
}

// A lista padrão tem as duas origens, numa cópia que quem chama pode mudar.
func TestOrigensPadrao(t *testing.T) {
	o := api.OrigensPadrao()
	if len(o) != 2 || o[0] != "https://app.starsonic.local" || o[1] != "starsonic-app://app" {
		t.Fatalf("OrigensPadrao() = %v", o)
	}
	o[0] = "mexido"
	if api.OrigensPadrao()[0] != "https://app.starsonic.local" {
		t.Fatal("OrigensPadrao devolveu a mesma lista, e não uma cópia")
	}
}
