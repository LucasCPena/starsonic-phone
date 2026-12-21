package servidor

import (
	"context"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/rsa"
	"crypto/x509"
	"encoding/pem"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

func bancoDeTesteDoAviso(t *testing.T) *banco.Banco {
	t.Helper()
	b, err := banco.Abrir(filepath.Join(t.TempDir(), banco.NomeArquivo), tempo.NovoTeste(time.UnixMilli(1_700_000_000_000)))
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { b.Fechar() })
	return b
}

// p8 escreve a chave como o .p8 da Apple (PEM "PRIVATE KEY", PKCS#8) e devolve o PEM.
func p8(t *testing.T, chave any) []byte {
	t.Helper()
	der, err := x509.MarshalPKCS8PrivateKey(chave)
	if err != nil {
		t.Fatal(err)
	}
	return pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: der})
}

func p8EC(t *testing.T) []byte {
	t.Helper()
	k, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	return p8(t, k)
}

// pastaDoAviso escreve o apple.json e, se pem não é nil, o AuthKey_ABC123DEFG.p8 numa pasta nova.
func pastaDoAviso(t *testing.T, appleJSON string, pemBytes []byte) string {
	t.Helper()
	pasta := t.TempDir()
	if pemBytes != nil {
		if err := os.WriteFile(filepath.Join(pasta, "AuthKey_ABC123DEFG.p8"), pemBytes, 0o600); err != nil {
			t.Fatal(err)
		}
	}
	if appleJSON != "" {
		if err := os.WriteFile(filepath.Join(pasta, "apple.json"), []byte(appleJSON), 0o600); err != nil {
			t.Fatal(err)
		}
	}
	return pasta
}

const appleJSONBom = `{"keyId":"ABC123DEFG","teamId":"DEF456GHIJ","chave":"AuthKey_ABC123DEFG.p8"}`

func TestMontarAviso_SemArquivo(t *testing.T) {
	apple, linha := MontarAviso(t.TempDir(), bancoDeTesteDoAviso(t), tempo.Real())
	if apple != nil || linha != "aviso do iPhone: desligado (sem o apple.json)" {
		t.Fatalf("%v, %q", apple, linha)
	}
}

func TestMontarAviso_Ligado(t *testing.T) {
	pasta := pastaDoAviso(t, appleJSONBom, p8EC(t))
	apple, linha := MontarAviso(pasta, bancoDeTesteDoAviso(t), tempo.Real())
	if apple == nil || linha != "aviso do iPhone: ligado" {
		t.Fatalf("%v, %q", apple, linha)
	}
}

func TestMontarAviso_CaminhoInteiro(t *testing.T) {
	outra := t.TempDir()
	caminho := filepath.Join(outra, "chave.p8")
	if err := os.WriteFile(caminho, p8EC(t), 0o600); err != nil {
		t.Fatal(err)
	}
	pasta := pastaDoAviso(t, `{"keyId":"ABC123DEFG","teamId":"DEF456GHIJ","chave":`+quote(caminho)+`}`, nil)
	if apple, linha := MontarAviso(pasta, bancoDeTesteDoAviso(t), tempo.Real()); apple == nil || linha != "aviso do iPhone: ligado" {
		t.Fatalf("%v, %q", apple, linha)
	}
}

func TestMontarAviso_Erros(t *testing.T) {
	rsaK, err := rsa.GenerateKey(rand.Reader, 2048)
	if err != nil {
		t.Fatal(err)
	}
	bom := p8EC(t)
	casos := []struct {
		nome   string
		json   string
		pem    []byte
		motivo string
	}{
		{"JSON quebrado", `{"keyId":`, bom, "o apple.json não se lê"},
		{"chave a mais", `{"keyId":"ABC123DEFG","teamId":"DEF456GHIJ","chave":"AuthKey_ABC123DEFG.p8","x":1}`, bom, "o apple.json não se lê"},
		{"keyId de 9", `{"keyId":"ABC123DEF","teamId":"DEF456GHIJ","chave":"AuthKey_ABC123DEFG.p8"}`, bom, "o keyId tem de ter 10 letras maiúsculas ou números"},
		{"teamId minúsculo", `{"keyId":"ABC123DEFG","teamId":"def456ghij","chave":"AuthKey_ABC123DEFG.p8"}`, bom, "o teamId tem de ter 10 letras maiúsculas ou números"},
		{"sem o .p8", appleJSONBom, nil, "a chave da Apple não se lê"},
		{"chave RSA", appleJSONBom, p8(t, rsaK), "a chave da Apple não se lê"},
	}
	for _, c := range casos {
		pasta := pastaDoAviso(t, c.json, c.pem)
		apple, linha := MontarAviso(pasta, bancoDeTesteDoAviso(t), tempo.Real())
		if apple != nil || linha != "aviso do iPhone: desligado ("+c.motivo+")" {
			t.Errorf("%s: %v, %q", c.nome, apple, linha)
		}
		if strings.Contains(linha, "PRIVATE KEY") || (c.pem != nil && strings.Contains(linha, string(c.pem[30:60]))) {
			t.Errorf("%s: a linha mostra a chave: %q", c.nome, linha)
		}
	}
}

// O token que a Apple recusa sai do banco, mas só se o aparelho ainda tem esse token.
func TestApagarTokenRecusado(t *testing.T) {
	b := bancoDeTesteDoAviso(t)
	ctx := context.Background()
	e, err := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	if err != nil {
		t.Fatal(err)
	}
	cel, err := b.LigarComputador(ctx, e.ID, "CEL", []byte{1, 2, 3}, banco.TipoCelular)
	if err != nil {
		t.Fatal(err)
	}
	ana, _, err := b.EntrarComoPessoa(ctx, cel.ID, e.ID, "2001", "Ana")
	if err != nil {
		t.Fatal(err)
	}
	temAviso := func() bool {
		t.Helper()
		regs, err := b.AvisosDasPessoas(ctx, []int64{ana.ID})
		if err != nil {
			t.Fatal(err)
		}
		return len(regs) > 0
	}
	tokenA, tokenB := strings.Repeat("a", 64), strings.Repeat("b", 64)
	if err := b.GuardarAviso(ctx, cel.ID, tokenB, "producao", make([]byte, 32), false); err != nil {
		t.Fatal(err)
	}
	apagar := apagarTokenRecusado(b)
	apagar(cel.ID, tokenA) // o token velho: o registro novo fica
	if !temAviso() {
		t.Fatal("o token velho apagou o registro novo")
	}
	apagar(cel.ID, tokenB)
	if temAviso() {
		t.Fatal("o token recusado ficou")
	}
}

func TestLerConfig_PastaDoConfig(t *testing.T) {
	dados := filepath.Join(t.TempDir(), "dados")
	caminho := escreverConfig(t, `{"endereco":"chat.example.com","dados":`+quote(dados)+`}`)
	c, err := LerConfig(caminho)
	if err != nil {
		t.Fatal(err)
	}
	if c.PastaDoConfig != filepath.Dir(caminho) {
		t.Fatalf("PastaDoConfig = %q; queria %q", c.PastaDoConfig, filepath.Dir(caminho))
	}
}
