package localizacao_test

import (
	"context"
	"encoding/json"
	"sync/atomic"
	"testing"
	"time"

	"github.com/coder/websocket"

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
	c := a.Conectar(chave)
	s := a.Localizacao
	em := seg(10, 0, 0)
	s.Memoria().Guardar(e.ID, pessoa.ID, posicao(em))

	dentro, err := s.Motoristas(ctx, e.ID, em)
	if err != nil || len(dentro) != 1 {
		t.Fatalf("Motoristas = %+v, %v", dentro, err)
	}
	m := dentro[0]
	if m.Pessoa.Ramal != "2001" || m.Posicao == nil || m.Posicao.Em != em.UnixMilli() || m.Pausa != nil {
		t.Fatalf("motorista = %+v", m)
	}
	fora, _ := s.Motoristas(ctx, e.ID, seg(19, 0, 0))
	if fora[0].Posicao != nil {
		t.Fatal("fora do expediente a posição devia sair null")
	}
	// Pausada, o motorista sai com a pausa e sem posição, mesmo que a memória ainda tenha.
	if err := a.Banco.Pausar(ctx, e.ID, pessoa.ID, "Admin", 1700000000000); err != nil {
		t.Fatal(err)
	}
	dentro, _ = s.Motoristas(ctx, e.ID, em)
	if m = dentro[0]; m.Posicao != nil || m.SemLocalizacao || m.Pausa == nil || m.Pausa.Por != "Admin" ||
		m.Pausa.Em != 1700000000000 {
		t.Fatalf("pausada: motorista = %+v", m)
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
	if mot.Pessoa["nome"] != "Motorista Um" || mot.Posicao != nil || mot.Pausa["por"] != "Admin" {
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

// motoristaComMapa monta uma empresa ligada, um PC com o mapa (conectado), e a pessoa 2001 marcada, que age num
// celular. Devolve a conexão do mapa, o celular e a pessoa.
func motoristaComMapa(t *testing.T) (a *apitest.Ambiente, e banco.Empresa, mapa *websocket.Conn, cel, pessoa int64) {
	t.Helper()
	a = apitest.Novo(t)
	ctx := t.Context()
	e = a.Empresa("ACME Comércio Ltda")
	if err := a.Banco.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	_, chaveMapa := pc(a, e, "PC-MAPA", true)
	mapa = a.Conectar(chaveMapa)
	resp := a.Pedir("", "POST", "/api/v1/computadores",
		map[string]string{"codigo": e.Codigo, "computador": "CELULAR-01", "tipo": "celular"})
	chave := apitest.LerJSON[struct {
		Chave string `json:"chave"`
	}](t, resp).Chave
	cel = int64(a.Contar(`SELECT id FROM computadores WHERE nome = 'CELULAR-01'`))
	pessoa = a.Entrar(chave, "2001", "Motorista Um").ID
	if err := a.Banco.MarcarManda(ctx, e.ID, pessoa, true); err != nil {
		t.Fatal(err)
	}
	a.Relogio.Definir(seg(10, 0, 0))
	return a, e, mapa, cel, pessoa
}

type eventoMotorista struct {
	Tipo      string `json:"tipo"`
	Motorista struct {
		Pessoa struct {
			ID int64 `json:"id"`
		} `json:"pessoa"`
		Posicao        *struct{} `json:"posicao"`
		SemLocalizacao bool      `json:"semLocalizacao"`
		Pausa          *struct {
			Por string `json:"por"`
		} `json:"pausa"`
	} `json:"motorista"`
}

func guardaDe(a *apitest.Ambiente, e banco.Empresa, pessoa, cel int64) {
	d := posicao(seg(10, 0, 0))
	d.Computador = cel
	a.Localizacao.Memoria().Guardar(e.ID, pessoa, d)
}

func TestServico_AvisarMotoristaComContextoCancelado(t *testing.T) {
	a, e, mapa, cel, pessoa := motoristaComMapa(t)
	guardaDe(a, e, pessoa, cel)
	ctx, cancelar := context.WithCancel(t.Context())
	cancelar() // o celular foi embora depois de a memória mudar
	a.Localizacao.AvisarMotorista(ctx, e.ID, pessoa)
	ev := apitest.LerEvento[eventoMotorista](t, mapa)
	if ev.Tipo != "motorista" || ev.Motorista.Pessoa.ID != pessoa || ev.Motorista.Posicao == nil {
		t.Fatalf("evento = %+v", ev)
	}
}

// Conferir com um retrato velho do celular: a troca de conta, a pausa e a marca tirada que chegam entre a leitura do
// pedido e a gravação na memória.
func TestServico_ConferirTrocaDeConta(t *testing.T) {
	a, e, mapa, cel, p1 := motoristaComMapa(t)
	ctx := t.Context()
	s := a.Localizacao
	// O celular passou a agir como a 2002 (o POST /pessoas/eu), e o pedido da 2001 guarda mesmo assim.
	if _, _, err := a.Banco.EntrarComoPessoa(ctx, cel, e.ID, "2002", "Motorista Dois"); err != nil {
		t.Fatal(err)
	}
	guardaDe(a, e, p1, cel)
	s.Conferir(ctx, e.ID, cel, p1)
	if _, ok := s.Memoria().Dado(e.ID, p1); ok {
		t.Fatal("o dado da 2001, mandado por um celular que já é da 2002, ficou")
	}
	ev := apitest.LerEvento[eventoMotorista](t, mapa)
	if ev.Tipo != "motorista" || ev.Motorista.Pessoa.ID != p1 || ev.Motorista.Posicao != nil {
		t.Fatalf("evento = %+v; queria a 2001 com posicao null", ev)
	}
	// Um dado da 2001 que outro celular mandou não é apagado.
	guardaDe(a, e, p1, cel+1000)
	s.Conferir(ctx, e.ID, cel, p1)
	if d, ok := s.Memoria().Dado(e.ID, p1); !ok || d.Computador != cel+1000 {
		t.Fatalf("o dado de outro celular sumiu: %+v %v", d, ok)
	}
}

func TestServico_ConferirPausaEMarcaTirada(t *testing.T) {
	a, e, mapa, cel, p1 := motoristaComMapa(t)
	ctx := t.Context()
	s := a.Localizacao
	guardaDe(a, e, p1, cel)
	if err := a.Banco.Pausar(ctx, e.ID, p1, "Admin", 1700000000000); err != nil {
		t.Fatal(err)
	}
	s.Conferir(ctx, e.ID, cel, p1)
	if _, ok := s.Memoria().Dado(e.ID, p1); ok {
		t.Fatal("o dado de uma motorista pausada ficou")
	}
	ev := apitest.LerEvento[eventoMotorista](t, mapa)
	if ev.Tipo != "motorista" || ev.Motorista.Posicao != nil || ev.Motorista.Pausa == nil ||
		ev.Motorista.Pausa.Por != "Admin" {
		t.Fatalf("evento = %+v; queria posicao null e a pausa", ev)
	}

	// A marca tirada: o dado sai e nenhum evento motorista vai (quem tirou a marca manda o motoristaSaiu).
	mapa = a.Conectar(mustChave(t, a, e))
	guardaDe(a, e, p1, cel)
	if err := a.Banco.MarcarManda(ctx, e.ID, p1, false); err != nil {
		t.Fatal(err)
	}
	s.Conferir(ctx, e.ID, cel, p1)
	if _, ok := s.Memoria().Dado(e.ID, p1); ok {
		t.Fatal("o dado de quem perdeu a marca ficou")
	}
	apitest.SemEvento(t, mapa, 100*time.Millisecond)
}

// mustChave liga outro PC com o mapa e devolve a chave dele.
func mustChave(t *testing.T, a *apitest.Ambiente, e banco.Empresa) string {
	t.Helper()
	_, chave := pc(a, e, "PC-MAPA-2", true)
	return chave
}

func TestServico_ConferirPessoaQueSaiu(t *testing.T) {
	a, e, _, cel, p1 := motoristaComMapa(t)
	ctx := t.Context()
	guardaDe(a, e, p1, cel)
	a.Exec(`UPDATE pessoas SET saiu_em = 1 WHERE id = ?`, p1)
	a.Localizacao.Conferir(ctx, e.ID, cel, p1)
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, p1); ok {
		t.Fatal("o dado de quem saiu ficou")
	}
}

func TestServico_ConferirDeixaOQueVale(t *testing.T) {
	a, e, mapa, cel, p1 := motoristaComMapa(t)
	guardaDe(a, e, p1, cel)
	a.Localizacao.Conferir(t.Context(), e.ID, cel, p1)
	if _, ok := a.Localizacao.Memoria().Dado(e.ID, p1); !ok {
		t.Fatal("o dado que vale foi apagado")
	}
	ev := apitest.LerEvento[eventoMotorista](t, mapa)
	if ev.Tipo != "motorista" || ev.Motorista.Posicao == nil {
		t.Fatalf("evento = %+v", ev)
	}
}

// Dois avisos do mesmo motorista chegam ao mapa na ordem em que o estado foi lido: o aviso de um PUT que leu o estado
// antes da pausa não chega depois do aviso da pausa. O último aviso na fila leva sempre o estado mais novo.
func TestServico_AvisosNaOrdemDoEstado(t *testing.T) {
	a, e, mapa, cel, pessoa := motoristaComMapa(t)
	ctx := t.Context()
	s := a.Localizacao
	guardaDe(a, e, pessoa, cel)
	pausou := make(chan struct{})
	var vez atomic.Int32
	s.DepoisDeLer(func() {
		if vez.Add(1) != 1 {
			return
		}
		// A pausa chega entre a leitura deste aviso e a entrega dele ao hub.
		if err := a.Banco.Pausar(ctx, e.ID, pessoa, "Admin", 1700000000000); err != nil {
			t.Error(err)
		}
		go func() {
			defer close(pausou)
			s.ApagarPessoa(ctx, e.ID, pessoa)
		}()
		select {
		case <-pausou: // sem a trava, o aviso da pausa já está na fila
		case <-time.After(300 * time.Millisecond): // com ela, o aviso da pausa espera este sair
		}
	})
	s.AvisarMotorista(ctx, e.ID, pessoa) // o aviso do PUT, com o estado de antes da pausa
	<-pausou
	primeiro := apitest.LerEvento[eventoMotorista](t, mapa)
	ultimo := apitest.LerEvento[eventoMotorista](t, mapa)
	if primeiro.Motorista.Pausa != nil || primeiro.Motorista.Posicao == nil {
		t.Fatalf("o primeiro aviso = %+v; queria o do PUT, de antes da pausa", primeiro)
	}
	if ultimo.Motorista.Pausa == nil || ultimo.Motorista.Pausa.Por != "Admin" || ultimo.Motorista.Posicao != nil {
		t.Fatalf("o último aviso = %+v; queria o da pausa, sem posição", ultimo)
	}
}

func TestServico_MotoristasNaoDaPosicaoDePausada(t *testing.T) {
	a, e, _, cel, p1 := motoristaComMapa(t)
	ctx := t.Context()
	a.Localizacao.Memoria().Guardar(e.ID, p1, localizacao.Dado{SemLocalizacao: true, Computador: cel,
		Posicao: &localizacao.Posicao{Lat: 1, Lon: 2, Em: seg(10, 0, 0)}})
	if err := a.Banco.Pausar(ctx, e.ID, p1, "Admin", 1); err != nil {
		t.Fatal(err)
	}
	lista, err := a.Localizacao.Motoristas(ctx, e.ID, seg(10, 0, 0))
	if err != nil || len(lista) != 1 {
		t.Fatalf("%+v %v", lista, err)
	}
	if lista[0].Posicao != nil || lista[0].SemLocalizacao || lista[0].Pausa == nil {
		t.Fatalf("motorista pausada = %+v", lista[0])
	}
}
