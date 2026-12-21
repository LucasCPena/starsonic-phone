package aviso

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/rsa"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"math/big"
	"strings"
	"testing"
	"time"
)

const (
	keyIDDeTeste  = "ABC123DEFG"
	teamIDDeTeste = "DEF456GHIJ"
)

// pemPKCS8 escreve a chave privada como o .p8 da Apple: o PEM "PRIVATE KEY" com o PKCS#8.
func pemPKCS8(t testing.TB, chave any) []byte {
	t.Helper()
	der, err := x509.MarshalPKCS8PrivateKey(chave)
	if err != nil {
		t.Fatal(err)
	}
	return pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der})
}

// p8DeTeste gera uma chave EC P-256 nova e devolve o PEM dela.
func p8DeTeste(t testing.TB) []byte {
	t.Helper()
	k, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	return pemPKCS8(t, k)
}

func TestLerChave_Recusa(t *testing.T) {
	rsaK, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	p384, err := ecdsa.GenerateKey(elliptic.P384(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	bom := p8DeTeste(t)
	casos := []struct {
		nome          string
		pem           []byte
		keyID, teamID string
	}{
		{"PEM quebrado", []byte("-----BEGIN PRIVATE KEY-----\nnada\n"), keyIDDeTeste, teamIDDeTeste},
		{"sem PEM", []byte("não é uma chave"), keyIDDeTeste, teamIDDeTeste},
		{"RSA", pemPKCS8(t, rsaK), keyIDDeTeste, teamIDDeTeste},
		{"P-384", pemPKCS8(t, p384), keyIDDeTeste, teamIDDeTeste},
		{"keyID de 9", bom, "ABC123DEF", teamIDDeTeste},
		{"keyID com minúscula", bom, "abc123DEFG", teamIDDeTeste},
		{"teamID com minúsculas", bom, keyIDDeTeste, "def456ghij"},
		{"teamID de 11", bom, keyIDDeTeste, "DEF456GHIJK"},
	}
	for _, c := range casos {
		if _, err := LerChave(c.pem, c.keyID, c.teamID); err == nil {
			t.Errorf("%s: sem erro", c.nome)
		}
	}
	if _, err := LerChave(bom, keyIDDeTeste, teamIDDeTeste); err != nil {
		t.Fatalf("a chave boa: %v", err)
	}
}

// partesDoJWT separa o JWT e lê o cabeçalho e o corpo.
func partesDoJWT(t *testing.T, jwt string) (cabecalho, corpo map[string]any, assinado, assinatura []byte) {
	t.Helper()
	partes := strings.Split(jwt, ".")
	if len(partes) != 3 {
		t.Fatalf("o JWT tem %d partes", len(partes))
	}
	ler := func(s string) []byte {
		b, err := base64.RawURLEncoding.DecodeString(s)
		if err != nil {
			t.Fatalf("a parte %q não é base64url sem '=': %v", s, err)
		}
		return b
	}
	if err := json.Unmarshal(ler(partes[0]), &cabecalho); err != nil {
		t.Fatal(err)
	}
	if err := json.Unmarshal(ler(partes[1]), &corpo); err != nil {
		t.Fatal(err)
	}
	return cabecalho, corpo, []byte(partes[0] + "." + partes[1]), ler(partes[2])
}

func TestChave_TokenAssinado(t *testing.T) {
	c, err := LerChave(p8DeTeste(t), keyIDDeTeste, teamIDDeTeste)
	if err != nil {
		t.Fatal(err)
	}
	agora := time.Date(2026, 12, 21, 15, 0, 0, 0, time.UTC)
	jwt, err := c.Token(agora)
	if err != nil {
		t.Fatal(err)
	}
	cab, corpo, assinado, sig := partesDoJWT(t, jwt)
	if len(cab) != 2 || cab["alg"] != "ES256" || cab["kid"] != keyIDDeTeste {
		t.Fatalf("cabeçalho %v", cab)
	}
	if len(corpo) != 2 || corpo["iss"] != teamIDDeTeste || corpo["iat"] != float64(agora.Unix()) {
		t.Fatalf("corpo %v", corpo)
	}
	if len(sig) != 64 {
		t.Fatalf("a assinatura tem %d bytes", len(sig))
	}
	h := sha256.Sum256(assinado)
	r, s := new(big.Int).SetBytes(sig[:32]), new(big.Int).SetBytes(sig[32:])
	if !ecdsa.Verify(&c.privada.PublicKey, h[:], r, s) {
		t.Fatal("a assinatura não confere com a chave pública")
	}
}
