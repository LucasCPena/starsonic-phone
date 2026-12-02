package admin_test

import (
	"fmt"
	"net/http"
	"net/http/httptest"
	"net/url"
	"reflect"
	"regexp"
	"strings"
	"testing"
	"time"

	"github.com/coder/websocket"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/admin"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/expediente"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/localizacao"
)

// Os textos do quadro "Starsonic — localização" (aprovado em 01/12), letra por letra.
const (
	textoLigada = "No expediente, os celulares das pessoas marcadas mandam a posição a cada minuto ou dois, e os PCs " +
		"marcados mostram o mapa. Fora do expediente, nenhum celular manda nada."
	textoDesligada = "Ligue para os celulares das pessoas marcadas mandarem a posição no expediente, e os PCs marcados " +
		"mostrarem o mapa."
	textoAjudaExpediente = `Um horário que termina antes de começar vai até o dia seguinte, como "22:00 às 06:00", ` +
		`para o turno da noite.`
	textoAjudaTabela = "A página nunca mostra onde uma pessoa está: só há quanto tempo chegou a posição do " +
		"celular dela."
	tituloExpedienteRuim = "expediente inválido"
	textoExpedienteRuim  = "Confira os horários do expediente: use horas e minutos, como 08:00, " +
		"e um início diferente do fim."
)

// ouvirMapa liga um computador da empresa, marca que ele mostra o mapa e abre o canal dos eventos dele.
func ouvirMapa(t *testing.T, p *painel, e banco.Empresa, nome string) (cid int64, canal *websocket.Conn) {
	t.Helper()
	chave := p.a.Ligar(e.Codigo, nome)
	cid = idDoComputador(p, nome)
	if err := p.a.Banco.MarcarMapa(t.Context(), e.ID, cid, true); err != nil {
		t.Fatal(err)
	}
	return cid, p.a.Conectar(chave)
}

func esperarLocalizacao(t *testing.T, c *websocket.Conn) {
	t.Helper()
	if ev := apitest.LerEvento[eventoMapa](t, c); ev.Tipo != "localizacao" {
		t.Fatalf("evento %q; queria localizacao", ev.Tipo)
	}
}

func empresaDoBanco(t *testing.T, p *painel, id int64) banco.Empresa {
	t.Helper()
	e, err := p.a.Banco.ResumoDaEmpresa(t.Context(), id)
	if err != nil {
		t.Fatal(err)
	}
	return e.Empresa
}

func TestLocalizacao_LigarEDesligar(t *testing.T) {
	p := novoPainel(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	outra := p.a.Empresa("Outra Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	_, mapa := ouvirMapa(t, p, e, "PC-MAPA")
	mem := p.a.Localizacao.Memoria()

	// Ligar pela primeira vez grava o expediente padrão e manda os mapas lerem de novo.
	if empresaDoBanco(t, p, e.ID).Expediente != nil {
		t.Fatal("a empresa nova já tem expediente")
	}
	resp, _ := n.acao(pagina+"/localizacao", url.Values{"ligar": {"1"}})
	esperarIr(t, resp, pagina)
	got := empresaDoBanco(t, p, e.ID)
	if !got.Localizacao || got.Expediente == nil || !reflect.DeepEqual(*got.Expediente, expediente.Padrao()) {
		t.Fatalf("depois de ligar: %+v", got)
	}
	esperarLocalizacao(t, mapa)

	// Desligar apaga a memória desta empresa, só dela, e o expediente fica.
	_, ana := motoristaNoCelular(t, p, e, "CELULAR-ANA", "2001", "Ana Souza")
	mem.Guardar(outra.ID, 777, localizacao.Dado{SemLocalizacao: true})
	if _, ok := mem.Dado(e.ID, ana); !ok {
		t.Fatal("a posição da Ana não chegou")
	}
	if ev := apitest.LerEvento[eventoMapa](t, mapa); ev.Tipo != "motorista" { // a posição da Ana, que chegou ao mapa
		t.Fatalf("evento %q; queria motorista", ev.Tipo)
	}
	resp, _ = n.acao(pagina+"/localizacao", url.Values{"ligar": {"0"}})
	esperarIr(t, resp, pagina)
	got = empresaDoBanco(t, p, e.ID)
	if got.Localizacao || got.Expediente == nil {
		t.Fatalf("depois de desligar: %+v", got)
	}
	if len(mem.DaEmpresa(e.ID)) != 0 {
		t.Fatalf("a memória da empresa ficou: %v", mem.DaEmpresa(e.ID))
	}
	if _, ok := mem.Dado(outra.ID, 777); !ok {
		t.Fatal("desligar apagou a memória de outra empresa")
	}
	if empresaDoBanco(t, p, e.ID).Nome == "" {
		t.Fatal("a empresa sumiu")
	}
	esperarLocalizacao(t, mapa)
	apitest.SemEvento(t, mapa, 150*time.Millisecond)

	// Sem o campo, ou com outro valor, é um pedido inválido e nada muda.
	resp, corpo := n.acao(pagina+"/localizacao", url.Values{"ligar": {"talvez"}})
	esperarStatus(t, resp, corpo, http.StatusBadRequest)
	resp, corpo = n.acao(pagina+"/localizacao", nil)
	esperarStatus(t, resp, corpo, http.StatusBadRequest)
	if empresaDoBanco(t, p, e.ID).Localizacao {
		t.Fatal("um pedido inválido ligou a localização")
	}
}

func TestExpediente_Guarda(t *testing.T) {
	p := novoPainel(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	_, mapa := ouvirMapa(t, p, e, "PC-MAPA")

	campos := url.Values{"fuso": {"America/Manaus"}}
	for d := 1; d <= 5; d++ {
		campos.Set(fmt.Sprintf("dia_%d", d), "on")
		campos.Set(fmt.Sprintf("inicio_%d", d), "08:30")
		campos.Set(fmt.Sprintf("fim_%d", d), "17:45")
	}
	campos.Set("dia_6", "on") // o turno da noite
	campos.Set("inicio_6", "22:00")
	campos.Set("fim_6", "06:00")
	// O domingo está sem a marca: o que veio nos horários dele não conta, mesmo sem valer.
	campos.Set("inicio_0", "lixo")
	campos.Set("fim_0", "")
	resp, _ := n.acao(pagina+"/expediente", campos)
	esperarIr(t, resp, pagina)

	got := empresaDoBanco(t, p, e.ID)
	if got.Expediente == nil || got.Expediente.Fuso != "America/Manaus" {
		t.Fatalf("expediente guardado: %+v", got.Expediente)
	}
	if got.Expediente.Dias[0] != nil {
		t.Fatalf("o domingo sem marca ficou com %+v", got.Expediente.Dias[0])
	}
	for d := 1; d <= 5; d++ {
		if tn := got.Expediente.Dias[d]; tn == nil || *tn != (expediente.Turno{Inicio: "08:30", Fim: "17:45"}) {
			t.Fatalf("dia %d: %+v", d, tn)
		}
	}
	if tn := got.Expediente.Dias[6]; tn == nil || *tn != (expediente.Turno{Inicio: "22:00", Fim: "06:00"}) {
		t.Fatalf("o turno da noite: %+v", tn)
	}
	if got.Localizacao {
		t.Fatal("guardar o expediente ligou a localização")
	}
	esperarLocalizacao(t, mapa)

	// Tudo sem marca é um expediente sem dias, e vale.
	resp, _ = n.acao(pagina+"/expediente", url.Values{"fuso": {"America/Sao_Paulo"}})
	esperarIr(t, resp, pagina)
	if got = empresaDoBanco(t, p, e.ID); got.Expediente == nil || got.Expediente.Dias != [7]*expediente.Turno{} {
		t.Fatalf("expediente sem dias: %+v", got.Expediente)
	}
}

func TestExpediente_Invalido(t *testing.T) {
	p := novoPainel(t)
	n := p.logado(t)
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	_, mapa := ouvirMapa(t, p, e, "PC-MAPA")
	if err := p.a.Banco.GuardarExpediente(t.Context(), e.ID, expediente.Padrao()); err != nil {
		t.Fatal(err)
	}

	valido := func() url.Values {
		return url.Values{"fuso": {"America/Sao_Paulo"}, "dia_1": {"on"}, "inicio_1": {"08:00"}, "fim_1": {"18:00"}}
	}
	casos := map[string]func(url.Values){
		"sem o início":            func(v url.Values) { v.Del("inicio_1") },
		"sem o fim":               func(v url.Values) { v.Set("fim_1", "") },
		"sem os dois dois pontos": func(v url.Values) { v.Set("inicio_1", "0800") },
		"uma casa só":             func(v url.Values) { v.Set("inicio_1", "8:00") },
		"hora 24":                 func(v url.Values) { v.Set("fim_1", "24:00") },
		"minuto 60":               func(v url.Values) { v.Set("fim_1", "18:60") },
		"início igual ao fim":     func(v url.Values) { v.Set("fim_1", "08:00") },
		"fuso fora da lista":      func(v url.Values) { v.Set("fuso", "America/Cuiaba") },
		"sem o fuso":              func(v url.Values) { v.Del("fuso") },
		"outro dia com horário ruim": func(v url.Values) {
			v.Set("dia_2", "on")
			v.Set("inicio_2", "xx:yy")
			v.Set("fim_2", "10:00")
		},
	}
	for nome, estraga := range casos {
		t.Run(nome, func(t *testing.T) {
			v := valido()
			estraga(v)
			resp, corpo := n.acao(pagina+"/expediente", v)
			esperarStatus(t, resp, corpo, http.StatusBadRequest)
			if !strings.Contains(corpo, "<title>Chat · administração · "+tituloExpedienteRuim+"</title>") ||
				!strings.Contains(corpo, `<h1 class="titulo">Expediente inválido</h1>`) ||
				!strings.Contains(corpo, `<p class="texto">`+textoExpedienteRuim+`</p>`) {
				t.Fatalf("a página de erro não é a do expediente inválido:\n%s", corpo)
			}
			if got := empresaDoBanco(t, p, e.ID); !reflect.DeepEqual(*got.Expediente, expediente.Padrao()) {
				t.Fatalf("o expediente mudou: %+v", got.Expediente)
			}
		})
	}
	apitest.SemEvento(t, mapa, 150*time.Millisecond)
}

func TestMarcaManda(t *testing.T) {
	p := novoPainel(t)
	n := p.logado(t)
	ctx := t.Context()
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	if err := p.a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	_, ana := motoristaNoCelular(t, p, e, "CELULAR-ANA", "2001", "Ana Souza")
	_, bia := motoristaNoCelular(t, p, e, "CELULAR-BIA", "2002", "Beatriz Ramos")
	_, mapa := ouvirMapa(t, p, e, "PC-MAPA")
	mem := p.a.Localizacao.Memoria()
	caminho := func(pid int64) string { return fmt.Sprintf("%s/pessoas/%d/localizacao", pagina, pid) }
	marcada := func(pid int64) bool {
		ps, err := p.a.Banco.PessoasDaEmpresa(ctx, e.ID)
		if err != nil {
			t.Fatal(err)
		}
		for _, x := range ps {
			if x.ID == pid {
				return x.MandaLocalizacao
			}
		}
		t.Fatalf("a pessoa %d sumiu", pid)
		return false
	}

	// Com a marca: o mapa lê de novo, e a posição fica.
	if err := p.a.Banco.MarcarManda(ctx, e.ID, ana, false); err != nil {
		t.Fatal(err)
	}
	resp, _ := n.acao(caminho(ana), url.Values{"manda": {"1"}})
	esperarIr(t, resp, pagina)
	if !marcada(ana) {
		t.Fatal("a Ana não ficou marcada")
	}
	esperarLocalizacao(t, mapa)

	// Sem a marca: o banco primeiro, depois a posição some e o mapa recebe motoristaSaiu.
	resp, _ = n.acao(caminho(ana), url.Values{"manda": {"0"}})
	esperarIr(t, resp, pagina)
	if marcada(ana) {
		t.Fatal("a Ana continuou marcada")
	}
	if _, ok := mem.Dado(e.ID, ana); ok {
		t.Fatal("a posição da Ana ficou")
	}
	if ev := apitest.LerEvento[eventoMapa](t, mapa); ev.Tipo != "motoristaSaiu" || ev.Pessoa != ana {
		t.Fatalf("evento %+v; queria motoristaSaiu da Ana", ev)
	}
	if _, ok := mem.Dado(e.ID, bia); !ok {
		t.Fatal("tirar a marca da Ana apagou a Beatriz")
	}
	apitest.SemEvento(t, mapa, 150*time.Millisecond)

	// Pedido inválido.
	resp, corpo := n.acao(caminho(bia), url.Values{"manda": {"sim"}})
	esperarStatus(t, resp, corpo, http.StatusBadRequest)
	if !marcada(bia) {
		t.Fatal("um pedido inválido tirou a marca da Beatriz")
	}

	// Pessoa de outra empresa, que não existe, ou que saiu: não encontrada, e nada muda.
	outra := p.a.Empresa("Outra Ltda")
	if err := p.a.Banco.LigarLocalizacao(ctx, outra.ID, true); err != nil {
		t.Fatal(err)
	}
	_, estranha := motoristaNoCelular(t, p, outra, "CELULAR-FORA", "3001", "Fora da Silva")
	for nome, alvo := range map[string]string{
		"de outra empresa":            caminho(estranha),
		"que não existe":              caminho(99999),
		"com o id que não vale":       pagina + "/pessoas/abc/localizacao",
		"numa empresa que não existe": "/admin/empresas/99999/pessoas/1/localizacao",
	} {
		resp, corpo := n.acao(alvo, url.Values{"manda": {"0"}})
		esperarStatus(t, resp, corpo, http.StatusNotFound)
		t.Log("não encontrada:", nome)
	}
	ps, err := p.a.Banco.PessoasDaEmpresa(ctx, outra.ID)
	if err != nil || len(ps) != 1 || !ps[0].MandaLocalizacao {
		t.Fatalf("a pessoa da outra empresa mudou: %v %v", ps, err)
	}
	if _, ok := mem.Dado(outra.ID, estranha); !ok {
		t.Fatal("a posição da outra empresa sumiu")
	}
}

func TestMarcaMapa(t *testing.T) {
	p := novoPainel(t)
	n := p.logado(t)
	ctx := t.Context()
	e := p.a.Empresa("ACME Comércio Ltda")
	outra := p.a.Empresa("Outra Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	caminho := func(cid int64) string { return fmt.Sprintf("%s/computadores/%d/mapa", pagina, cid) }
	mostra := func(cid int64) bool {
		ps, err := p.a.Banco.PessoasDaEmpresa(ctx, e.ID)
		if err != nil {
			t.Fatal(err)
		}
		for _, x := range ps {
			for _, c := range x.Computadores {
				if c.ID == cid {
					return c.MostraMapa
				}
			}
		}
		t.Fatalf("o computador %d sumiu", cid)
		return false
	}

	chaveA := entrarNoPC(p, e, "PC-A", "2001", "Ana Souza")
	chaveB := entrarNoPC(p, e, "PC-B", "2002", "Beatriz Ramos")
	a, b := idDoComputador(p, "PC-A"), idDoComputador(p, "PC-B")
	canalA, canalB := p.a.Conectar(chaveA), p.a.Conectar(chaveB)

	// Marcar o A: ele é o único marcado e já recebe o aviso (o B, não).
	resp, _ := n.acao(caminho(a), url.Values{"mostra": {"1"}})
	esperarIr(t, resp, pagina)
	if !mostra(a) || mostra(b) {
		t.Fatal("a marca do A não ficou só nele")
	}
	esperarLocalizacao(t, canalA)

	// Tirar a marca do A: ele ainda recebe o aviso, para saber que perdeu o mapa. O B marcado também.
	if err := p.a.Banco.MarcarMapa(ctx, e.ID, b, true); err != nil {
		t.Fatal(err)
	}
	resp, _ = n.acao(caminho(a), url.Values{"mostra": {"0"}})
	esperarIr(t, resp, pagina)
	if mostra(a) {
		t.Fatal("o A continuou marcado")
	}
	esperarLocalizacao(t, canalA)
	esperarLocalizacao(t, canalB) // o B, que não era marcado, não recebeu nada antes: só este aviso
	apitest.SemEvento(t, canalB, 150*time.Millisecond)

	// Um pedido que não diz se é para marcar ou desmarcar não muda nada.
	resp, corpo := n.acao(caminho(a), url.Values{"mostra": {"talvez"}})
	esperarStatus(t, resp, corpo, http.StatusBadRequest)

	// O celular nunca é marcado: a página é a "não encontrada".
	celular := p.a.Pedir("", "POST", "/api/v1/computadores",
		map[string]string{"codigo": e.Codigo, "computador": "CELULAR-ANA", "tipo": "celular"})
	if celular.StatusCode != http.StatusCreated {
		t.Fatalf("ligar o celular: %d", celular.StatusCode)
	}
	chaveCel := apitest.LerJSON[struct {
		Chave string `json:"chave"`
	}](t, celular).Chave
	p.a.Entrar(chaveCel, "2001", "Ana Souza")
	cel := idDoComputador(p, "CELULAR-ANA")
	resp, corpo = n.acao(caminho(cel), url.Values{"mostra": {"1"}})
	esperarStatus(t, resp, corpo, http.StatusNotFound)
	if ids, err := p.a.Banco.ComputadoresDoMapa(ctx, e.ID); err != nil || len(ids) != 1 || ids[0] != b {
		t.Fatalf("os computadores do mapa: %v %v", ids, err)
	}

	// Um de outra empresa, um que não existe e um que saiu.
	p.a.Ligar(outra.Codigo, "PC-FORA")
	fora := idDoComputador(p, "PC-FORA")
	if err := p.a.Banco.TirarComputador(ctx, e.ID, b); err != nil {
		t.Fatal(err)
	}
	for nome, alvo := range map[string]string{
		"de outra empresa":       caminho(fora),
		"que não existe":         caminho(99999),
		"que saiu":               caminho(b),
		"com o id ruim":          pagina + "/computadores/abc/mapa",
		"empresa que não existe": "/admin/empresas/99999/computadores/1/mapa",
	} {
		resp, corpo := n.acao(alvo, url.Values{"mostra": {"1"}})
		esperarStatus(t, resp, corpo, http.StatusNotFound)
		t.Log("não encontrado:", nome)
	}
	if ids, err := p.a.Banco.ComputadoresDoMapa(ctx, outra.ID); err != nil || len(ids) != 0 {
		t.Fatalf("a outra empresa ficou com o mapa: %v %v", ids, err)
	}
}

func TestLocalizacao_CsrfErrado(t *testing.T) {
	p := novoPainel(t)
	n := p.logado(t)
	ctx := t.Context()
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	entrarNoPC(p, e, "PC-A", "2001", "Ana Souza")
	cid := idDoComputador(p, "PC-A")
	pessoas, err := p.a.Banco.PessoasDaEmpresa(ctx, e.ID)
	if err != nil || len(pessoas) != 1 {
		t.Fatalf("pessoas: %v %v", pessoas, err)
	}
	pid := pessoas[0].ID

	pedidos := map[string]url.Values{
		pagina + "/localizacao":                               {"ligar": {"1"}},
		pagina + "/expediente":                                {"fuso": {"America/Manaus"}},
		fmt.Sprintf("%s/pessoas/%d/localizacao", pagina, pid): {"manda": {"1"}},
		fmt.Sprintf("%s/computadores/%d/mapa", pagina, cid):   {"mostra": {"1"}},
	}
	for caminho, campos := range pedidos {
		resp, corpo := n.post(caminho, campos) // sem o csrf
		esperarStatus(t, resp, corpo, http.StatusForbidden)
		campos.Set("csrf", "errado")
		resp, corpo = n.post(caminho, campos)
		esperarStatus(t, resp, corpo, http.StatusForbidden)
	}
	got := empresaDoBanco(t, p, e.ID)
	if got.Localizacao || got.Expediente != nil {
		t.Fatalf("um pedido sem o csrf mudou a empresa: %+v", got)
	}
	if ids, _ := p.a.Banco.ComputadoresDoMapa(ctx, e.ID); len(ids) != 0 {
		t.Fatal("um pedido sem o csrf marcou o mapa")
	}
	if ps, _ := p.a.Banco.PessoasDaEmpresa(ctx, e.ID); ps[0].MandaLocalizacao {
		t.Fatal("um pedido sem o csrf marcou a pessoa")
	}

	// Sem sessão, tudo vai para a entrada.
	anonimo := p.navegador(t)
	for caminho, campos := range pedidos {
		resp, _ := anonimo.post(caminho, campos)
		esperarIr(t, resp, "/admin/entrar")
	}
}

// A página da empresa: o cartão, as marcas, as linhas de estado e os aparelhos.
func TestEmpresa_CartaoELinhas(t *testing.T) {
	p := novoPainel(t)
	n := p.logado(t)
	ctx := t.Context()
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	ver := func() string {
		resp, corpo := n.get(pagina)
		esperarStatus(t, resp, corpo, http.StatusOK)
		return corpo
	}
	tem := func(corpo string, quer ...string) {
		t.Helper()
		for _, q := range quer {
			if !strings.Contains(corpo, q) {
				t.Fatalf("a página não tem %q:\n%s", q, corpo)
			}
		}
	}
	nao := func(corpo string, nao ...string) {
		t.Helper()
		for _, q := range nao {
			if strings.Contains(corpo, q) {
				t.Fatalf("a página tem %q:\n%s", q, corpo)
			}
		}
	}

	// Desligada e sem nunca ter ligado: o texto, o botão principal, e o expediente escondido.
	c := ver()
	tem(c, ">LOCALIZAÇÃO<", ">DESLIGADA<", textoDesligada, ">Ligar a localização<", textoAjudaTabela,
		">NOME<", ">RAMAL<", ">ESTADO<", ">LOCALIZAÇÃO<", ">APARELHOS<")
	nao(c, ">LIGADA<", textoLigada, "Desligar a localização", ">Expediente<", "Guardar o expediente", ">COMPUTADORES<")
	// O cartão fica entre o código de entrada e as pessoas.
	if !(strings.Index(c, "CÓDIGO DE ENTRADA") < strings.Index(c, ">LOCALIZAÇÃO<") &&
		strings.Index(c, ">LOCALIZAÇÃO<") < strings.Index(c, "PESSOAS NO CHAT")) {
		t.Fatal("o cartão não está entre o código e as pessoas")
	}
	tem(c, `action="`+pagina+`/localizacao"`, `name="ligar" value="1"`)

	// Ligada: o texto, o botão secundário, o expediente padrão e o fuso.
	if err := p.a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	c = ver()
	tem(c, ">LIGADA<", textoLigada, ">Desligar a localização<", ">Expediente<", textoAjudaExpediente,
		">Guardar o expediente<", ">Domingo<", ">Segunda-feira<", ">Terça-feira<", ">Quarta-feira<", ">Quinta-feira<",
		">Sexta-feira<", ">Sábado<", "Sem expediente", `aria-label="Início, segunda-feira"`,
		`aria-label="Fim, segunda-feira"`, `aria-label="Início, sábado"`, `action="`+pagina+`/expediente"`,
		`name="ligar" value="0"`)
	tem(c, `name="inicio_1" value="08:00"`, `name="fim_1" value="18:00"`)
	tem(c, `name="dia_1" value="on" checked`)
	nao(c, `name="dia_0" value="on" checked`, `name="dia_6" value="on" checked`, ">DESLIGADA<", textoDesligada)
	tem(c, ">Brasília (UTC−3)<", ">Fernando de Noronha (UTC−2)<", ">Manaus (UTC−4)<", ">Rio Branco (UTC−5)<")
	tem(c, `value="America/Sao_Paulo" selected`)
	if got := strings.Count(c, "<option"); got != len(expediente.Fusos()) {
		t.Fatalf("%d opções de fuso; queria %d", got, len(expediente.Fusos()))
	}
	for _, f := range expediente.Fusos() {
		tem(c, `value="`+f+`"`)
	}

	// Desligada de novo: o expediente guardado continua aparecendo, agora com o selo e o botão da desligada.
	if err := p.a.Banco.LigarLocalizacao(ctx, e.ID, false); err != nil {
		t.Fatal(err)
	}
	c = ver()
	tem(c, ">DESLIGADA<", textoDesligada, ">Ligar a localização<", ">Expediente<", ">Guardar o expediente<")
	if err := p.a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}

	// As pessoas: Ana (celular, com a posição), Bia (pausada), Caio (sem posição), Dora (sem a marca), Edu (um PC).
	_, ana := motoristaNoCelular(t, p, e, "CELULAR-ANA", "2001", "Ana Souza")
	_, bia := motoristaNoCelular(t, p, e, "CELULAR-BIA", "2002", "Beatriz Ramos")
	_, caio := motoristaNoCelular(t, p, e, "CELULAR-CAIO", "2003", "Caio Lima")
	p.a.Localizacao.Memoria().Apagar(e.ID, caio)
	entrarNoPC(p, e, "PC-EDU", "2005", "Eduardo Dias")
	entrarNoPC(p, e, "PC-DORA", "2004", "Dora Prado")
	if err := p.a.Banco.Pausar(ctx, e.ID, bia, "suporte", p.a.Relogio.Agora().UnixMilli()); err != nil {
		t.Fatal(err)
	}
	p.a.Relogio.Avancar(2 * time.Minute)

	c = ver()
	nao(c, "-23.5", "-46.6", "-23,5", "-46,6") // a página nunca mostra o lugar
	eAna := linhaDaPessoa(t, c, "Ana Souza")
	tem(eAna, ">Manda a localização<", `name="manda" value="1" checked`, "posição há 2 min", "Guardar",
		`aria-label="Tirar o celular CELULAR-ANA do chat"`,
		`action="`+fmt.Sprintf("%s/pessoas/%d/localizacao", pagina, ana)+`"`)
	nao(eAna, "Mostra o mapa", "sem posição", "pausada")
	tem(linhaDaPessoa(t, c, "Beatriz Ramos"), "pausada pelo gerente")
	nao(linhaDaPessoa(t, c, "Beatriz Ramos"), "posição há", "sem posição")
	eCaio := linhaDaPessoa(t, c, "Caio Lima")
	tem(eCaio, "sem posição")
	nao(eCaio, "posição há", "pausada")
	eDora := linhaDaPessoa(t, c, "Dora Prado")
	tem(eDora, ">Manda a localização<")
	nao(eDora, `name="manda" value="1" checked`, "sem posição", "posição há", "pausada")

	// O PC: a marca do mapa e o chip de sempre; sem a marca ela não vem marcada.
	eEdu := linhaDaPessoa(t, c, "Eduardo Dias")
	pcEdu := idDoComputador(p, "PC-EDU")
	tem(eEdu, "PC-EDU", ">Mostra o mapa<", `aria-label="Tirar o computador PC-EDU do chat"`,
		fmt.Sprintf(`action="%s/computadores/%d/mapa"`, pagina, pcEdu), `name="mostra" value="1"`)
	nao(eEdu, `name="mostra" value="1" checked`, "Tirar o celular")
	if err := p.a.Banco.MarcarMapa(ctx, e.ID, pcEdu, true); err != nil {
		t.Fatal(err)
	}
	c = ver()
	tem(linhaDaPessoa(t, c, "Eduardo Dias"), `name="mostra" value="1" checked`)

	// Sem a localização ligada, as marcas ficam, mas a linha de estado some.
	if err := p.a.Banco.LigarLocalizacao(ctx, e.ID, false); err != nil {
		t.Fatal(err)
	}
	c = ver()
	nao(c, "posição há", "sem posição", "pausada pelo gerente")
	tem(linhaDaPessoa(t, c, "Ana Souza"), `name="manda" value="1" checked`)
}

// Sem o serviço (Deps.Localizacao nil), as rotas não existem e a página não tem o cartão.
func TestLocalizacao_SemOServico(t *testing.T) {
	a := apitest.Novo(t)
	h := admin.Novo(admin.Deps{Banco: a.Banco, Hub: a.Hub, Armazem: a.Armazem, Teste: true, Gerente: a.Gerente,
		Base: a.Base})
	srv := httptest.NewServer(h)
	t.Cleanup(srv.Close)
	if err := a.Banco.CriarAdmin(t.Context(), usuarioTeste, senhaTeste); err != nil {
		t.Fatal(err)
	}
	p := &painel{a: a, srv: srv}
	n := p.logado(t)
	e := a.Empresa("ACME Comércio Ltda")
	entrarNoPC(p, e, "PC-A", "2001", "Ana Souza")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)

	resp, corpo := n.get(pagina)
	esperarStatus(t, resp, corpo, http.StatusOK)
	for _, nao := range []string{">LOCALIZAÇÃO<", "Ligar a localização", "Manda a localização", "Mostra o mapa",
		textoAjudaTabela} {
		if strings.Contains(corpo, nao) {
			t.Fatalf("a página tem %q sem o serviço", nao)
		}
	}
	for _, caminho := range []string{pagina + "/localizacao", pagina + "/expediente", pagina + "/pessoas/1/localizacao",
		pagina + "/computadores/1/mapa"} {
		resp, corpo := n.acao(caminho, url.Values{"ligar": {"1"}, "manda": {"1"}, "mostra": {"1"}})
		esperarStatus(t, resp, corpo, http.StatusNotFound)
	}
	if empresaDoBanco(t, p, e.ID).Localizacao {
		t.Fatal("a rota que não devia existir ligou a localização")
	}
}

// ligaCelular liga um celular da empresa e entra nele como a pessoa do ramal; o celular nunca abre o canal.
func ligaCelular(t *testing.T, p *painel, e banco.Empresa, aparelho, ramal, nome string) {
	t.Helper()
	resp := p.a.Pedir("", "POST", "/api/v1/computadores",
		map[string]string{"codigo": e.Codigo, "computador": aparelho, "tipo": "celular"})
	if resp.StatusCode != http.StatusCreated {
		t.Fatalf("ligar o celular: %d", resp.StatusCode)
	}
	chave := apitest.LerJSON[struct {
		Chave string `json:"chave"`
	}](t, resp).Chave
	p.a.Entrar(chave, ramal, nome)
}

// O estado do ramal vem só dos PCs: o celular não entra nele, nas duas páginas.
func TestEmpresa_CelularNaoEntraNoEstadoDoRamal(t *testing.T) {
	p := novoPainel(t)
	p.a.Relogio.Definir(hoje0943)
	e := p.a.Empresa("ACME Comércio Ltda")
	ligadoCom(p, e, "PC-ANA", "2001", "Ana Souza", "conectado", 7200)
	ligaCelular(t, p, e, "CELULAR-ANA", "2001", "Ana Souza")
	ligaCelular(t, p, e, "CELULAR-BIA", "2002", "Beatriz Ramos")

	_, corpo := paginaDaEmpresa(t, p, e)
	// A Ana: o estado do PC, e o chip do celular sem estado nenhum para o leitor de tela.
	ana := linhaDaPessoa(t, corpo, "Ana Souza")
	if classe, nome, _ := estadoNaLinha(t, ana); classe != "online" || nome != "Online" {
		t.Fatalf("a Ana: %s %s; queria online", classe, nome)
	}
	if strings.Contains(ana, "CELULAR-ANA</span>\n                <span class=\"so-leitor\"") ||
		strings.Count(ana, `class="pc pc-`) != 1 {
		t.Fatalf("o chip do celular tem estado ou bolinha:\n%s", ana)
	}
	// A Beatriz só tem o celular: o estado de quem não tem computador, e não a última vez do celular.
	bia := linhaDaPessoa(t, corpo, "Beatriz Ramos")
	if classe, nome, detalhe := estadoNaLinha(t, bia); classe != "offline" || nome != "Offline" ||
		detalhe != "sem computador no chat" {
		t.Fatalf("a Beatriz: %s %s %q; queria offline, sem computador no chat", classe, nome, detalhe)
	}
	if strings.Contains(bia, `class="pc pc-`) {
		t.Fatalf("o celular da Beatriz tem a bolinha do ramal:\n%s", bia)
	}
	if !strings.Contains(corpo, "O estado do ramal vem só dos PCs: o celular e os aparelhos de mesa não entram nele.") ||
		strings.Contains(corpo, "não aparecem aqui") {
		t.Fatal("a nota da página não é a nova")
	}

	// A primeira página: a empresa conta a Ana online e a Beatriz offline.
	_, primeira := primeiraPagina(t, p)
	linha := regexp.MustCompile(`(?s)<tr>\s*<td class="forte">ACME.*?</tr>`).FindString(secao(t, primeira, "empresas"))
	if !strings.Contains(linha, "1 online") || !strings.Contains(linha, "1 offline") {
		t.Fatalf("as contas da empresa na primeira página:\n%s", linha)
	}
}

// Fora do expediente a linha de estado diz "sem posição", mesmo que a varredura ainda não tenha apagado a posição
// da memória: na hora em que o expediente acaba, e logo depois de o gerente guardar um expediente que exclui agora.
func TestEmpresa_EstadoForaDoExpediente(t *testing.T) {
	p := novoPainel(t)
	n := p.logado(t)
	ctx := t.Context()
	e := p.a.Empresa("ACME Comércio Ltda")
	pagina := fmt.Sprintf("/admin/empresas/%d", e.ID)
	if err := p.a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil { // segunda a sexta, das 08:00 às 18:00
		t.Fatal(err)
	}
	_, ana := motoristaNoCelular(t, p, e, "CELULAR-ANA", "2001", "Ana Souza") // quarta, 09:00 em Brasília
	estado := func() string {
		resp, corpo := n.get(pagina)
		esperarStatus(t, resp, corpo, http.StatusOK)
		return corpo
	}
	if c := estado(); !strings.Contains(linhaDaPessoa(t, c, "Ana Souza"), "posição há") {
		t.Fatalf("dentro do expediente a linha não diz a posição:\n%s", linhaDaPessoa(t, c, "Ana Souza"))
	}

	// O expediente acaba (a varredura ainda não rodou): a posição segue na memória, e a página não a mostra.
	p.a.Relogio.Definir(time.Date(2026, 11, 4, 22, 0, 0, 0, time.UTC)) // quarta, 19:00 em Brasília
	if _, ok := p.a.Localizacao.Memoria().Dado(e.ID, ana); !ok {
		t.Fatal("a posição saiu da memória: o teste não prova nada")
	}
	linha := linhaDaPessoa(t, estado(), "Ana Souza")
	if !strings.Contains(linha, "sem posição") || strings.Contains(linha, "posição há") {
		t.Fatalf("fora do expediente:\n%s", linha)
	}

	// O gerente guarda um expediente que exclui agora (só o domingo), com o relógio dentro do antigo.
	p.a.Relogio.Definir(time.Date(2026, 11, 4, 15, 0, 0, 0, time.UTC)) // quarta, 12:00
	resp, _ := n.acao(pagina+"/expediente", url.Values{"fuso": {"America/Sao_Paulo"}, "dia_0": {"on"},
		"inicio_0": {"08:00"}, "fim_0": {"18:00"}})
	esperarIr(t, resp, pagina)
	if _, ok := p.a.Localizacao.Memoria().Dado(e.ID, ana); !ok {
		t.Fatal("a posição saiu da memória: o teste não prova nada")
	}
	linha = linhaDaPessoa(t, estado(), "Ana Souza")
	if !strings.Contains(linha, "sem posição") || strings.Contains(linha, "posição há") {
		t.Fatalf("depois de guardar um expediente que exclui agora:\n%s", linha)
	}
}
