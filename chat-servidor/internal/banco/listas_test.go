package banco

import (
	"context"
	"errors"
	"slices"
	"testing"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco/bancotest"
)

const linkDeTeste = "https://exemplo.com.br/a.csv"

// listaSemLeitura é a lista de uma empresa com link e sem nenhuma leitura boa.
func listaSemLeitura(link string) ListaDeContatos {
	return ListaDeContatos{Link: link, Contatos: "[]"}
}

func TestListas_LinkSemLeitura(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, err := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	if err != nil {
		t.Fatal(err)
	}
	if _, ok, err := b.ListaDaEmpresa(ctx, e.ID); ok || err != nil {
		t.Fatalf("sem link: ok = %v, erro = %v; queria falso e nil", ok, err)
	}
	if err := b.GuardarLinkDaLista(ctx, e.ID, linkDeTeste); err != nil {
		t.Fatal(err)
	}
	l, ok, err := b.ListaDaEmpresa(ctx, e.ID)
	if err != nil || !ok || l != listaSemLeitura(linkDeTeste) {
		t.Fatalf("ListaDaEmpresa = %+v, %v, %v", l, ok, err)
	}
}

func TestListas_LeituraSoComOMesmoLink(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	if err := b.GuardarLinkDaLista(ctx, e.ID, linkDeTeste); err != nil {
		t.Fatal(err)
	}
	json := `[{"nome":"Helena Costa","numero":"11999990001"}]`
	if ok, err := b.GuardarLeituraDaLista(ctx, e.ID, linkDeTeste, json, "v1", 1, 1_700_000_100_000); !ok || err != nil {
		t.Fatalf("leitura com o link guardado = %v, %v; queria true", ok, err)
	}
	quer := ListaDeContatos{Link: linkDeTeste, Contatos: json, Versao: "v1", Quantos: 1, LidaEm: 1_700_000_100_000}
	if l, ok, err := b.ListaDaEmpresa(ctx, e.ID); err != nil || !ok || l != quer {
		t.Fatalf("ListaDaEmpresa = %+v, %v, %v; queria %+v", l, ok, err, quer)
	}
	outro := "https://exemplo.com.br/outra.csv"
	if ok, err := b.GuardarLeituraDaLista(ctx, e.ID, outro, "[]", "v2", 0, 5); ok || err != nil {
		t.Fatalf("leitura com outro link = %v, %v; queria false e nil", ok, err)
	}
	if l, _, _ := b.ListaDaEmpresa(ctx, e.ID); l != quer {
		t.Fatalf("a lista mudou com o link errado: %+v", l)
	}
}

func TestListas_ErroDeixaAUltimaLista(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	if err := b.GuardarLinkDaLista(ctx, e.ID, linkDeTeste); err != nil {
		t.Fatal(err)
	}
	json := `[{"nome":"Igor Mendes","numero":"11999990002"}]`
	if _, err := b.GuardarLeituraDaLista(ctx, e.ID, linkDeTeste, json, "v1", 1, 1_700_000_100_000); err != nil {
		t.Fatal(err)
	}
	if ok, err := b.GuardarErroDaLista(ctx, e.ID, linkDeTeste, "conexao"); !ok || err != nil {
		t.Fatalf("GuardarErroDaLista = %v, %v; queria true", ok, err)
	}
	quer := ListaDeContatos{Link: linkDeTeste, Contatos: json, Versao: "v1", Quantos: 1, LidaEm: 1_700_000_100_000,
		Erro: "conexao"}
	if l, _, err := b.ListaDaEmpresa(ctx, e.ID); err != nil || l != quer {
		t.Fatalf("ListaDaEmpresa = %+v, %v; queria %+v", l, err, quer)
	}
	if ok, err := b.GuardarErroDaLista(ctx, e.ID, "https://exemplo.com.br/outra.csv", "link"); ok || err != nil {
		t.Fatalf("erro com outro link = %v, %v; queria false e nil", ok, err)
	}
	if l, _, _ := b.ListaDaEmpresa(ctx, e.ID); l != quer {
		t.Fatalf("a lista mudou com o link errado: %+v", l)
	}
	// Uma leitura boa limpa o erro.
	if _, err := b.GuardarLeituraDaLista(ctx, e.ID, linkDeTeste, json, "v1", 1, 1_700_000_200_000); err != nil {
		t.Fatal(err)
	}
	if l, _, _ := b.ListaDaEmpresa(ctx, e.ID); l.Erro != "" || l.LidaEm != 1_700_000_200_000 {
		t.Fatalf("depois da leitura boa: %+v; queria sem erro", l)
	}
}

func TestListas_LinkNovoDeixaALista(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	if err := b.GuardarLinkDaLista(ctx, e.ID, linkDeTeste); err != nil {
		t.Fatal(err)
	}
	json := `[{"nome":"Carla Dias","numero":"11999990003"}]`
	if _, err := b.GuardarLeituraDaLista(ctx, e.ID, linkDeTeste, json, "v1", 1, 1_700_000_100_000); err != nil {
		t.Fatal(err)
	}
	if _, err := b.GuardarErroDaLista(ctx, e.ID, linkDeTeste, "fechado"); err != nil {
		t.Fatal(err)
	}
	novo := "https://exemplo.com.br/b.csv"
	if err := b.GuardarLinkDaLista(ctx, e.ID, novo); err != nil {
		t.Fatal(err)
	}
	quer := ListaDeContatos{Link: novo, Contatos: json, Versao: "v1", Quantos: 1, LidaEm: 1_700_000_100_000}
	if l, ok, err := b.ListaDaEmpresa(ctx, e.ID); err != nil || !ok || l != quer {
		t.Fatalf("ListaDaEmpresa = %+v, %v, %v; queria %+v", l, ok, err, quer)
	}
}

func TestListas_TirarEApagarAEmpresa(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	if err := b.GuardarLinkDaLista(ctx, e.ID, linkDeTeste); err != nil {
		t.Fatal(err)
	}
	if err := b.TirarListaDaEmpresa(ctx, e.ID); err != nil {
		t.Fatal(err)
	}
	if _, ok, err := b.ListaDaEmpresa(ctx, e.ID); ok || err != nil {
		t.Fatalf("depois de tirar: ok = %v, erro = %v; queria falso e nil", ok, err)
	}
	if err := b.TirarListaDaEmpresa(ctx, e.ID); err != nil {
		t.Fatalf("tirar de novo: %v; queria nil", err)
	}

	if err := b.GuardarLinkDaLista(ctx, e.ID, linkDeTeste); err != nil {
		t.Fatal(err)
	}
	if n := bancotest.DaEmpresa(t, b.db, e.ID)["listas_de_contatos"]; n != 1 {
		t.Fatalf("antes de apagar: %d listas; queria 1", n)
	}
	if _, _, err := b.ApagarEmpresa(ctx, e.ID); err != nil {
		t.Fatal(err)
	}
	if n := bancotest.Total(t, b.db)["listas_de_contatos"]; n != 0 {
		t.Fatalf("depois de apagar a empresa: %d listas; queria 0", n)
	}
}

func TestListas_EmpresaQueNaoExiste(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	if err := b.GuardarLinkDaLista(ctx, 999, linkDeTeste); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("GuardarLinkDaLista = %v; queria ErrNaoEncontrado", err)
	}
	if err := b.TirarListaDaEmpresa(ctx, 999); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("TirarListaDaEmpresa = %v; queria ErrNaoEncontrado", err)
	}
}

func TestListas_EmpresasComLista(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	if ids, err := b.EmpresasComLista(ctx); err != nil || len(ids) != 0 {
		t.Fatalf("sem nenhuma: %v, %v; queria vazia", ids, err)
	}
	a, _ := b.CriarEmpresa(ctx, "Alfa Ltda")
	b.CriarEmpresa(ctx, "Beta Ltda")
	c, _ := b.CriarEmpresa(ctx, "Gama Ltda")
	for _, id := range []int64{c.ID, a.ID} { // fora de ordem, para provar a ordenação
		if err := b.GuardarLinkDaLista(ctx, id, linkDeTeste); err != nil {
			t.Fatal(err)
		}
	}
	ids, err := b.EmpresasComLista(ctx)
	if err != nil || !slices.Equal(ids, []int64{a.ID, c.ID}) {
		t.Fatalf("EmpresasComLista = %v, %v; queria %v", ids, err, []int64{a.ID, c.ID})
	}
}
