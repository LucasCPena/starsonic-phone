package api_test

import (
	"database/sql"
	"fmt"
	"io"
	"math"
	"net/http"
	"strings"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/localizacao"

	_ "modernc.org/sqlite"
)

const (
	rotaLocalizacao = "/api/v1/localizacao"
	rotaPosicao     = "/api/v1/localizacao/posicao"
)

// quarta 2026-11-04 no horário de Brasília (UTC-3); o relógio de teste começa às 09:00.
func qua(h, m, s int) time.Time { return time.Date(2026, 11, 4, h+3, m, s, 0, time.UTC) }

func posicaoOk() map[string]any {
	return map[string]any{"lat": -23.5, "lon": -46.6, "precisao": 12.5, "idadeMs": 2000}
}

// ligarCelular liga um aparelho do tipo celular pela API e devolve a chave e o id.
func ligarCelular(a *apitest.Ambiente, e banco.Empresa, nome string) (chave string, id int64) {
	a.T.Helper()
	resp := a.Pedir("", "POST", "/api/v1/computadores",
		map[string]string{"codigo": e.Codigo, "computador": nome, "tipo": "celular"})
	if resp.StatusCode != http.StatusCreated {
		a.T.Fatalf("ligar o celular: status %d", resp.StatusCode)
	}
	chave = apitest.LerJSON[struct {
		Chave string `json:"chave"`
	}](a.T, resp).Chave
	return chave, idDoComputador(a, nome)
}

// motoristaDoCelular monta uma empresa com a localização ligada, um celular e a pessoa 2001 marcada nele.
func motoristaDoCelular(t *testing.T) (a *apitest.Ambiente, e banco.Empresa, chave string, id, pessoa int64) {
	t.Helper()
	a = apitest.Novo(t)
	e = a.Empresa("ACME Comércio Ltda")
	if err := a.Banco.LigarLocalizacao(t.Context(), e.ID, true); err != nil {
		t.Fatal(err)
	}
	chave, id = ligarCelular(a, e, "CELULAR-01")
	pessoa = a.Entrar(chave, "2001", "Motorista Um").ID
	if err := a.Banco.MarcarManda(t.Context(), e.ID, pessoa, true); err != nil {
		t.Fatal(err)
	}
	return a, e, chave, id, pessoa
}

type respostaLocalizacao struct {
	Ligada     bool `json:"ligada"`
	Expediente *struct {
		Fuso string `json:"fuso"`
	} `json:"expediente"`
	Dentro      bool   `json:"dentro"`
	Muda        *int64 `json:"muda"`
	Manda       bool   `json:"manda"`
	Pausada     bool   `json:"pausada"`
	MostraMapa  bool   `json:"mostraMapa"`
	CreditoMapa string `json:"creditoMapa"`
}

func erroDe(t *testing.T, resp *http.Response) (status int, erro string, campo string) {
	t.Helper()
	j := apitest.LerJSON[struct {
		Erro  string `json:"erro"`
		Campo string `json:"campo"`
	}](t, resp)
	return resp.StatusCode, j.Erro, j.Campo
}

func TestLocalizacao_LerDesligada(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	chave := a.Ligar(e.Codigo, "RECEPCAO-01") // sem pessoa: a leitura não pede
	resp := a.Pedir(chave, "GET", rotaLocalizacao, nil)
	if resp.StatusCode != 200 {
		t.Fatalf("status %d", resp.StatusCode)
	}
	// Os campos que valem null têm de ir como null no JSON.
	bruto := apitest.LerJSON[map[string]any](t, resp)
	for _, k := range []string{"expediente", "muda"} {
		if v, ok := bruto[k]; !ok || v != nil {
			t.Fatalf("%s = %v (presente %v); queria null", k, v, ok)
		}
	}
	for _, k := range []string{"ligada", "dentro", "manda", "pausada", "mostraMapa"} {
		if v, ok := bruto[k]; !ok || v != false {
			t.Fatalf("%s = %v; queria false", k, v)
		}
	}
	if bruto["creditoMapa"] != "© OpenStreetMap" {
		t.Fatalf("creditoMapa = %v", bruto["creditoMapa"])
	}
	// Desligada, mesmo com expediente gravado, não mostra expediente.
	if err := a.Banco.LigarLocalizacao(t.Context(), e.ID, true); err != nil {
		t.Fatal(err)
	}
	if err := a.Banco.LigarLocalizacao(t.Context(), e.ID, false); err != nil {
		t.Fatal(err)
	}
	r := apitest.LerJSON[respostaLocalizacao](t, a.Pedir(chave, "GET", rotaLocalizacao, nil))
	if r.Ligada || r.Expediente != nil || r.Dentro || r.Muda != nil {
		t.Fatalf("desligada com expediente guardado: %+v", r)
	}
	if st := a.Pedir("", "GET", rotaLocalizacao, nil).StatusCode; st != 401 {
		t.Fatalf("sem chave: %d", st)
	}
}

func TestLocalizacao_LerLigada(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	ctx := t.Context()
	r := apitest.LerJSON[respostaLocalizacao](t, a.Pedir(chave, "GET", rotaLocalizacao, nil))
	if !r.Ligada || r.Expediente == nil || r.Expediente.Fuso != "America/Sao_Paulo" || !r.Dentro || !r.Manda ||
		r.Pausada || r.MostraMapa {
		t.Fatalf("resposta %+v", r)
	}
	if r.Muda == nil || *r.Muda != qua(18, 0, 0).UnixMilli() {
		t.Fatalf("muda = %v; queria %d", r.Muda, qua(18, 0, 0).UnixMilli())
	}
	if err := a.Banco.Pausar(ctx, e.ID, pessoa, "Fulano", a.Relogio.Agora().UnixMilli()); err != nil {
		t.Fatal(err)
	}
	if r = apitest.LerJSON[respostaLocalizacao](t, a.Pedir(chave, "GET", rotaLocalizacao, nil)); !r.Pausada || !r.Manda {
		t.Fatalf("pausada: %+v", r)
	}
	// Fora do expediente: dentro false, e muda é o próximo começo (quinta 08:00).
	a.Relogio.Definir(qua(20, 0, 0))
	r = apitest.LerJSON[respostaLocalizacao](t, a.Pedir(chave, "GET", rotaLocalizacao, nil))
	if r.Dentro || r.Muda == nil || *r.Muda != qua(32, 0, 0).UnixMilli() {
		t.Fatalf("fora: %+v", r)
	}
	// Um PC marcado com "Mostra o mapa" lê mostraMapa true; um computador sem pessoa não tem marca.
	pc := a.Ligar(e.Codigo, "PC-MAPA")
	if err := a.Banco.MarcarMapa(ctx, e.ID, idDoComputador(a, "PC-MAPA"), true); err != nil {
		t.Fatal(err)
	}
	r = apitest.LerJSON[respostaLocalizacao](t, a.Pedir(pc, "GET", rotaLocalizacao, nil))
	if !r.MostraMapa || r.Manda || r.Pausada {
		t.Fatalf("pc do mapa sem pessoa: %+v", r)
	}
}

func TestPosicao_Guarda(t *testing.T) {
	a, e, chave, id, pessoa := motoristaDoCelular(t)
	resp := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk())
	if resp.StatusCode != 204 || resp.ContentLength > 0 {
		t.Fatalf("status %d", resp.StatusCode)
	}
	d, ok := a.Localizacao.Memoria().Dado(e.ID, pessoa)
	agora := a.Relogio.Agora()
	if !ok || d.Posicao == nil || d.Posicao.Lat != -23.5 || d.Posicao.Lon != -46.6 || d.Posicao.Precisao != 12.5 ||
		!d.Posicao.Em.Equal(agora.Add(-2*time.Second)) || !d.Chegou.Equal(agora) || d.Computador != id ||
		d.SemLocalizacao {
		t.Fatalf("dado %+v %+v", d, d.Posicao)
	}
	// Sem localização: guarda o aviso, sem posição, e vale sem os outros campos.
	if st := a.Pedir(chave, "PUT", rotaPosicao, map[string]any{"semLocalizacao": true}).StatusCode; st != 204 {
		t.Fatalf("semLocalizacao: %d", st)
	}
	d, _ = a.Localizacao.Memoria().Dado(e.ID, pessoa)
	if d.Posicao != nil || !d.SemLocalizacao || d.Computador != id {
		t.Fatalf("dado %+v", d)
	}
	// Com semLocalizacao true, o resto é ignorado, até o inválido.
	if st := a.Pedir(chave, "PUT", rotaPosicao, map[string]any{"semLocalizacao": true, "lat": 999}).StatusCode; st != 204 {
		t.Fatalf("semLocalizacao com lixo: %d", st)
	}
	// Com semLocalizacao false, vale como posição.
	if st := a.Pedir(chave, "PUT", rotaPosicao, map[string]any{"semLocalizacao": false}).StatusCode; st != 400 {
		t.Fatalf("semLocalizacao false sem posição: %d", st)
	}
	corpo := posicaoOk()
	corpo["semLocalizacao"] = false
	if st := a.Pedir(chave, "PUT", rotaPosicao, corpo).StatusCode; st != 204 {
		t.Fatalf("semLocalizacao false com posição: %d", st)
	}
	if d, _ = a.Localizacao.Memoria().Dado(e.ID, pessoa); d.Posicao == nil || d.SemLocalizacao {
		t.Fatalf("dado %+v", d)
	}
}

func TestPosicao_OrdemDosErros(t *testing.T) {
	a := apitest.Novo(t)
	ctx := t.Context()
	e := a.Empresa("ACME Comércio Ltda")
	chave, _ := ligarCelular(a, e, "CELULAR-01")
	pc := a.Ligar(e.Codigo, "PC-01")
	a.Entrar(pc, "2002", "Segunda Pessoa")
	ruim := map[string]any{"lat": 91}

	confere := func(nome string, k string, corpo any, status int, erro, campo string) {
		t.Helper()
		resp := a.Pedir(k, "PUT", rotaPosicao, corpo)
		s, er, cp := resp.StatusCode, "", ""
		if s != 204 {
			s, er, cp = erroDe(t, resp)
		}
		if s != status || er != erro || cp != campo {
			t.Fatalf("%s: %d %q %q; queria %d %q %q", nome, s, er, cp, status, erro, campo)
		}
	}
	confere("sem chave", "", posicaoOk(), 401, "chave", "")
	confere("sem pessoa, corpo ruim", chave, ruim, 409, "pessoa", "")
	semPessoa := a.Ligar(e.Codigo, "PC-SEM-PESSOA")
	confere("computador sem pessoa, corpo ruim", semPessoa, ruim, 409, "pessoa", "")
	outro, _ := ligarCelular(a, e, "CELULAR-02")
	for i := 1; i <= 10; i++ {
		confere("celular sem pessoa", outro, ruim, 409, "pessoa", "")
	}
	if s, er, _ := erroDe(t, a.Pedir(outro, "PUT", rotaPosicao, ruim)); s != 429 || er != "limite" {
		t.Fatalf("a 11ª: %d %q; queria 429 limite", s, er)
	}
	pessoa := a.Entrar(chave, "2001", "Motorista Um").ID
	confere("computador, corpo ruim, desligada", pc, ruim, 403, "proibido", "")
	confere("corpo ruim, desligada", chave, ruim, 400, "invalido", "lat")
	confere("desligada, não marcada", chave, posicaoOk(), 409, "desligada", "")
	if err := a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	confere("não marcada", chave, posicaoOk(), 409, "naoManda", "")
	if err := a.Banco.MarcarManda(ctx, e.ID, pessoa, true); err != nil {
		t.Fatal(err)
	}
	if err := a.Banco.Pausar(ctx, e.ID, pessoa, "Fulano", 1); err != nil {
		t.Fatal(err)
	}
	a.Relogio.Definir(qua(18, 0, 1))
	confere("pausada e fora do expediente", chave, posicaoOk(), 409, "pausada", "")
	if err := a.Banco.Retomar(ctx, e.ID, pessoa); err != nil {
		t.Fatal(err)
	}
	confere("fora do expediente", chave, posicaoOk(), 409, "foraDoExpediente", "")
	a.Relogio.Definir(qua(9, 0, 0))
	confere("tudo certo", chave, posicaoOk(), 204, "", "")
}

func TestPosicao_ForaDoExpediente(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	a.Relogio.Definir(qua(17, 59, 59))
	if st := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
		t.Fatalf("17:59:59: %d", st)
	}
	a.Localizacao.Memoria().Apagar(e.ID, pessoa)
	a.Relogio.Definir(qua(18, 0, 0))
	s, er, _ := erroDe(t, a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()))
	if s != 409 || er != "foraDoExpediente" {
		t.Fatalf("18:00:00: %d %s", s, er)
	}
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, pessoa); ok {
		t.Fatal("guardou fora do expediente")
	}
	// Sábado: nenhum turno.
	a.Relogio.Definir(time.Date(2026, 11, 7, 15, 0, 0, 0, time.UTC))
	if s, er, _ = erroDe(t, a.Pedir(chave, "PUT", rotaPosicao, map[string]any{"semLocalizacao": true})); s != 409 ||
		er != "foraDoExpediente" {
		t.Fatalf("sábado: %d %s", s, er)
	}
}

func TestPosicao_Invalida(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	com := func(k string, v any) map[string]any {
		m := posicaoOk()
		if v == nil {
			delete(m, k)
		} else {
			m[k] = v
		}
		return m
	}
	for _, c := range []struct {
		nome  string
		corpo any
		campo string
	}{
		{"lat 90.1", com("lat", 90.1), "lat"},
		{"lat -90.1", com("lat", -90.1), "lat"},
		{"lon -180.1", com("lon", -180.1), "lon"},
		{"lon 180.1", com("lon", 180.1), "lon"},
		{"precisão -1", com("precisao", -1), "precisao"},
		{"precisão 100001", com("precisao", 100001), "precisao"},
		{"idade -1", com("idadeMs", -1), "idadeMs"},
		{"idade 600001", com("idadeMs", 600001), "idadeMs"},
		{"sem lat", com("lat", nil), "lat"},
		{"sem lon", com("lon", nil), "lon"},
		{"sem precisão", com("precisao", nil), "precisao"},
		{"sem idade", com("idadeMs", nil), "idadeMs"},
		{"vazio", map[string]any{}, "lat"},
	} {
		a.Relogio.Avancar(10 * time.Second)
		s, er, cp := erroDe(t, a.Pedir(chave, "PUT", rotaPosicao, c.corpo))
		if s != 400 || er != "invalido" || cp != c.campo {
			t.Errorf("%s: %d %q %q; queria 400 invalido %q", c.nome, s, er, cp, c.campo)
		}
	}
	// Os limites exatos valem. Cada pedido conta nos 10 por minuto: o relógio anda entre eles.
	for _, m := range []map[string]any{
		{"lat": 90, "lon": 180, "precisao": 100000, "idadeMs": 600000},
		{"lat": -90, "lon": -180, "precisao": 0, "idadeMs": 0},
	} {
		a.Relogio.Avancar(10 * time.Second)
		if st := a.Pedir(chave, "PUT", rotaPosicao, m).StatusCode; st != 204 {
			t.Errorf("%v: %d", m, st)
		}
	}
	// Um corpo que não é JSON não diz campo.
	a.Relogio.Avancar(10 * time.Second)
	s, er, cp := erroDe(t, a.Pedir(chave, "PUT", rotaPosicao, "isto não é json"))
	if s != 400 || er != "invalido" || cp != "" {
		t.Errorf("lixo: %d %q %q", s, er, cp)
	}
	a.Localizacao.Memoria().Apagar(e.ID, pessoa)
	a.Relogio.Avancar(10 * time.Second)
	a.Pedir(chave, "PUT", rotaPosicao, com("lat", 91))
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, pessoa); ok {
		t.Fatal("guardou uma posição inválida")
	}
}

func TestPosicao_Limite(t *testing.T) {
	a, _, chave, _, _ := motoristaDoCelular(t)
	for i := 1; i <= 10; i++ {
		if st := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
			t.Fatalf("a %dª: %d", i, st)
		}
	}
	resp := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk())
	j := apitest.LerJSON[struct {
		Erro            string `json:"erro"`
		EsperarSegundos int    `json:"esperarSegundos"`
	}](t, resp)
	if resp.StatusCode != 429 || j.Erro != "limite" || j.EsperarSegundos < 1 {
		t.Fatalf("a 11ª: %d %+v", resp.StatusCode, j)
	}
	// O limite é só da posição: a leitura segue.
	if st := a.Pedir(chave, "GET", rotaLocalizacao, nil).StatusCode; st != 200 {
		t.Fatalf("leitura: %d", st)
	}
	a.Relogio.Avancar(61 * time.Second)
	if st := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
		t.Fatalf("depois do minuto: %d", st)
	}
}

type eventoMotorista struct {
	Tipo      string `json:"tipo"`
	Motorista struct {
		Pessoa struct {
			ID int64 `json:"id"`
		} `json:"pessoa"`
		Posicao *struct {
			Lat float64 `json:"lat"`
		} `json:"posicao"`
		SemLocalizacao bool `json:"semLocalizacao"`
	} `json:"motorista"`
}

func TestPosicao_AvisaOMapa(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	pc := a.Ligar(e.Codigo, "PC-MAPA")
	if err := a.Banco.MarcarMapa(t.Context(), e.ID, idDoComputador(a, "PC-MAPA"), true); err != nil {
		t.Fatal(err)
	}
	mapa := a.Conectar(pc)
	a.Pedir(chave, "PUT", rotaPosicao, posicaoOk())
	ev := apitest.LerEvento[eventoMotorista](t, mapa)
	if ev.Tipo != "motorista" || ev.Motorista.Pessoa.ID != pessoa || ev.Motorista.Posicao == nil ||
		ev.Motorista.Posicao.Lat != -23.5 {
		t.Fatalf("evento %+v", ev)
	}
}

func TestPosicao_TrocaDeContaApaga(t *testing.T) {
	a, e, chave, _, p1 := motoristaDoCelular(t)
	ctx := t.Context()
	p2 := a.Entrar(a.Ligar(e.Codigo, "PC-02"), "2002", "Motorista Dois").ID
	for _, p := range []int64{p2} {
		if err := a.Banco.MarcarManda(ctx, e.ID, p, true); err != nil {
			t.Fatal(err)
		}
	}
	// Outro celular manda a posição da 2002; ela tem de sobreviver à troca do primeiro.
	outra, _ := ligarCelular(a, e, "CELULAR-02")
	a.Entrar(outra, "2002", "Motorista Dois")
	pcMapa := a.Ligar(e.Codigo, "PC-MAPA")
	if err := a.Banco.MarcarMapa(ctx, e.ID, idDoComputador(a, "PC-MAPA"), true); err != nil {
		t.Fatal(err)
	}
	mapa := a.Conectar(pcMapa)

	if st := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
		t.Fatalf("1ª: %d", st)
	}
	if ev := apitest.LerEvento[eventoMotorista](t, mapa); ev.Motorista.Posicao == nil {
		t.Fatalf("evento %+v", ev)
	}
	if st := a.Pedir(outra, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
		t.Fatalf("2ª: %d", st)
	}
	apitest.LerEvento[eventoMotorista](t, mapa)

	// Entrar como a mesma pessoa não apaga nada (nem avisa).
	a.Entrar(chave, "2001", "Motorista Um")
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, p1); !ok {
		t.Fatal("a mesma pessoa perdeu o dado")
	}

	// Entrar como outra pessoa apaga o que o celular mandou, e só isso.
	a.Entrar(chave, "2003", "Motorista Tres")
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, p1); ok {
		t.Fatal("o dado da 2001 ficou")
	}
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, p2); !ok {
		t.Fatal("o dado do outro celular sumiu")
	}
	ev := apitest.LerEvento[eventoMotorista](t, mapa)
	if ev.Tipo != "motorista" || ev.Motorista.Pessoa.ID != p1 || ev.Motorista.Posicao != nil {
		t.Fatalf("evento %+v; queria o motorista 2001 com posicao null", ev)
	}

	// A pessoa nova só manda com a marca.
	a.Relogio.Avancar(61 * time.Second)
	p3 := int64(a.Contar(`SELECT id FROM pessoas WHERE empresa_id = ? AND ramal = '2003'`, e.ID))
	if s, er, _ := erroDe(t, a.Pedir(chave, "PUT", rotaPosicao, posicaoOk())); s != 409 || er != "naoManda" {
		t.Fatalf("2003 sem marca: %d %q; queria 409 naoManda", s, er)
	}
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, p3); ok {
		t.Fatal("a 2003 sem marca ficou na memória")
	}
	if err := a.Banco.MarcarManda(ctx, e.ID, p3, true); err != nil {
		t.Fatal(err)
	}
	if st := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
		t.Fatalf("2003 com marca: %d", st)
	}
	if d, ok := a.Localizacao.Memoria().Dado(e.ID, p3); !ok || d.Computador != idDoComputador(a, "CELULAR-01") {
		t.Fatalf("o dado da 2003: %+v %v", d, ok)
	}
}

// Um computador (não celular) que troca de pessoa não mexe na memória.
func TestPosicao_TrocaNoComputadorNaoApaga(t *testing.T) {
	a, e, _, _, p1 := motoristaDoCelular(t)
	a.Localizacao.Memoria().Guardar(e.ID, p1, localizacao.Dado{SemLocalizacao: true, Computador: 999})
	pc := a.Ligar(e.Codigo, "PC-01")
	a.Entrar(pc, "2005", "Quinta Pessoa")
	a.Entrar(pc, "2006", "Sexta Pessoa")
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, p1); !ok {
		t.Fatal("a troca num computador apagou o dado")
	}
}

func TestComputadores_Tipo(t *testing.T) {
	a := apitest.Novo(t)
	e := a.Empresa("ACME Comércio Ltda")
	ligar := func(corpo map[string]any) *http.Response {
		corpo["codigo"] = e.Codigo
		return a.Pedir("", "POST", "/api/v1/computadores", corpo)
	}
	if st := ligar(map[string]any{"computador": "CEL-1", "tipo": "celular"}).StatusCode; st != 201 {
		t.Fatalf("celular: %d", st)
	}
	if st := ligar(map[string]any{"computador": "PC-1", "tipo": "computador"}).StatusCode; st != 201 {
		t.Fatalf("computador: %d", st)
	}
	if st := ligar(map[string]any{"computador": "PC-2"}).StatusCode; st != 201 {
		t.Fatalf("sem tipo: %d", st)
	}
	if st := ligar(map[string]any{"computador": "PC-3", "tipo": nil}).StatusCode; st != 201 {
		t.Fatalf("tipo null: %d", st)
	}
	for _, ruim := range []any{"tablet", "", "Celular", 7} {
		s, er, cp := erroDe(t, ligar(map[string]any{"computador": "RUIM", "tipo": ruim}))
		if s != 400 || er != "invalido" || (ruim != any(7) && cp != "tipo") {
			t.Errorf("tipo %v: %d %q %q", ruim, s, er, cp)
		}
	}
	for nome, esperado := range map[string]string{"CEL-1": "celular", "PC-1": "computador", "PC-2": "computador",
		"PC-3": "computador"} {
		if n := a.Contar(`SELECT COUNT(*) FROM computadores WHERE nome = ? AND tipo = ?`, nome, esperado); n != 1 {
			t.Errorf("%s não guardou o tipo %q", nome, esperado)
		}
	}
	if n := a.Contar(`SELECT COUNT(*) FROM computadores WHERE nome = 'RUIM'`); n != 0 {
		t.Fatalf("um tipo ruim ligou %d computadores", n)
	}
}

// A empresa vem da chave: o celular de uma empresa não chega ao mapa nem à memória de outra.
func TestPosicao_DuasEmpresas(t *testing.T) {
	a, _, chave, _, _ := motoristaDoCelular(t)
	b := a.Empresa("Beta Transportes Ltda")
	if err := a.Banco.LigarLocalizacao(t.Context(), b.ID, true); err != nil {
		t.Fatal(err)
	}
	pcB := a.Ligar(b.Codigo, "PC-MAPA-B")
	if err := a.Banco.MarcarMapa(t.Context(), b.ID, idDoComputador(a, "PC-MAPA-B"), true); err != nil {
		t.Fatal(err)
	}
	mapaB := a.Conectar(pcB)
	if st := a.Pedir(chave, "PUT", rotaPosicao, posicaoOk()).StatusCode; st != 204 {
		t.Fatalf("status %d", st)
	}
	apitest.SemEvento(t, mapaB, 200*time.Millisecond)
	if n := len(a.Localizacao.Memoria().DaEmpresa(b.ID)); n != 0 {
		t.Fatalf("a empresa B tem %d dados", n)
	}
}

// A posição vale só no expediente: a hora em que ela foi tirada (chegada menos a idade) também tem de estar dentro.
func TestPosicao_ForaDoExpedienteNaHoraDaPosicao(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	seg := func(h, m, s int) time.Time { return time.Date(2026, 11, 2, h+3, m, s, 0, time.UTC) }
	corpo := posicaoOk()
	corpo["idadeMs"] = 60000
	a.Relogio.Definir(seg(8, 0, 30))
	s, er, _ := erroDe(t, a.Pedir(chave, "PUT", rotaPosicao, corpo))
	if s != 409 || er != "foraDoExpediente" {
		t.Fatalf("08:00:30 com 60 s: %d %q", s, er)
	}
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, pessoa); ok {
		t.Fatal("guardou uma posição de antes do expediente")
	}
	a.Relogio.Definir(seg(8, 1, 30))
	if st := a.Pedir(chave, "PUT", rotaPosicao, corpo).StatusCode; st != 204 {
		t.Fatalf("08:01:30 com 60 s: %d", st)
	}
	// Sem localização não tem hora de posição: vale só a chegada.
	a.Relogio.Definir(seg(8, 0, 30))
	if st := a.Pedir(chave, "PUT", rotaPosicao, map[string]any{"semLocalizacao": true}).StatusCode; st != 204 {
		t.Fatalf("semLocalizacao 08:00:30: %d", st)
	}
}

// Os números de uma posição nunca chegam ao banco (e, portanto, à cópia de segurança, que é uma cópia dele), aos
// registros do servidor nem ao corpo de uma resposta de erro.
func TestPosicao_NuncaNoBancoNemNosRegistros(t *testing.T) {
	a, e, chave, _, pessoa := motoristaDoCelular(t)
	log := capturarLog(t) // depois do apitest.Novo, que silencia o log
	const lat, lon, precisao = -23.5505123, -46.6333456, 12.345
	textos := []string{"23.5505", "46.6333", "12.345"}
	posicao := map[string]any{"lat": lat, "lon": lon, "precisao": precisao, "idadeMs": 2000}

	if st := a.Pedir(chave, "PUT", rotaPosicao, posicao).StatusCode; st != http.StatusNoContent {
		t.Fatalf("a posição: status %d", st)
	}
	// Para o teste não passar à toa: a posição está mesmo na memória.
	if d, ok := a.Localizacao.Memoria().Dado(e.ID, pessoa); !ok || d.Posicao == nil || d.Posicao.Lat != lat {
		t.Fatalf("a memória não guardou a posição: %+v", d)
	}
	// Uma recusada: fora do expediente. O corpo do erro não leva os números.
	a.Relogio.Definir(qua(20, 0, 0))
	resp := a.Pedir(chave, "PUT", rotaPosicao, posicao)
	corpo, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if resp.StatusCode != http.StatusConflict || !strings.Contains(string(corpo), "foraDoExpediente") {
		t.Fatalf("a recusada: status %d, corpo %s", resp.StatusCode, corpo)
	}
	for _, s := range textos {
		if strings.Contains(string(corpo), s) {
			t.Fatalf("o corpo do erro tem %s: %s", s, corpo)
		}
	}

	// Os registros: nenhuma linha, em nível nenhum, tem os números.
	for _, linha := range log.todas() {
		for _, s := range textos {
			if strings.Contains(linha, s) {
				t.Fatalf("o registro tem %s: %s", s, linha)
			}
		}
	}

	// O banco: nenhuma coluna de nenhuma tabela é um desses números, como número ou como texto.
	db, err := sql.Open("sqlite", "file:"+a.Caminho+"?_pragma=busy_timeout(5000)")
	if err != nil {
		t.Fatal(err)
	}
	defer db.Close()
	tabelas, err := db.Query(`SELECT name FROM sqlite_master WHERE type = 'table'`)
	if err != nil {
		t.Fatal(err)
	}
	var nomes []string
	for tabelas.Next() {
		var n string
		if err := tabelas.Scan(&n); err != nil {
			t.Fatal(err)
		}
		nomes = append(nomes, n)
	}
	tabelas.Close()
	if len(nomes) == 0 {
		t.Fatal("o banco não tem tabelas")
	}
	for _, n := range nomes {
		linhas, err := db.Query(fmt.Sprintf(`SELECT * FROM "%s"`, n))
		if err != nil {
			t.Fatal(err)
		}
		cols, _ := linhas.Columns()
		for linhas.Next() {
			vals := make([]any, len(cols))
			ptrs := make([]any, len(cols))
			for i := range vals {
				ptrs[i] = &vals[i]
			}
			if err := linhas.Scan(ptrs...); err != nil {
				t.Fatal(err)
			}
			for i, v := range vals {
				switch x := v.(type) {
				case float64:
					for _, n2 := range []float64{lat, lon, precisao} {
						if math.Abs(x-n2) < 1e-9 {
							t.Fatalf("%s.%s tem o número %v", n, cols[i], x)
						}
					}
				case string:
					for _, s := range textos {
						if strings.Contains(x, s) {
							t.Fatalf("%s.%s tem %s: %q", n, cols[i], s, x)
						}
					}
				case []byte:
					for _, s := range textos {
						if strings.Contains(string(x), s) {
							t.Fatalf("%s.%s tem %s", n, cols[i], s)
						}
					}
				}
			}
		}
		linhas.Close()
	}
}
