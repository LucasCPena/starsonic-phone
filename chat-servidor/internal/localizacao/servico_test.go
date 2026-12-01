package localizacao_test

import (
	"encoding/json"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/expediente"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/localizacao"
)

type evento struct {
	Tipo   string `json:"tipo"`
	Pessoa int64  `json:"pessoa"`
}

// seg é uma segunda-feira (2026-11-02) no horário de Brasília, em UTC-3.
func seg(h, m, s int) time.Time {
	return time.Date(2026, 11, 2, h+3, m, s, 0, time.UTC)
}

// pc liga um computador na empresa; com mapa, ele leva a marca "Mostra o mapa". Devolve a conexão do WebSocket.
func pc(a *apitest.Ambiente, e banco.Empresa, nome string, mapa bool) (id int64, chave string) {
	a.T.Helper()
	chave = a.Ligar(e.Codigo, nome)
	id = int64(a.Contar(`SELECT id FROM computadores WHERE empresa_id = ? AND nome = ?`, e.ID, nome))
	if mapa {
		if err := a.Banco.MarcarMapa(a.T.Context(), e.ID, id, true); err != nil {
			a.T.Fatal(err)
		}
	}
	return id, chave
}

func posicao(em time.Time) localizacao.Dado {
	return localizacao.Dado{Posicao: &localizacao.Posicao{Lat: -23.5, Lon: -46.6, Precisao: 10, Em: em}, Chegou: em}
}

func TestServico_FimDoExpedienteApaga(t *testing.T) {
	a := apitest.Novo(t)
	ctx := t.Context()
	e := a.Empresa("ACME Comércio Ltda")
	if err := a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	_, chaveMapa := pc(a, e, "PC-MAPA", true)
	_, chaveSem := pc(a, e, "PC-SEM", false)
	comMapa, sem := a.Conectar(chaveMapa), a.Conectar(chaveSem)

	s := a.Localizacao
	s.Varrer(ctx, seg(17, 59, 50))
	s.Memoria().Guardar(e.ID, 7, posicao(seg(17, 59, 0)))
	apitest.SemEvento(t, comMapa, 50*time.Millisecond)
	comMapa = a.Conectar(chaveMapa) // SemEvento fecha a conexão

	s.Varrer(ctx, seg(18, 0, 5))
	if n := len(s.Memoria().DaEmpresa(e.ID)); n != 0 {
		t.Fatalf("a memória tem %d posições depois do fim do expediente", n)
	}
	if ev := apitest.LerEvento[evento](t, comMapa); ev.Tipo != "localizacao" {
		t.Fatalf("evento = %+v, queria localizacao", ev)
	}
	apitest.SemEvento(t, sem, 100*time.Millisecond)

	// Sem troca, nada de aviso.
	comMapa = a.Conectar(chaveMapa)
	s.Varrer(ctx, seg(18, 0, 20))
	apitest.SemEvento(t, comMapa, 100*time.Millisecond)
}

func TestServico_ComecoDoExpedienteAvisa(t *testing.T) {
	a := apitest.Novo(t)
	ctx := t.Context()
	e := a.Empresa("ACME Comércio Ltda")
	if err := a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	_, chave := pc(a, e, "PC-MAPA", true)
	c := a.Conectar(chave)

	s := a.Localizacao
	s.Varrer(ctx, seg(7, 59, 55)) // a primeira só anota
	s.Varrer(ctx, seg(8, 0, 5))
	if ev := apitest.LerEvento[evento](t, c); ev.Tipo != "localizacao" {
		t.Fatalf("evento = %+v, queria localizacao", ev)
	}
	s.Varrer(ctx, seg(8, 0, 20))
	apitest.SemEvento(t, c, 100*time.Millisecond) // um só, na troca
}

func TestServico_DesligadaApaga(t *testing.T) {
	a := apitest.Novo(t)
	ctx := t.Context()
	e := a.Empresa("ACME Comércio Ltda")
	if err := a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	_, chave := pc(a, e, "PC-MAPA", true)
	c := a.Conectar(chave)

	s := a.Localizacao
	s.Memoria().Guardar(e.ID, 7, posicao(seg(10, 0, 0)))
	if err := a.Banco.LigarLocalizacao(ctx, e.ID, false); err != nil {
		t.Fatal(err)
	}
	s.Varrer(ctx, seg(10, 0, 5))
	if n := len(s.Memoria().DaEmpresa(e.ID)); n != 0 {
		t.Fatalf("a memória tem %d posições de uma empresa desligada", n)
	}
	if ev := apitest.LerEvento[evento](t, c); ev.Tipo != "localizacao" {
		t.Fatalf("evento = %+v, queria localizacao", ev)
	}
}

func TestServico_PessoaSaiuSoParaAEmpresa(t *testing.T) {
	a := apitest.Novo(t)
	ctx := t.Context()
	e1, e2 := a.Empresa("ACME Comércio Ltda"), a.Empresa("Beta Transportes Ltda")
	_, chave1 := pc(a, e1, "PC-1", true)
	_, chave2 := pc(a, e2, "PC-2", true)
	c1, c2 := a.Conectar(chave1), a.Conectar(chave2)

	s := a.Localizacao
	s.Memoria().Guardar(e1.ID, 7, posicao(seg(10, 0, 0)))
	s.PessoaSaiu(ctx, e1.ID, 7)
	if ev := apitest.LerEvento[evento](t, c1); ev.Tipo != "motoristaSaiu" || ev.Pessoa != 7 {
		t.Fatalf("evento = %+v, queria motoristaSaiu da pessoa 7", ev)
	}
	if _, ok := s.Memoria().Dado(e1.ID, 7); ok {
		t.Fatal("a posição da pessoa que saiu continua na memória")
	}
	apitest.SemEvento(t, c2, 100*time.Millisecond)
}

func TestServico_MotoristasEMotoristaAvisado(t *testing.T) {
	a := apitest.Novo(t)
	ctx := t.Context()
	e := a.Empresa("ACME Comércio Ltda")
	if err := a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	_, chave := pc(a, e, "PC-MAPA", true)
	pessoa := a.Entrar(chave, "2001", "Motorista Um")
	if err := a.Banco.MarcarManda(ctx, e.ID, pessoa.ID, true); err != nil {
		t.Fatal(err)
	}
	if err := a.Banco.Pausar(ctx, e.ID, pessoa.ID, "Admin", 1700000000000); err != nil {
		t.Fatal(err)
	}
	c := a.Conectar(chave)
	s := a.Localizacao
	em := seg(10, 0, 0)
	s.Memoria().Guardar(e.ID, pessoa.ID, posicao(em))

	dentro, err := s.Motoristas(ctx, e.ID, em)
	if err != nil || len(dentro) != 1 {
		t.Fatalf("Motoristas = %+v, %v", dentro, err)
	}
	m := dentro[0]
	if m.Pessoa.Ramal != "2001" || m.Posicao == nil || m.Posicao.Em != em.UnixMilli() ||
		m.Pausa == nil || m.Pausa.Por != "Admin" || m.Pausa.Em != 1700000000000 {
		t.Fatalf("motorista = %+v", m)
	}
	fora, _ := s.Motoristas(ctx, e.ID, seg(19, 0, 0))
	if fora[0].Posicao != nil {
		t.Fatal("fora do expediente a posição devia sair null")
	}

	a.Relogio.Definir(em)
	s.AvisarMotorista(ctx, e.ID, pessoa.ID)
	ev := apitest.LerEvento[map[string]json.RawMessage](t, c)
	var tipo string
	json.Unmarshal(ev["tipo"], &tipo)
	if tipo != "motorista" || len(ev["motorista"]) == 0 {
		t.Fatalf("evento = %s", ev)
	}
	var mot struct {
		Pessoa  map[string]any `json:"pessoa"`
		Posicao map[string]any `json:"posicao"`
		Pausa   map[string]any `json:"pausa"`
	}
	json.Unmarshal(ev["motorista"], &mot)
	if mot.Pessoa["nome"] != "Motorista Um" || mot.Posicao["lat"] != -23.5 || mot.Pausa["por"] != "Admin" {
		t.Fatalf("motorista no fio = %s", ev["motorista"])
	}
}

func TestServico_ForaDoExpedienteApagaOQueChegouDepois(t *testing.T) {
	a := apitest.Novo(t)
	ctx := t.Context()
	e := a.Empresa("ACME Comércio Ltda")
	if err := a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	_, chave := pc(a, e, "PC-MAPA", true)
	c := a.Conectar(chave)

	s := a.Localizacao
	s.Varrer(ctx, seg(18, 0, 5)) // a primeira varredura já vê "fora" e não tem o que apagar: nada de aviso
	s.Memoria().Guardar(e.ID, 7, posicao(seg(17, 59, 55)))
	s.Varrer(ctx, seg(18, 0, 20))
	if n := len(s.Memoria().DaEmpresa(e.ID)); n != 0 {
		t.Fatalf("a memória tem %d posições que chegaram depois da varredura", n)
	}
	if ev := apitest.LerEvento[evento](t, c); ev.Tipo != "localizacao" {
		t.Fatalf("evento = %+v, queria localizacao", ev)
	}
	s.Varrer(ctx, seg(18, 0, 35))
	apitest.SemEvento(t, c, 100*time.Millisecond)
}

func TestDentro(t *testing.T) {
	padrao := expediente.Padrao()
	ligada := banco.Empresa{Localizacao: true, Expediente: &padrao}
	if d, m := localizacao.Dentro(ligada, seg(10, 0, 0)); !d || !m.Equal(seg(18, 0, 0)) {
		t.Fatalf("ligada, seg 10:00: %v %v", d, m)
	}
	if d, m := localizacao.Dentro(ligada, seg(19, 0, 0)); d || m.IsZero() {
		t.Fatalf("ligada, seg 19:00: %v %v", d, m)
	}
	for nome, e := range map[string]banco.Empresa{
		"desligada":      {Localizacao: false, Expediente: &padrao},
		"sem expediente": {Localizacao: true},
	} {
		if d, m := localizacao.Dentro(e, seg(10, 0, 0)); d || !m.IsZero() {
			t.Fatalf("%s: %v %v; queria false e zero", nome, d, m)
		}
	}
}
