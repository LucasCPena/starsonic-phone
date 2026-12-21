package aviso

import (
	"crypto/rand"
	"encoding/json"
	"reflect"
	"strings"
	"testing"
)

func envioDeTeste(tipo Tipo) Envio {
	return Envio{
		ComputadorID: 12,
		Token:        strings.Repeat("ab", 32),
		Ambiente:     "producao",
		Chave:        chaveDeTeste(),
		Tipo:         tipo,
		Conversa:     7,
		Mensagem:     123,
		Titulo:       "Ana no Comercial",
		Texto:        "O pedido 4471 saiu",
		Numero:       3,
	}
}

// corpoComoMapa lê o corpo como JSON e tira o cifrado, para comparar o resto inteiro.
func corpoComoMapa(t *testing.T, corpo []byte) (resto map[string]any, cifrado string) {
	t.Helper()
	if err := json.Unmarshal(corpo, &resto); err != nil {
		t.Fatalf("o corpo não é JSON: %v\n%s", err, corpo)
	}
	if c, ok := resto["cifrado"].(string); ok {
		cifrado = c
		delete(resto, "cifrado")
	}
	return resto, cifrado
}

func TestMontarPedido_Mensagem(t *testing.T) {
	e := envioDeTeste(Mensagem)
	p, err := MontarPedido(e, rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	resto, cifrado := corpoComoMapa(t, p.Corpo)
	queria := map[string]any{
		"aps": map[string]any{
			"alert":           map[string]any{"title": "Chat", "body": "Nova mensagem"},
			"sound":           "default",
			"badge":           float64(3),
			"thread-id":       "conversa-7",
			"mutable-content": float64(1),
		},
		"conversa": float64(7),
		"mensagem": float64(123),
	}
	if !reflect.DeepEqual(resto, queria) {
		t.Fatalf("corpo = %v\nqueria %v", resto, queria)
	}
	titulo, texto, err := Decifrar(e.Chave, cifrado)
	if err != nil || titulo != "Ana no Comercial" || texto != "O pedido 4471 saiu" {
		t.Fatalf("cifrado: %q, %q, %v", titulo, texto, err)
	}
	if p.Prioridade != "10" || p.Agrupar != "conversa-7" {
		t.Fatalf("Prioridade %q, Agrupar %q", p.Prioridade, p.Agrupar)
	}
}

// O número zero também vai no badge da mensagem (ele apaga o número do ícone).
func TestMontarPedido_MensagemComNumeroZero(t *testing.T) {
	e := envioDeTeste(Mensagem)
	e.Numero = 0
	p, err := MontarPedido(e, rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	resto, _ := corpoComoMapa(t, p.Corpo)
	if b, ok := resto["aps"].(map[string]any)["badge"]; !ok || b != float64(0) {
		t.Fatalf("badge = %v (%v)", b, ok)
	}
}

func TestMontarPedido_Numero(t *testing.T) {
	p, err := MontarPedido(envioDeTeste(Numero), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	if string(p.Corpo) != `{"aps":{"badge":3}}` {
		t.Fatalf("corpo = %s", p.Corpo)
	}
	if p.Prioridade != "5" || p.Agrupar != "numero" {
		t.Fatalf("Prioridade %q, Agrupar %q", p.Prioridade, p.Agrupar)
	}
}

func TestMontarPedido_ComputadorNovo(t *testing.T) {
	e := envioDeTeste(ComputadorNovo)
	e.Conversa, e.Mensagem = 0, 0
	e.Titulo, e.Texto = "Chat", "Seu chat entrou em outro computador: RECEPCAO-02"
	p, err := MontarPedido(e, rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	resto, cifrado := corpoComoMapa(t, p.Corpo)
	queria := map[string]any{
		"aps": map[string]any{
			"alert":           map[string]any{"title": "Chat", "body": "Seu chat entrou em outro computador"},
			"sound":           "default",
			"thread-id":       "computador",
			"mutable-content": float64(1),
		},
		"conversa": float64(0),
	}
	if !reflect.DeepEqual(resto, queria) {
		t.Fatalf("corpo = %v\nqueria %v", resto, queria)
	}
	titulo, texto, err := Decifrar(e.Chave, cifrado)
	if err != nil || titulo != "Chat" || texto != "Seu chat entrou em outro computador: RECEPCAO-02" {
		t.Fatalf("cifrado: %q, %q, %v", titulo, texto, err)
	}
	if p.Prioridade != "10" || p.Agrupar != "computador" {
		t.Fatalf("Prioridade %q, Agrupar %q", p.Prioridade, p.Agrupar)
	}
}

// Os maiores textos possíveis cabem nos 4.096 bytes que a Apple aceita.
func TestMontarPedido_CabeNos4096Bytes(t *testing.T) {
	e := envioDeTeste(Mensagem)
	e.Conversa, e.Mensagem, e.Numero = 9_007_199_254_740_991, 9_007_199_254_740_991, 99_999
	e.Titulo = strings.Repeat("ç", 80) + " no " + strings.Repeat("ç", 60)
	e.Texto = strings.Repeat("🚚", 120) + "…"
	p, err := MontarPedido(e, rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	if len(p.Corpo) > 4096 {
		t.Fatalf("o corpo tem %d bytes", len(p.Corpo))
	}
}

func TestMontarPedido_TipoDesconhecido(t *testing.T) {
	if _, err := MontarPedido(envioDeTeste(Tipo(0)), rand.Reader); err == nil {
		t.Fatal("tipo 0: sem erro")
	}
}

// Uma chave errada no envio é um erro do MontarPedido, e não um aviso sem o cifrado.
func TestMontarPedido_ChaveErrada(t *testing.T) {
	e := envioDeTeste(Mensagem)
	e.Chave = make([]byte, 31)
	if _, err := MontarPedido(e, rand.Reader); err == nil {
		t.Fatal("chave de 31 bytes: sem erro")
	}
}
