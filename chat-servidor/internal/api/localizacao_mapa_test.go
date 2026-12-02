package api_test

import (
	"fmt"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
)

const rotaMotoristas = "/api/v1/localizacao/motoristas"

func rotaPausa(pessoa any) string { return fmt.Sprintf("%s/%v/pausa", rotaMotoristas, pessoa) }

// pcDoMapa liga um computador da empresa e o marca com "Mostra o mapa". Com ramal vazio, ninguém entra nele.
func pcDoMapa(a *apitest.Ambiente, e banco.Empresa, nome, ramal, pessoa string) string {
	a.T.Helper()
	chave := a.Ligar(e.Codigo, nome)
	if ramal != "" {
		a.Entrar(chave, ramal, pessoa)
	}
	if err := a.Banco.MarcarMapa(a.T.Context(), e.ID, idDoComputador(a, nome), true); err != nil {
		a.T.Fatal(err)
	}
	return chave
}

type respostaMotoristas struct {
	Motoristas []eventoMotorista2 `json:"motoristas"`
	Dentro     bool               `json:"dentro"`
	Muda       *int64             `json:"muda"`
	Expediente *struct {
		Fuso string `json:"fuso"`
	} `json:"expediente"`
}

type eventoMotorista2 struct {
	Pessoa struct {
		ID   int64  `json:"id"`
		Nome string `json:"nome"`
	} `json:"pessoa"`
	Posicao *struct {
		Lat float64 `json:"lat"`
	} `json:"posicao"`
	SemLocalizacao bool `json:"semLocalizacao"`
	Pausa          *struct {
		Por string `json:"por"`
		Em  int64  `json:"em"`
	} `json:"pausa"`
}

type eventoComPausa struct {
	Tipo      string           `json:"tipo"`
	Motorista eventoMotorista2 `json:"motorista"`
}

func TestMotoristas_SoNoPCMarcado(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	if st := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
		t.Fatalf("posição: %d", st)
	}
	pc := pcDoMapa(a, e, "PC-MAPA", "", "")
	resp := a.Pedir(pc, "GET", rotaMotoristas, nil)
	if resp.StatusCode != 200 {
		t.Fatalf("PC marcado: %d", resp.StatusCode)
	}
	if cc := resp.Header.Get("Cache-Control"); cc != "no-store" {
		t.Fatalf("Cache-Control = %q; queria no-store", cc)
	}
	r := apitest.LerJSON[respostaMotoristas](t, resp)
	if len(r.Motoristas) != 1 || r.Motoristas[0].Pessoa.ID != pessoa || r.Motoristas[0].Posicao == nil ||
		r.Motoristas[0].Posicao.Lat != -23.5 || r.Motoristas[0].Pausa != nil {
		t.Fatalf("motoristas %+v", r.Motoristas)
	}
	if !r.Dentro || r.Muda == nil || *r.Muda != qua(18, 0, 0).UnixMilli() || r.Expediente == nil ||
		r.Expediente.Fuso != "America/Sao_Paulo" {
		t.Fatalf("resposta %+v", r)
	}

	// Um PC sem a marca, mesmo com a conta de um gerente, não vê o mapa.
	gerente := a.Ligar(e.Codigo, "PC-GERENTE")
	a.Entrar(gerente, "1000", "Gerente Um")
	if s, er, _ := erroDe(t, a.Pedir(gerente, "GET", rotaMotoristas, nil)); s != 403 || er != "semMapa" {
		t.Fatalf("PC sem marca: %d %q", s, er)
	}
	// Um celular nunca vê o mapa.
	if s, er, _ := erroDe(t, a.Pedir(chave, "GET", rotaMotoristas, nil)); s != 403 || er != "semMapa" {
		t.Fatalf("celular: %d %q", s, er)
	}
	// Sem a chave: 401.
	if st := a.Pedir("", "GET", rotaMotoristas, nil).StatusCode; st != 401 {
		t.Fatalf("sem chave: %d", st)
	}
	// Com a localização desligada, até o PC marcado leva 403.
	if err := a.Banco.LigarLocalizacao(t.Context(), e.ID, false); err != nil {
		t.Fatal(err)
	}
	if s, er, _ := erroDe(t, a.Pedir(pc, "GET", rotaMotoristas, nil)); s != 403 || er != "semMapa" {
		t.Fatalf("desligada: %d %q", s, er)
	}
}

func TestMotoristas_SemMotoristasVaiVazio(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	if err := a.Banco.LigarLocalizacao(t.Context(), e.ID, true); err != nil {
		t.Fatal(err)
	}
	pc := pcDoMapa(a, e, "PC-MAPA", "", "")
	bruto := apitest.LerJSON[map[string]any](t, a.Pedir(pc, "GET", rotaMotoristas, nil))
	lista, ok := bruto["motoristas"].([]any)
	if !ok || len(lista) != 0 {
		t.Fatalf("motoristas = %#v; queria []", bruto["motoristas"])
	}
}

func TestMotoristas_OutraEmpresa(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	a.Pedir(chave, "PUT", rotaPosicao, posicaoOk())
	outra := a.Empresa("Outra Ltda")
	if err := a.Banco.LigarLocalizacao(t.Context(), outra.ID, true); err != nil {
		t.Fatal(err)
	}
	pcOutra := pcDoMapa(a, outra, "PC-OUTRA", "", "")

	respOutra := a.Pedir(pcOutra, "GET", rotaMotoristas, nil)
	if respOutra.StatusCode != 200 {
		t.Fatalf("PC da outra empresa: %d", respOutra.StatusCode)
	}
	brutoOutra := apitest.LerJSON[map[string]any](t, respOutra)
	if lista, ok := brutoOutra["motoristas"].([]any); !ok || len(lista) != 0 {
		t.Fatalf("a outra empresa vê %#v; queria []", brutoOutra["motoristas"])
	}
	for _, metodo := range []string{"POST", "DELETE"} {
		s, er, _ := erroDe(t, a.Pedir(pcOutra, metodo, rotaPausa(pessoa), nil))
		if s != 404 || er != "naoEncontrado" {
			t.Fatalf("%s de outra empresa: %d %q", metodo, s, er)
		}
	}
	if _, em, _, err := a.Banco.MarcasDaPessoa(t.Context(), e.ID, pessoa); err != nil || em != 0 {
		t.Fatalf("a pausa de outra empresa pegou: %d %v", em, err)
	}
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, pessoa); !ok {
		t.Fatal("o dado da pessoa sumiu")
	}
}

func TestMotoristas_ForaDoExpediente(t *testing.T) {
	a, e, chave, _, _ := motoristaDoCelular(t)
	a.Pedir(chave, "PUT", rotaPosicao, posicaoOk())
	pc := pcDoMapa(a, e, "PC-MAPA", "", "")
	a.Relogio.Definir(qua(18, 0, 1))
	a.Localizacao.Varrer(t.Context(), a.Relogio.Agora())
	r := apitest.LerJSON[respostaMotoristas](t, a.Pedir(pc, "GET", rotaMotoristas, nil))
	if len(r.Motoristas) != 1 || r.Motoristas[0].Posicao != nil || r.Dentro || r.Muda == nil ||
		*r.Muda != qua(32, 0, 0).UnixMilli() {
		t.Fatalf("fora do expediente: %+v muda %v", r, r.Muda)
	}
}

func TestPausa_PausaERetoma(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	pc := pcDoMapa(a, e, "PC-MAPA", "1000", "Ana Souza")
	mapa := a.Conectar(pc)
	if st := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
		t.Fatalf("posição: %d", st)
	}
	apitest.LerEvento[eventoComPausa](t, mapa)

	resp := a.Pedir(pc, "POST", rotaPausa(pessoa), nil)
	if resp.StatusCode != 204 {
		t.Fatalf("pausar: %d", resp.StatusCode)
	}
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, pessoa); ok {
		t.Fatal("o dado ficou depois da pausa")
	}
	ev := apitest.LerEvento[eventoComPausa](t, mapa)
	agora := a.Relogio.Agora().UnixMilli()
	if ev.Tipo != "motorista" || ev.Motorista.Pessoa.ID != pessoa || ev.Motorista.Posicao != nil ||
		ev.Motorista.SemLocalizacao || ev.Motorista.Pausa == nil || ev.Motorista.Pausa.Por != "Ana Souza" ||
		ev.Motorista.Pausa.Em != agora {
		t.Fatalf("evento %+v", ev)
	}
	if s, er, _ := erroDe(t, a.Pedir(chave, "PUT", rotaPosicao, posicaoOk())); s != 409 || er != "pausada" {
		t.Fatalf("o celular manda pausada: %d %q", s, er)
	}
	r := apitest.LerJSON[respostaMotoristas](t, a.Pedir(pc, "GET", rotaMotoristas, nil))
	if len(r.Motoristas) != 1 || r.Motoristas[0].Pausa == nil || r.Motoristas[0].Posicao != nil {
		t.Fatalf("a lista pausada: %+v", r.Motoristas)
	}

	if st := a.Pedir(pc, "DELETE", rotaPausa(pessoa), nil).StatusCode; st != 204 {
		t.Fatalf("retomar: %d", st)
	}
	ev = apitest.LerEvento[eventoComPausa](t, mapa)
	if ev.Tipo != "motorista" || ev.Motorista.Pessoa.ID != pessoa || ev.Motorista.Pausa != nil {
		t.Fatalf("evento da retomada %+v", ev)
	}
	if st := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
		t.Fatalf("o celular não voltou a mandar: %d", st)
	}
	// Retomar quem não está pausada não é erro.
	if st := a.Pedir(pc, "DELETE", rotaPausa(pessoa), nil).StatusCode; st != 204 {
		t.Fatalf("retomar de novo: %d", st)
	}
}

func TestPausa_Erros(t *testing.T) {
	a, e, _, _, pessoa := motoristaDoCelular(t)
	pc := pcDoMapa(a, e, "PC-MAPA", "", "")
	semMarca := a.Entrar(a.Ligar(e.Codigo, "PC-02"), "2002", "Sem Marca").ID
	gerente := a.Ligar(e.Codigo, "PC-GERENTE")
	a.Entrar(gerente, "1000", "Gerente Um")

	for _, metodo := range []string{"POST", "DELETE"} {
		if st := a.Pedir("", metodo, rotaPausa(pessoa), nil).StatusCode; st != 401 {
			t.Fatalf("%s sem chave: %d", metodo, st)
		}
		// O 403 vem antes do 404: o PC sem marca nem fica sabendo se o id existe.
		for _, id := range []any{pessoa, 99999, "abc"} {
			if s, er, _ := erroDe(t, a.Pedir(gerente, metodo, rotaPausa(id), nil)); s != 403 || er != "semMapa" {
				t.Fatalf("%s %v sem marca: %d %q", metodo, id, s, er)
			}
		}
		for _, id := range []any{semMarca, 99999, "abc", 0, -3} {
			if s, er, _ := erroDe(t, a.Pedir(pc, metodo, rotaPausa(id), nil)); s != 404 || er != "naoEncontrado" {
				t.Fatalf("%s %v: %d %q", metodo, id, s, er)
			}
		}
	}
}

func TestPausa_SemPessoaUsaONomeDoComputador(t *testing.T) {
	a, e, _, _, pessoa := motoristaDoCelular(t)
	pc := pcDoMapa(a, e, "PC-MAPA", "", "")
	mapa := a.Conectar(pc)
	if st := a.Pedir(pc, "POST", rotaPausa(pessoa), nil).StatusCode; st != 204 {
		t.Fatalf("pausar: %d", st)
	}
	ev := apitest.LerEvento[eventoComPausa](t, mapa)
	if ev.Motorista.Pausa == nil || ev.Motorista.Pausa.Por != "PC-MAPA" {
		t.Fatalf("evento %+v; queria por PC-MAPA", ev)
	}
}

func TestEventos_SoNosMapas(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	pc := pcDoMapa(a, e, "PC-MAPA", "1000", "Ana Souza")
	semMarca := a.Ligar(e.Codigo, "PC-GERENTE")
	a.Entrar(semMarca, "1001", "Gerente Um")
	outroCelular, _ := ligarCelular(a, e, "CELULAR-02")
	mapa, gerente, celular := a.Conectar(pc), a.Conectar(semMarca), a.Conectar(outroCelular)

	if st := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
		t.Fatalf("posição: %d", st)
	}
	ev := apitest.LerEvento[eventoComPausa](t, mapa)
	if ev.Tipo != "motorista" || ev.Motorista.Pessoa.ID != pessoa || ev.Motorista.Posicao == nil {
		t.Fatalf("evento %+v", ev)
	}
	apitest.SemEvento(t, gerente, 150*time.Millisecond)
	apitest.SemEvento(t, celular, 150*time.Millisecond)
}

// Spec 4.3: o celular que sai do chat por conta própria leva a posição junto, e os mapas ficam sabendo.
func TestSaidas_CelularQueSaiPorConta(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	pc := pcDoMapa(a, e, "PC-MAPA", "", "")
	mapa := a.Conectar(pc)
	a.Pedir(chave, "PUT", rotaPosicao, posicaoOk())
	apitest.LerEvento[eventoComPausa](t, mapa)

	if st := a.Pedir(chave, "DELETE", "/api/v1/computadores/eu", nil).StatusCode; st != 204 {
		t.Fatalf("sair: %d", st)
	}
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, pessoa); ok {
		t.Fatal("a posição ficou na memória")
	}
	ev := apitest.LerEvento[eventoComPausa](t, mapa)
	if ev.Tipo != "motorista" || ev.Motorista.Pessoa.ID != pessoa || ev.Motorista.Posicao != nil ||
		ev.Motorista.SemLocalizacao {
		t.Fatalf("evento %+v", ev)
	}
	// Um PC que sai sem ter mandado posição não avisa ninguém.
	if st := a.Pedir(pc, "DELETE", "/api/v1/computadores/eu", nil).StatusCode; st != 204 {
		t.Fatalf("o PC sai: %d", st)
	}
}
