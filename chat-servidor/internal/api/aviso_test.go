package api_test

import (
	"encoding/base64"
	"net/http"
	"strings"
	"testing"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
)

const rotaDoAviso = "/api/v1/computadores/eu/aviso"

// chaveDoAvisoB64 é o base64 de uma chave do aviso de n bytes (1, 2, 3…).
func chaveDoAvisoB64(n int) string {
	b := make([]byte, n)
	for i := range b {
		b[i] = byte(i + 1)
	}
	return base64.StdEncoding.EncodeToString(b)
}

func corpoDoAviso(token, ambiente, chave string, naoPerturbe bool) map[string]any {
	return map[string]any{"token": token, "ambiente": ambiente, "chave": chave, "naoPerturbe": naoPerturbe}
}

// registrosDoAviso conta os registros do aparelho, e os que têm o token dado.
func registrosDoAviso(a *apitest.Ambiente, id int64, token string) (todos, comOToken int) {
	a.T.Helper()
	return a.Contar(`SELECT COUNT(*) FROM avisos_do_iphone WHERE computador_id = ?`, id),
		a.Contar(`SELECT COUNT(*) FROM avisos_do_iphone WHERE computador_id = ? AND token = ?`, id, token)
}

func TestAviso_Guarda(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	chave, id := ligarCelular(a, e, "CEL-1")
	token := strings.Repeat("AB", 32)
	resp := a.Pedir(chave, "PUT", rotaDoAviso, corpoDoAviso(token, "teste", chaveDoAvisoB64(32), true))
	if resp.StatusCode != http.StatusNoContent {
		t.Fatalf("PUT: %d", resp.StatusCode)
	}
	if n := a.Contar(`SELECT COUNT(*) FROM avisos_do_iphone
	                   WHERE computador_id = ? AND token = ? AND ambiente = 'teste' AND nao_perturbe = 1 AND chave = ?`,
		id, strings.Repeat("ab", 32), mustB64(t, chaveDoAvisoB64(32))); n != 1 {
		t.Fatalf("o registro no banco: %d linhas", n)
	}
}

func mustB64(t *testing.T, s string) []byte {
	t.Helper()
	b, err := base64.StdEncoding.DecodeString(s)
	if err != nil {
		t.Fatal(err)
	}
	return b
}

func TestAviso_ComputadorNaoPode(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	chave := a.Ligar(e.Codigo, "PC-1")
	esperarErro(t, a.Pedir(chave, "PUT", rotaDoAviso,
		corpoDoAviso(strings.Repeat("ab", 32), "producao", chaveDoAvisoB64(32), false)), http.StatusForbidden, "proibido")
	esperarErro(t, a.Pedir(chave, "DELETE", rotaDoAviso, nil), http.StatusForbidden, "proibido")
	// O 403 vem antes do corpo: um computador com um corpo errado também recebe 403.
	esperarErro(t, a.Pedir(chave, "PUT", rotaDoAviso, "não é JSON"), http.StatusForbidden, "proibido")
}

func TestAviso_Invalido(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	chave, id := ligarCelular(a, e, "CEL-1")
	bom := strings.Repeat("ab", 32)
	casos := []struct {
		nome  string
		corpo any
		campo string
	}{
		{"token curto", corpoDoAviso("abc", "producao", chaveDoAvisoB64(32), false), "token"},
		{"token de 63", corpoDoAviso(strings.Repeat("a", 63), "producao", chaveDoAvisoB64(32), false), "token"},
		{"token de 202", corpoDoAviso(strings.Repeat("a", 202), "producao", chaveDoAvisoB64(32), false), "token"},
		{"token que não é hex", corpoDoAviso(strings.Repeat("zz", 32), "producao", chaveDoAvisoB64(32), false), "token"},
		{"sem token", map[string]any{"ambiente": "producao", "chave": chaveDoAvisoB64(32), "naoPerturbe": false}, "token"},
		{"ambiente prod", corpoDoAviso(bom, "prod", chaveDoAvisoB64(32), false), "ambiente"},
		{"chave de 31 bytes", corpoDoAviso(bom, "producao", chaveDoAvisoB64(31), false), "chave"},
		{"chave de 33 bytes", corpoDoAviso(bom, "producao", chaveDoAvisoB64(33), false), "chave"},
		{"chave que não é base64", corpoDoAviso(bom, "producao", "não é base64", false), "chave"},
		{"sem naoPerturbe", map[string]any{"token": bom, "ambiente": "producao", "chave": chaveDoAvisoB64(32)}, "naoPerturbe"},
		{"não é JSON", "não é JSON", ""},
		{"token de outro tipo", map[string]any{"token": 12, "ambiente": "producao", "chave": chaveDoAvisoB64(32), "naoPerturbe": false}, ""},
	}
	for _, c := range casos {
		st, erro, campo := erroDe(t, a.Pedir(chave, "PUT", rotaDoAviso, c.corpo))
		if st != http.StatusBadRequest || erro != "invalido" || campo != c.campo {
			t.Errorf("%s: %d %q %q; queria 400 invalido %q", c.nome, st, erro, campo, c.campo)
		}
	}
	if todos, _ := registrosDoAviso(a, id, bom); todos != 0 {
		t.Fatalf("um corpo inválido guardou %d registro(s)", todos)
	}
}

func TestAviso_SemChave(t *testing.T) {
	a := apitest.Novo(t)
	esperarErro(t, a.Pedir("", "PUT", rotaDoAviso,
		corpoDoAviso(strings.Repeat("ab", 32), "producao", chaveDoAvisoB64(32), false)), http.StatusUnauthorized, "chave")
	esperarErro(t, a.Pedir("", "DELETE", rotaDoAviso, nil), http.StatusUnauthorized, "chave")
}

func TestAviso_Apaga(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	chave, id := ligarCelular(a, e, "CEL-1")
	token := strings.Repeat("ab", 32)
	if st := a.Pedir(chave, "PUT", rotaDoAviso, corpoDoAviso(token, "producao", chaveDoAvisoB64(32), false)).StatusCode; st != 204 {
		t.Fatalf("PUT: %d", st)
	}
	for range 2 {
		if st := a.Pedir(chave, "DELETE", rotaDoAviso, nil).StatusCode; st != http.StatusNoContent {
			t.Fatalf("DELETE: %d", st)
		}
	}
	if todos, _ := registrosDoAviso(a, id, token); todos != 0 {
		t.Fatalf("%d registro(s) depois do DELETE", todos)
	}
}

func TestAviso_DesligarApaga(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	chave, id := ligarCelular(a, e, "CEL-1")
	token := strings.Repeat("ab", 32)
	a.Pedir(chave, "PUT", rotaDoAviso, corpoDoAviso(token, "producao", chaveDoAvisoB64(32), false))
	if st := a.Pedir(chave, "DELETE", "/api/v1/computadores/eu", nil).StatusCode; st != http.StatusNoContent {
		t.Fatalf("DELETE /computadores/eu: %d", st)
	}
	if todos, _ := registrosDoAviso(a, id, token); todos != 0 {
		t.Fatalf("%d registro(s) depois de desligar", todos)
	}
}

func TestAviso_MesmoTokenEmOutroCelular(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	chave1, id1 := ligarCelular(a, e, "CEL-1")
	chave2, id2 := ligarCelular(a, e, "CEL-2")
	token := strings.Repeat("ab", 32)
	a.Pedir(chave1, "PUT", rotaDoAviso, corpoDoAviso(token, "producao", chaveDoAvisoB64(32), false))
	a.Pedir(chave2, "PUT", rotaDoAviso, corpoDoAviso(token, "producao", chaveDoAvisoB64(32), false))
	if t1, _ := registrosDoAviso(a, id1, token); t1 != 0 {
		t.Fatal("o primeiro celular ficou com o token")
	}
	if _, t2 := registrosDoAviso(a, id2, token); t2 != 1 {
		t.Fatal("o segundo celular ficou sem o token")
	}
}

// O celular que passa a outra pessoa perde o registro: o app registra de novo, com uma chave do aviso nova, e um
// aviso feito para a pessoa anterior não se abre mais nele (a revisão final). A mesma pessoa, e a primeira, mantêm.
func TestAviso_TrocaDePessoaApagaORegistro(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	chave, id := ligarCelular(a, e, "CEL-1")
	token := strings.Repeat("ab", 32)
	a.Pedir(chave, "PUT", rotaDoAviso, corpoDoAviso(token, "producao", chaveDoAvisoB64(32), false))
	a.Entrar(chave, "2004", "Beatriz") // a primeira pessoa: fica
	if todos, _ := registrosDoAviso(a, id, token); todos != 1 {
		t.Fatalf("a primeira pessoa apagou o registro: %d", todos)
	}
	a.Entrar(chave, "2004", "Beatriz") // a mesma pessoa: fica
	if todos, _ := registrosDoAviso(a, id, token); todos != 1 {
		t.Fatalf("a mesma pessoa apagou o registro: %d", todos)
	}
	a.Entrar(chave, "2006", "Daniela") // outra pessoa: sai
	if todos, _ := registrosDoAviso(a, id, token); todos != 0 {
		t.Fatalf("a troca de pessoa deixou o registro: %d", todos)
	}
}
