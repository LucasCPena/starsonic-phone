package api_test

import (
	"compress/gzip"
	"encoding/json"
	"io"
	"net/http"
	"strings"
	"testing"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
)

const (
	rotaContatos   = "/api/v1/empresa/contatos"
	versaoContatos = "0123456789abcdef0123456789abcdef"
	linkContatos   = "https://planilha.exemplo.test/lista"
	listaContatos  = `[{"nome":"Helena Costa","numero":"11911112222","obs":"Financeiro"},` +
		`{"nome":"Igor Mendes","numero":"11933334444"}]`
	vazioContatos = `{"versao":"","lidaEm":0,"contatos":[]}`
)

// poeLista grava na empresa a lista de contatos de teste, lida em 1793790000000.
func poeLista(t *testing.T, a *apitest.Ambiente, empresaID int64) {
	t.Helper()
	ctx := t.Context()
	if err := a.Banco.GuardarLinkDaLista(ctx, empresaID, linkContatos); err != nil {
		t.Fatalf("guardar o link: %v", err)
	}
	ok, _, err := a.Banco.GuardarLeituraDaLista(ctx, empresaID, linkContatos, listaContatos, versaoContatos, 2,
		1793790000000)
	if err != nil || !ok {
		t.Fatalf("guardar a leitura: %v (gravou: %v)", err, ok)
	}
}

// pedirContatos faz o GET dos contatos com os cabeçalhos dados (pares nome, valor).
func pedirContatos(t *testing.T, a *apitest.Ambiente, chave string, cab ...string) *http.Response {
	t.Helper()
	req, err := http.NewRequestWithContext(t.Context(), "GET", a.Servidor.URL+rotaContatos, nil)
	if err != nil {
		t.Fatalf("pedido: %v", err)
	}
	if chave != "" {
		req.Header.Set("Authorization", "Bearer "+chave)
	}
	for i := 0; i+1 < len(cab); i += 2 {
		req.Header.Set(cab[i], cab[i+1])
	}
	// O cliente de teste pede o gzip e descompacta sozinho quando o cabeçalho não é posto à mão.
	tr := a.Servidor.Client().Transport.(*http.Transport).Clone()
	tr.DisableCompression = true
	cli := *a.Servidor.Client()
	cli.Transport = tr
	resp, err := cli.Do(req)
	if err != nil {
		t.Fatalf("GET %s: %v", rotaContatos, err)
	}
	t.Cleanup(func() { resp.Body.Close() })
	return resp
}

func corpoDe(t *testing.T, resp *http.Response) string {
	t.Helper()
	b, err := io.ReadAll(resp.Body)
	if err != nil {
		t.Fatalf("ler o corpo: %v", err)
	}
	return string(b)
}

func jsonIgual(t *testing.T, obtido, esperado string) {
	t.Helper()
	var o, e any
	if err := json.Unmarshal([]byte(obtido), &o); err != nil {
		t.Fatalf("o corpo não é JSON: %v: %q", err, obtido)
	}
	if err := json.Unmarshal([]byte(esperado), &e); err != nil {
		t.Fatalf("esperado: %v", err)
	}
	ob, _ := json.Marshal(o)
	eb, _ := json.Marshal(e)
	if string(ob) != string(eb) {
		t.Fatalf("corpo %s, queria %s", ob, eb)
	}
}

func TestContatosDaEmpresa_SemLista(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("Empresa A")
	chave := a.Ligar(e.Codigo, "PC")
	resp := pedirContatos(t, a, chave)
	if resp.StatusCode != 200 {
		t.Fatalf("status %d", resp.StatusCode)
	}
	for _, cab := range []string{"ETag", "Lista-Lida-Em"} {
		if v := resp.Header.Get(cab); v != "" {
			t.Errorf("%s %q, queria nenhum", cab, v)
		}
	}
	if v := resp.Header.Get("Cache-Control"); v != "private, no-cache" {
		t.Errorf("Cache-Control %q", v)
	}
	jsonIgual(t, corpoDe(t, resp), vazioContatos)
}

func TestContatosDaEmpresa_ComLista(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("Empresa A")
	chave := a.Ligar(e.Codigo, "PC")
	poeLista(t, a, e.ID)
	resp := pedirContatos(t, a, chave)
	if resp.StatusCode != 200 {
		t.Fatalf("status %d", resp.StatusCode)
	}
	if v := resp.Header.Get("ETag"); v != `"`+versaoContatos+`"` {
		t.Errorf("ETag %q", v)
	}
	for cab, esperado := range map[string]string{
		"Cache-Control":          "private, no-cache",
		"Content-Type":           "application/json; charset=utf-8",
		"X-Content-Type-Options": "nosniff",
		"Lista-Lida-Em":          "1793790000000",
	} {
		if v := resp.Header.Get(cab); v != esperado {
			t.Errorf("%s %q, queria %q", cab, v, esperado)
		}
	}
	corpo := corpoDe(t, resp)
	jsonIgual(t, corpo, `{"versao":"`+versaoContatos+`","lidaEm":1793790000000,"contatos":`+listaContatos+`}`)
	if strings.Contains(corpo, `"obs":""`) || strings.Count(corpo, `"obs"`) != 1 {
		t.Errorf("o obs só vem quando não é vazio: %s", corpo)
	}
	if strings.Index(corpo, "Helena") > strings.Index(corpo, "Igor") {
		t.Errorf("a ordem mudou: %s", corpo)
	}
}

func TestContatosDaEmpresa_304(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("Empresa A")
	chave := a.Ligar(e.Codigo, "PC")
	poeLista(t, a, e.ID)
	etag := `"` + versaoContatos + `"`
	casos := []struct {
		nome, valor string
		status      int
	}{
		{"igual", etag, 304},
		{"outra", `"outra"`, 200},
		{"fraco", "W/" + etag, 304},
		{"entre outras", `"a", ` + etag, 304},
		{"asterisco", "*", 304},
	}
	for _, c := range casos {
		t.Run(c.nome, func(t *testing.T) {
			resp := pedirContatos(t, a, chave, "If-None-Match", c.valor)
			if resp.StatusCode != c.status {
				t.Fatalf("status %d, queria %d", resp.StatusCode, c.status)
			}
			if v := resp.Header.Get("ETag"); v != etag {
				t.Errorf("ETag %q", v)
			}
			if v := resp.Header.Get("Cache-Control"); v != "private, no-cache" {
				t.Errorf("Cache-Control %q", v)
			}
			if v := resp.Header.Get("Lista-Lida-Em"); v != "1793790000000" {
				t.Errorf("Lista-Lida-Em %q, queria a hora da última leitura boa", v)
			}
			if c.status == 304 {
				if corpo := corpoDe(t, resp); corpo != "" {
					t.Errorf("o 304 veio com corpo: %q", corpo)
				}
			}
		})
	}
}

// Cada leitura boa da planilha muda o lidaEm, também quando a lista (e a versão) fica a mesma: o 304 leva a hora da
// leitura nova, e o celular mostra a última leitura, como a página da empresa.
func TestContatosDaEmpresa_304ComALeituraNova(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("Empresa A")
	chave := a.Ligar(e.Codigo, "PC")
	poeLista(t, a, e.ID)
	ok, _, err := a.Banco.GuardarLeituraDaLista(t.Context(), e.ID, linkContatos, listaContatos, versaoContatos, 2,
		1793790900000)
	if err != nil || !ok {
		t.Fatalf("guardar a leitura nova: %v (gravou: %v)", err, ok)
	}
	resp := pedirContatos(t, a, chave, "If-None-Match", `"`+versaoContatos+`"`)
	if resp.StatusCode != 304 {
		t.Fatalf("status %d, queria 304 (a mesma versão)", resp.StatusCode)
	}
	if v := resp.Header.Get("Lista-Lida-Em"); v != "1793790900000" {
		t.Fatalf("Lista-Lida-Em %q, queria a hora da leitura nova", v)
	}
}

func TestContatosDaEmpresa_Gzip(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("Empresa A")
	chave := a.Ligar(e.Codigo, "PC")
	poeLista(t, a, e.ID)
	esperado := `{"versao":"` + versaoContatos + `","lidaEm":1793790000000,"contatos":` + listaContatos + `}`

	resp := pedirContatos(t, a, chave, "Accept-Encoding", "gzip")
	if resp.StatusCode != 200 {
		t.Fatalf("status %d", resp.StatusCode)
	}
	if v := resp.Header.Get("Content-Encoding"); v != "gzip" {
		t.Fatalf("Content-Encoding %q", v)
	}
	if v := strings.Join(resp.Header.Values("Vary"), ","); !strings.Contains(v, "Accept-Encoding") {
		t.Errorf("Vary %q, queria o Accept-Encoding", v)
	}
	zr, err := gzip.NewReader(resp.Body)
	if err != nil {
		t.Fatalf("o corpo não é gzip: %v", err)
	}
	dados, err := io.ReadAll(zr)
	if err != nil {
		t.Fatalf("descompactar: %v", err)
	}
	jsonIgual(t, string(dados), esperado)

	for nome, cab := range map[string][]string{
		"q zero":        {"Accept-Encoding", "gzip;q=0"},
		"sem cabeçalho": nil,
	} {
		t.Run(nome, func(t *testing.T) {
			r := pedirContatos(t, a, chave, cab...)
			if v := r.Header.Get("Content-Encoding"); v != "" {
				t.Errorf("Content-Encoding %q, queria nenhum", v)
			}
			jsonIgual(t, corpoDe(t, r), esperado)
		})
	}
}

func TestContatosDaEmpresa_SoDaPropriaEmpresa(t *testing.T) {
	a := apitest.Novo(t)
	ea, eb := a.Empresa("Empresa A"), a.Empresa("Empresa B")
	chaveB := a.Ligar(eb.Codigo, "PC")
	poeLista(t, a, ea.ID)
	resp := pedirContatos(t, a, chaveB)
	corpo := corpoDe(t, resp)
	if resp.StatusCode != 200 || strings.Contains(corpo, "Helena") {
		t.Fatalf("status %d, corpo %s", resp.StatusCode, corpo)
	}
	jsonIgual(t, corpo, vazioContatos)
}

func TestContatosDaEmpresa_SemPessoa(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("Empresa A")
	chave := a.Ligar(e.Codigo, "PC") // ligado, sem ninguém ter entrado
	poeLista(t, a, e.ID)
	if resp := pedirContatos(t, a, chave); resp.StatusCode != 200 {
		t.Fatalf("status %d", resp.StatusCode)
	}
}

func TestContatosDaEmpresa_Chave(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("Empresa A")
	chave := a.Ligar(e.Codigo, "PC")
	poeLista(t, a, e.ID)
	confere := func(resp *http.Response) {
		t.Helper()
		if resp.StatusCode != 401 {
			t.Fatalf("status %d, queria 401", resp.StatusCode)
		}
		var c struct {
			Erro string `json:"erro"`
		}
		if err := json.Unmarshal([]byte(corpoDe(t, resp)), &c); err != nil || c.Erro != "chave" {
			t.Fatalf("erro %q (%v), queria chave", c.Erro, err)
		}
	}
	confere(pedirContatos(t, a, ""))
	if resp := a.Pedir(chave, "DELETE", "/api/v1/computadores/eu", nil); resp.StatusCode != 204 {
		t.Fatalf("tirar o aparelho respondeu %d", resp.StatusCode)
	}
	confere(pedirContatos(t, a, chave))
}

func TestContatosDaEmpresa_ListaTirada(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("Empresa A")
	chave := a.Ligar(e.Codigo, "PC")
	poeLista(t, a, e.ID)
	if resp := pedirContatos(t, a, chave); resp.Header.Get("ETag") == "" {
		t.Fatal("a lista não chegou")
	}
	if _, err := a.Banco.TirarListaDaEmpresa(t.Context(), e.ID); err != nil {
		t.Fatalf("tirar a lista: %v", err)
	}
	resp := pedirContatos(t, a, chave)
	if resp.StatusCode != 200 || resp.Header.Get("ETag") != "" {
		t.Fatalf("status %d, ETag %q", resp.StatusCode, resp.Header.Get("ETag"))
	}
	jsonIgual(t, corpoDe(t, resp), vazioContatos)
}
