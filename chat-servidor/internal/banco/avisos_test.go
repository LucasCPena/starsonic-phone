package banco

import (
	"bytes"
	"context"
	"strings"
	"testing"
	"time"
)

func chaveDoAvisoDeTeste(n byte) []byte { return bytes.Repeat([]byte{n}, 32) }

func tokenDeTeste(c string) string { return strings.Repeat(c, 64) }

func guardarAvisoDeTeste(t *testing.T, b *Banco, computadorID int64, token string, naoPerturbe bool) {
	t.Helper()
	if err := b.GuardarAviso(context.Background(), computadorID, token, "producao", chaveDoAvisoDeTeste(1),
		naoPerturbe); err != nil {
		t.Fatalf("GuardarAviso: %v", err)
	}
}

func linhasDoAviso(t *testing.T, b *Banco, computadorID int64) int {
	t.Helper()
	return contar(t, b, `SELECT COUNT(*) FROM avisos_do_iphone WHERE computador_id = ?`, computadorID)
}

// celularComPessoa liga um celular na empresa e faz ele agir como a pessoa do ramal.
func celularComPessoa(t *testing.T, b *Banco, empresaID int64, nome, ramal, pessoa string) (Computador, Pessoa) {
	t.Helper()
	c := celularTeste(t, b, empresaID, nome)
	p, _ := entrar(t, b, c, ramal, pessoa)
	return c, p
}

func TestAvisos_GuardarTroca(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	cel, ana := celularComPessoa(t, b, e.ID, "CEL", "2001", "Ana")
	if err := b.GuardarAviso(ctx, cel.ID, tokenDeTeste("a"), "teste", chaveDoAvisoDeTeste(1), false); err != nil {
		t.Fatal(err)
	}
	if err := b.GuardarAviso(ctx, cel.ID, tokenDeTeste("b"), "producao", chaveDoAvisoDeTeste(2), true); err != nil {
		t.Fatal(err)
	}
	regs, err := b.AvisosDasPessoas(ctx, []int64{ana.ID})
	if err != nil {
		t.Fatal(err)
	}
	if len(regs) != 1 {
		t.Fatalf("registros %+v", regs)
	}
	r := regs[0]
	if r.ComputadorID != cel.ID || r.PessoaID != ana.ID || r.Token != tokenDeTeste("b") || r.Ambiente != "producao" ||
		!bytes.Equal(r.Chave, chaveDoAvisoDeTeste(2)) || !r.NaoPerturbe {
		t.Fatalf("registro %+v", r)
	}
	if n := linhasDoAviso(t, b, cel.ID); n != 1 {
		t.Fatalf("%d linhas", n)
	}
}

func TestAvisos_AmbienteInvalidoNaoEntra(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	cel, _ := celularComPessoa(t, b, e.ID, "CEL", "2001", "Ana")
	if err := b.GuardarAviso(ctx, cel.ID, tokenDeTeste("a"), "prod", chaveDoAvisoDeTeste(1), false); err == nil {
		t.Fatal("o ambiente prod entrou")
	}
}

func TestAvisos_MesmoTokenSaiDoOutroAparelho(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	celA, _ := celularComPessoa(t, b, e.ID, "CEL-A", "2001", "Ana")
	celB, _ := celularComPessoa(t, b, e.ID, "CEL-B", "2002", "Bia")
	guardarAvisoDeTeste(t, b, celA.ID, tokenDeTeste("a"), false)
	guardarAvisoDeTeste(t, b, celB.ID, tokenDeTeste("a"), false)
	if linhasDoAviso(t, b, celA.ID) != 0 || linhasDoAviso(t, b, celB.ID) != 1 {
		t.Fatalf("A: %d, B: %d", linhasDoAviso(t, b, celA.ID), linhasDoAviso(t, b, celB.ID))
	}
}

func TestAvisos_DasPessoas(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	cel1, ana := celularComPessoa(t, b, e.ID, "CEL-1", "2001", "Ana")
	cel2, bia := celularComPessoa(t, b, e.ID, "CEL-2", "2002", "Bia")
	cel3, _ := celularComPessoa(t, b, e.ID, "CEL-3", "2001", "Ana")
	pc := computadorTeste(t, b, e.ID, "PC")
	entrar(t, b, pc, "2001", "Ana")
	guardarAvisoDeTeste(t, b, cel1.ID, tokenDeTeste("1"), false)
	guardarAvisoDeTeste(t, b, cel2.ID, tokenDeTeste("2"), false)
	guardarAvisoDeTeste(t, b, cel3.ID, tokenDeTeste("3"), false)
	// O celular que saiu sem passar pelo banco (o registro fica) e o computador comum com registro posto à mão.
	exec(t, b, `UPDATE computadores SET saiu_em = 1 WHERE id = ?`, cel3.ID)
	exec(t, b, `INSERT INTO avisos_do_iphone (computador_id, token, ambiente, chave, nao_perturbe, atualizado_em)
	             VALUES (?, ?, 'producao', ?, 0, 1)`, pc.ID, tokenDeTeste("4"), chaveDoAvisoDeTeste(1))

	ids := func(pessoas ...int64) []int64 {
		t.Helper()
		regs, err := b.AvisosDasPessoas(ctx, pessoas)
		if err != nil {
			t.Fatal(err)
		}
		var l []int64
		for _, r := range regs {
			l = append(l, r.ComputadorID)
		}
		return l
	}
	if got := ids(ana.ID); len(got) != 1 || got[0] != cel1.ID {
		t.Fatalf("da Ana: %v", got)
	}
	if got := ids(ana.ID, bia.ID); len(got) != 2 || got[0] != cel1.ID || got[1] != cel2.ID {
		t.Fatalf("da Ana e da Bia: %v", got)
	}
	if got := ids(); len(got) != 0 {
		t.Fatalf("de ninguém: %v", got)
	}
}

func TestAvisos_SaemComODesligar(t *testing.T) {
	b := abrirTeste(t)
	e, _ := b.CriarEmpresa(context.Background(), "ACME Comércio Ltda")
	cel, _ := celularComPessoa(t, b, e.ID, "CEL", "2001", "Ana")
	guardarAvisoDeTeste(t, b, cel.ID, tokenDeTeste("a"), false)
	if err := b.DesligarComputador(context.Background(), cel.ID); err != nil {
		t.Fatal(err)
	}
	if n := linhasDoAviso(t, b, cel.ID); n != 0 {
		t.Fatalf("%d linhas", n)
	}
}

func TestAvisos_SaemComOTirar(t *testing.T) {
	b := abrirTeste(t)
	e, _ := b.CriarEmpresa(context.Background(), "ACME Comércio Ltda")
	cel, _ := celularComPessoa(t, b, e.ID, "CEL", "2001", "Ana")
	guardarAvisoDeTeste(t, b, cel.ID, tokenDeTeste("a"), false)
	if err := b.TirarComputador(context.Background(), e.ID, cel.ID); err != nil {
		t.Fatal(err)
	}
	if n := linhasDoAviso(t, b, cel.ID); n != 0 {
		t.Fatalf("%d linhas", n)
	}
}

func TestAvisos_SaemComATiradaDaPessoa(t *testing.T) {
	b := abrirTeste(t)
	e, _ := b.CriarEmpresa(context.Background(), "ACME Comércio Ltda")
	cel, ana := celularComPessoa(t, b, e.ID, "CEL", "2001", "Ana")
	outro, _ := celularComPessoa(t, b, e.ID, "CEL-B", "2002", "Bia")
	guardarAvisoDeTeste(t, b, cel.ID, tokenDeTeste("a"), false)
	guardarAvisoDeTeste(t, b, outro.ID, tokenDeTeste("b"), false)
	if _, _, err := b.TirarPessoa(context.Background(), e.ID, ana.ID); err != nil {
		t.Fatal(err)
	}
	if n := linhasDoAviso(t, b, cel.ID); n != 0 {
		t.Fatalf("o da Ana: %d linhas", n)
	}
	if n := linhasDoAviso(t, b, outro.ID); n != 1 {
		t.Fatalf("o da Bia: %d linhas", n)
	}
}

func TestAvisos_Apagar(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	cel, _ := celularComPessoa(t, b, e.ID, "CEL", "2001", "Ana")
	guardarAvisoDeTeste(t, b, cel.ID, tokenDeTeste("a"), false)
	for range 2 {
		if err := b.ApagarAviso(ctx, cel.ID); err != nil {
			t.Fatal(err)
		}
	}
	if n := linhasDoAviso(t, b, cel.ID); n != 0 {
		t.Fatalf("%d linhas", n)
	}
}

func TestAvisos_ApagarDoTokenSoComOMesmoToken(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	cel, _ := celularComPessoa(t, b, e.ID, "CEL", "2001", "Ana")
	guardarAvisoDeTeste(t, b, cel.ID, tokenDeTeste("a"), false)
	guardarAvisoDeTeste(t, b, cel.ID, tokenDeTeste("b"), false)
	if err := b.ApagarAvisoDoToken(ctx, cel.ID, tokenDeTeste("a")); err != nil {
		t.Fatal(err)
	}
	if n := linhasDoAviso(t, b, cel.ID); n != 1 {
		t.Fatalf("o token velho apagou o novo: %d linhas", n)
	}
	if err := b.ApagarAvisoDoToken(ctx, cel.ID, tokenDeTeste("b")); err != nil {
		t.Fatal(err)
	}
	if n := linhasDoAviso(t, b, cel.ID); n != 0 {
		t.Fatalf("%d linhas", n)
	}
}

func TestNaoLidasDaPessoa_SomaAsConversas(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	ana := pessoaDe(t, b, e.ID, "2001", "Ana")
	bia := pessoaDe(t, b, e.ID, "2002", "Bia")
	caio := pessoaDe(t, b, e.ID, "2003", "Caio")

	dupla, _, err := b.CriarDupla(ctx, e.ID, ana.ID, bia.ID)
	if err != nil {
		t.Fatal(err)
	}
	texto(t, b, dupla, bia.ID, "um")
	texto(t, b, dupla, ana.ID, "da Ana")
	texto(t, b, dupla, bia.ID, "dois")

	grupo, _, err := b.CriarGrupo(ctx, e.ID, bia.ID, "Vendas", []int64{caio.ID})
	if err != nil {
		t.Fatal(err)
	}
	texto(t, b, grupo, caio.ID, "antes de a Ana entrar")
	avancar(b, time.Second)
	if _, err := b.PorNoGrupo(ctx, bia.ID, grupo, []int64{ana.ID}); err != nil {
		t.Fatal(err)
	}
	avancar(b, time.Second)
	primeira := texto(t, b, grupo, caio.ID, "três")
	texto(t, b, grupo, caio.ID, "quatro")
	texto(t, b, grupo, caio.ID, "cinco")
	if _, err := b.MarcarLida(ctx, ana.ID, grupo, primeira); err != nil {
		t.Fatal(err)
	}

	n, err := b.NaoLidasDaPessoa(ctx, ana.ID)
	if err != nil {
		t.Fatal(err)
	}
	lista, err := b.Conversas(ctx, ana.ID)
	if err != nil {
		t.Fatal(err)
	}
	soma := 0
	for _, c := range lista {
		soma += c.NaoLidas
	}
	if n != 4 || soma != 4 {
		t.Fatalf("NaoLidasDaPessoa = %d, a soma do Conversas = %d; queria 4", n, soma)
	}
	if n, err := b.NaoLidasDaPessoa(ctx, caio.ID); err != nil || n != 0 {
		t.Fatalf("do Caio: %d, %v", n, err)
	}
}

// A contagem vai pelo índice das mensagens de cada conversa, e não pela tabela inteira (a revisão final, C1).
func TestNaoLidasDaPessoa_UsaOIndice(t *testing.T) {
	b := abrirTeste(t)
	linhas, err := b.db.Query("EXPLAIN QUERY PLAN "+sqlNaoLidasDaPessoa, 1)
	if err != nil {
		t.Fatal(err)
	}
	defer linhas.Close()
	var plano []string
	for linhas.Next() {
		var id, pai, nada int
		var detalhe string
		if err := linhas.Scan(&id, &pai, &nada, &detalhe); err != nil {
			t.Fatal(err)
		}
		plano = append(plano, detalhe)
	}
	texto := strings.Join(plano, "\n")
	if !strings.Contains(texto, "USING INDEX mensagens_conversa") || strings.Contains(texto, "SCAN x") {
		t.Fatalf("o plano não usa o índice das mensagens:\n%s", texto)
	}
}

// Quem é avisado de uma mensagem: na dupla, as duas pessoas; no grupo, só quem já estava nele quando ela foi escrita
// e não saiu (a revisão final, I1).
func TestPessoasParaAvisar(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	ana := pessoaDe(t, b, e.ID, "2001", "Ana")
	bia := pessoaDe(t, b, e.ID, "2002", "Bia")
	caio := pessoaDe(t, b, e.ID, "2003", "Caio")
	dani := pessoaDe(t, b, e.ID, "2004", "Dani")

	dupla, _, err := b.CriarDupla(ctx, e.ID, ana.ID, bia.ID)
	if err != nil {
		t.Fatal(err)
	}
	if got, err := b.PessoasParaAvisar(ctx, dupla, b.agoraMs()); err != nil || len(got) != 2 {
		t.Fatalf("na dupla: %v, %v", got, err)
	}

	grupo, _, err := b.CriarGrupo(ctx, e.ID, ana.ID, "Vendas", []int64{bia.ID, dani.ID})
	if err != nil {
		t.Fatal(err)
	}
	avancar(b, time.Second)
	escrita := b.agoraMs()
	avancar(b, time.Second)
	if _, err := b.PorNoGrupo(ctx, ana.ID, grupo, []int64{caio.ID}); err != nil {
		t.Fatal(err)
	}
	if _, err := b.TirarMembro(ctx, ana.ID, grupo, dani.ID); err != nil {
		t.Fatal(err)
	}
	got, err := b.PessoasParaAvisar(ctx, grupo, escrita)
	if err != nil {
		t.Fatal(err)
	}
	if len(got) != 2 || got[0] != ana.ID || got[1] != bia.ID {
		t.Fatalf("no grupo: %v; queria a Ana e a Bia (o Caio entrou depois, a Dani saiu)", got)
	}
}
