package admin_test

import (
	"fmt"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/localizacao"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/mapa"
)

type eventoMapa struct {
	Tipo      string `json:"tipo"`
	Pessoa    int64  `json:"pessoa"`
	Motorista struct {
		Pessoa struct {
			ID int64 `json:"id"`
		} `json:"pessoa"`
		Posicao        *struct{} `json:"posicao"`
		SemLocalizacao bool      `json:"semLocalizacao"`
	} `json:"motorista"`
}

// motoristaNoCelular liga um celular, entra como a pessoa do ramal, marca que ela manda e manda uma posição.
func motoristaNoCelular(t *testing.T, p *painel, e banco.Empresa, aparelho, ramal, nome string) (string, int64) {
	t.Helper()
	resp := p.a.Pedir("", "POST", "/api/v1/computadores",
		map[string]string{"codigo": e.Codigo, "computador": aparelho, "tipo": "celular"})
	if resp.StatusCode != http.StatusCreated {
		t.Fatalf("ligar o celular: %d", resp.StatusCode)
	}
	chave := apitest.LerJSON[struct {
		Chave string `json:"chave"`
	}](t, resp).Chave
	pessoa := p.a.Entrar(chave, ramal, nome).ID
	if err := p.a.Banco.MarcarManda(t.Context(), e.ID, pessoa, true); err != nil {
		t.Fatal(err)
	}
	corpo := map[string]any{"lat": -23.5, "lon": -46.6, "precisao": 12.5, "idadeMs": 2000}
	if st := p.a.Pedir(chave, "PUT", "/api/v1/localizacao/posicao", corpo).StatusCode; st != http.StatusNoContent {
		t.Fatalf("posição de %s: %d", nome, st)
	}
	return chave, pessoa
}

func TestSaidas_TirarPessoaEComputador(t *testing.T) {
	p := novoPainel(t)
	n := p.logado(t)
	ctx := t.Context()
	e := p.a.Empresa("ACME Comércio Ltda")
	outra := p.a.Empresa("Outra Ltda")
	if err := p.a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	_, ana := motoristaNoCelular(t, p, e, "CELULAR-ANA", "2001", "Ana Souza")
	_, bia := motoristaNoCelular(t, p, e, "CELULAR-BIA", "2002", "Beatriz Ramos")
	_, carlos := motoristaNoCelular(t, p, e, "CELULAR-CARLOS", "2003", "Carlos Lima")
	// A memória de outra empresa não mexe com nada disto.
	p.a.Localizacao.Memoria().Guardar(outra.ID, 777, localizacao.Dado{SemLocalizacao: true})

	pcMapa := p.a.Ligar(e.Codigo, "PC-MAPA")
	if err := p.a.Banco.MarcarMapa(ctx, e.ID, idDoComputador(p, "PC-MAPA"), true); err != nil {
		t.Fatal(err)
	}
	mapa := p.a.Conectar(pcMapa)
	mem := p.a.Localizacao.Memoria()
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)

	// Tirar o celular da Ana: a posição some e o mapa recebe a Ana com posicao null (ela ainda é motorista).
	resp, _ := n.acao(fmt.Sprintf("%s/computadores/%d/tirar", pagina, idDoComputador(p, "CELULAR-ANA")), nil)
	esperarIr(t, resp, pagina)
	if _, ok := mem.Dado(e.ID, ana); ok {
		t.Fatal("a posição da Ana ficou depois de tirar o celular")
	}
	ev := apitest.LerEvento[eventoMapa](t, mapa)
	if ev.Tipo != "motorista" || ev.Motorista.Pessoa.ID != ana || ev.Motorista.Posicao != nil ||
		ev.Motorista.SemLocalizacao {
		t.Fatalf("evento %+v; queria o motorista da Ana com posicao null", ev)
	}
	if _, ok := mem.Dado(e.ID, bia); !ok {
		t.Fatal("tirar o celular da Ana apagou a Beatriz")
	}

	// Tirar a pessoa: a posição some e o mapa recebe motoristaSaiu.
	resp, _ = n.acao(fmt.Sprintf("%s/pessoas/%d/tirar", pagina, bia), nil)
	esperarIr(t, resp, pagina)
	if _, ok := mem.Dado(e.ID, bia); ok {
		t.Fatal("a posição da Beatriz ficou depois de tirar a pessoa")
	}
	ev = apitest.LerEvento[eventoMapa](t, mapa)
	if ev.Tipo != "motoristaSaiu" || ev.Pessoa != bia {
		t.Fatalf("evento %+v; queria motoristaSaiu da Beatriz", ev)
	}
	apitest.SemEvento(t, mapa, 150*time.Millisecond)

	// Apagar a empresa: a memória dela esvazia (o Carlos ainda estava lá), e a da outra fica.
	if _, ok := mem.Dado(e.ID, carlos); !ok {
		t.Fatal("o Carlos perdeu a posição antes da hora")
	}
	resp, _ = n.acao(pagina+"/apagar", url.Values{"nome": {"ACME Comércio Ltda"}})
	esperarIr(t, resp, "/admin/")
	if got := mem.DaEmpresa(e.ID); len(got) != 0 {
		t.Fatalf("a memória da empresa apagada: %v", got)
	}
	if _, ok := mem.Dado(outra.ID, 777); !ok {
		t.Fatal("apagar a empresa apagou a memória de outra")
	}
}

// Apagar a empresa apaga as cópias das imagens do mapa dela, e só as dela.
func TestSaidas_ApagarEmpresaApagaAsCopiasDoMapa(t *testing.T) {
	pasta := filepath.Join(t.TempDir(), "mapa")
	m, err := mapa.Novo(mapa.Config{Pasta: pasta, Versao: "9.9.9"})
	if err != nil {
		t.Fatal(err)
	}
	p := novoPainelCom(t, apitest.ComMapa(m))
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	outra := p.a.Empresa("Outra Ltda")
	copia := func(emp int64) string { return filepath.Join(pasta, fmt.Sprint(emp), "4", "1") }
	for _, emp := range []int64{e.ID, outra.ID} {
		if err := os.MkdirAll(copia(emp), 0o700); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(filepath.Join(copia(emp), "2.png"), []byte("\x89PNG\r\n\x1a\nx"), 0o600); err != nil {
			t.Fatal(err)
		}
	}
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	resp, _ := n.acao(pagina+"/apagar", url.Values{"nome": {"ACME Comércio Ltda"}})
	esperarIr(t, resp, "/admin/")
	if _, err := os.Stat(filepath.Join(pasta, fmt.Sprint(e.ID))); err == nil {
		t.Fatal("a pasta das imagens da empresa apagada ficou")
	}
	if _, err := os.Stat(copia(outra.ID)); err != nil {
		t.Fatalf("apagar a empresa mexeu nas imagens de outra: %v", err)
	}
}
