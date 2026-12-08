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
	ok, _, err := b.GuardarLeituraDaLista(ctx, e.ID, linkDeTeste, json, "v1", 1, 1_700_000_100_000)
	if !ok || err != nil {
		t.Fatalf("leitura com o link guardado = %v, %v; queria true", ok, err)
	}
	quer := ListaDeContatos{Link: linkDeTeste, Contatos: json, Versao: "v1", Quantos: 1, LidaEm: 1_700_000_100_000}
	if l, ok, err := b.ListaDaEmpresa(ctx, e.ID); err != nil || !ok || l != quer {
		t.Fatalf("ListaDaEmpresa = %+v, %v, %v; queria %+v", l, ok, err, quer)
	}
	outro := "https://exemplo.com.br/outra.csv"
	if ok, _, err := b.GuardarLeituraDaLista(ctx, e.ID, outro, "[]", "v2", 0, 5); ok || err != nil {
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
	if _, _, err := b.GuardarLeituraDaLista(ctx, e.ID, linkDeTeste, json, "v1", 1, 1_700_000_100_000); err != nil {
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
	if _, _, err := b.GuardarLeituraDaLista(ctx, e.ID, linkDeTeste, json, "v1", 1, 1_700_000_200_000); err != nil {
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
	if _, _, err := b.GuardarLeituraDaLista(ctx, e.ID, linkDeTeste, json, "v1", 1, 1_700_000_100_000); err != nil {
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
	if _, err := b.TirarListaDaEmpresa(ctx, e.ID); err != nil {
		t.Fatal(err)
	}
	if _, ok, err := b.ListaDaEmpresa(ctx, e.ID); ok || err != nil {
		t.Fatalf("depois de tirar: ok = %v, erro = %v; queria falso e nil", ok, err)
	}
	if _, err := b.TirarListaDaEmpresa(ctx, e.ID); err != nil {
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
	if _, err := b.TirarListaDaEmpresa(ctx, 999); !errors.Is(err, ErrNaoEncontrado) {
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

func TestGuardarLeituraDaLista_DizSeAVersaoMudou(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	if err := b.GuardarLinkDaLista(ctx, e.ID, linkDeTeste); err != nil {
		t.Fatal(err)
	}
	ler := func(link, versao string, quer ...bool) {
		t.Helper()
		gravou, mudou, err := b.GuardarLeituraDaLista(ctx, e.ID, link, "[]", versao, 0, 1)
		if err != nil || gravou != quer[0] || mudou != quer[1] {
			t.Fatalf("leitura %q: (%v, %v, %v); queria (%v, %v, nil)", versao, gravou, mudou, err, quer[0], quer[1])
		}
	}
	ler(linkDeTeste, "v1", true, true)                          // a primeira leitura boa
	ler(linkDeTeste, "v1", true, false)                         // a mesma versão
	ler(linkDeTeste, "v2", true, true)                          // outra versão
	ler("https://exemplo.com.br/outra.csv", "v3", false, false) // o link trocou no meio
	if l, _, _ := b.ListaDaEmpresa(ctx, e.ID); l.Versao != "v2" {
		t.Fatalf("versão guardada = %q; queria v2", l.Versao)
	}
}

func TestTirarListaDaEmpresa_DizSeTinhaLista(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	tirar := func(quer bool) {
		t.Helper()
		if tinha, err := b.TirarListaDaEmpresa(ctx, e.ID); err != nil || tinha != quer {
			t.Fatalf("TirarListaDaEmpresa = %v, %v; queria %v, nil", tinha, err, quer)
		}
	}
	tirar(false) // sem nada
	if err := b.GuardarLinkDaLista(ctx, e.ID, linkDeTeste); err != nil {
		t.Fatal(err)
	}
	tirar(false) // só o link, versão ""
	b.GuardarLinkDaLista(ctx, e.ID, linkDeTeste)
	if _, _, err := b.GuardarLeituraDaLista(ctx, e.ID, linkDeTeste, "[]", "v1", 0, 1); err != nil {
		t.Fatal(err)
	}
	tirar(true) // com lista lida
	if _, err := b.TirarListaDaEmpresa(ctx, 999); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("empresa inexistente: %v; queria ErrNaoEncontrado", err)
	}
}

func TestCelularesDaEmpresa(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	a, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	outra, _ := b.CriarEmpresa(ctx, "Outra Ltda")
	ligar := func(empresa int64, nome, tipo string, chave byte) Computador {
		t.Helper()
		c, err := b.LigarComputador(ctx, empresa, nome, []byte{chave}, tipo)
		if err != nil {
			t.Fatal(err)
		}
		return c
	}
	cel1 := ligar(a.ID, "CEL-1", TipoCelular, 1)
	ligar(a.ID, "PC-1", TipoComputador, 2)
	cel2 := ligar(a.ID, "CEL-2", TipoCelular, 3)
	saiu := ligar(a.ID, "CEL-3", TipoCelular, 4)
	ligar(outra.ID, "CEL-B", TipoCelular, 5)
	if err := b.DesligarComputador(ctx, saiu.ID); err != nil {
		t.Fatal(err)
	}
	ids, err := b.CelularesDaEmpresa(ctx, a.ID)
	if err != nil || !slices.Equal(ids, []int64{cel1.ID, cel2.ID}) {
		t.Fatalf("CelularesDaEmpresa(A) = %v, %v; queria [%d %d]", ids, err, cel1.ID, cel2.ID)
	}
	sem, _ := b.CriarEmpresa(ctx, "Sem Celular Ltda")
	if ids, err := b.CelularesDaEmpresa(ctx, sem.ID); err != nil || ids == nil || len(ids) != 0 {
		t.Fatalf("empresa sem celular = %#v, %v; queria []int64{}", ids, err)
	}
}
