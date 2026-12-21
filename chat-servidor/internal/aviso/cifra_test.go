package aviso

import (
	"bytes"
	"crypto/rand"
	"encoding/base64"
	"encoding/json"
	"os"
	"testing"
)

// vetor é o testdata/vetor.json, calculado fora do Go (com a biblioteca cryptography do Python).
type vetor struct {
	Chave   string `json:"chave"`
	Nonce   string `json:"nonce"`
	Titulo  string `json:"titulo"`
	Texto   string `json:"texto"`
	Claro   string `json:"claro"`
	Cifrado string `json:"cifrado"`
}

func lerVetor(t *testing.T) (v vetor, chave, nonce []byte) {
	t.Helper()
	dados, err := os.ReadFile("testdata/vetor.json")
	if err != nil {
		t.Fatal(err)
	}
	if err := json.Unmarshal(dados, &v); err != nil {
		t.Fatal(err)
	}
	if chave, err = base64.StdEncoding.DecodeString(v.Chave); err != nil {
		t.Fatal(err)
	}
	if nonce, err = base64.StdEncoding.DecodeString(v.Nonce); err != nil {
		t.Fatal(err)
	}
	return v, chave, nonce
}

func chaveDeTeste() []byte {
	k := make([]byte, 32)
	for i := range k {
		k[i] = byte(100 + i)
	}
	return k
}

func TestCifrar_VoltaPeloDecifrar(t *testing.T) {
	k := chaveDeTeste()
	c, err := Cifrar(k, "Ana", "Oi 🚚", rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	titulo, texto, err := Decifrar(k, c)
	if err != nil || titulo != "Ana" || texto != "Oi 🚚" {
		t.Fatalf("Decifrar = %q, %q, %v", titulo, texto, err)
	}
}

// O Cifrar com a chave e o nonce do vetor dá o cifrado que o Python calculou, e o Decifrar volta.
func TestCifrar_Vetor(t *testing.T) {
	v, chave, nonce := lerVetor(t)
	c, err := Cifrar(chave, v.Titulo, v.Texto, bytes.NewReader(nonce))
	if err != nil {
		t.Fatal(err)
	}
	if c != v.Cifrado {
		t.Fatalf("Cifrar =\n%s\nqueria\n%s", c, v.Cifrado)
	}
	titulo, texto, err := Decifrar(chave, v.Cifrado)
	if err != nil || titulo != v.Titulo || texto != v.Texto {
		t.Fatalf("Decifrar = %q, %q, %v", titulo, texto, err)
	}
}

func TestCifrar_NonceNovoACadaVez(t *testing.T) {
	k := chaveDeTeste()
	a, err1 := Cifrar(k, "Ana", "Oi", rand.Reader)
	b, err2 := Cifrar(k, "Ana", "Oi", rand.Reader)
	if err1 != nil || err2 != nil {
		t.Fatal(err1, err2)
	}
	if a == b {
		t.Fatal("dois Cifrar deram o mesmo cifrado")
	}
}

func TestCifrar_ChaveDeOutroTamanho(t *testing.T) {
	for _, n := range []int{0, 16, 31, 33} {
		if _, err := Cifrar(make([]byte, n), "Ana", "Oi", rand.Reader); err == nil {
			t.Errorf("chave de %d bytes: sem erro", n)
		}
	}
}

func TestDecifrar_Recusa(t *testing.T) {
	v, chave, _ := lerVetor(t)
	bom, _ := base64.StdEncoding.DecodeString(v.Cifrado)
	mexido := bytes.Clone(bom)
	mexido[len(mexido)-1] ^= 0x01
	casos := map[string]string{
		"não é base64":   "não é base64",
		"curto demais":   base64.StdEncoding.EncodeToString(bom[:27]),
		"um byte mexido": base64.StdEncoding.EncodeToString(mexido),
	}
	for nome, c := range casos {
		if _, _, err := Decifrar(chave, c); err == nil {
			t.Errorf("%s: sem erro", nome)
		}
	}
	if _, _, err := Decifrar(make([]byte, 31), v.Cifrado); err == nil {
		t.Error("chave de 31 bytes: sem erro")
	}
	if _, _, err := Decifrar(chaveDeTeste(), v.Cifrado); err == nil {
		t.Error("outra chave: sem erro")
	}
}
