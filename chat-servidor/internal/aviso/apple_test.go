package aviso

import (
	"bytes"
	"context"
	"encoding/base64"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

// pedidoVisto é um pedido que a Apple falsa recebeu.
type pedidoVisto struct {
	protoMajor int
	caminho    string
	cabecalhos http.Header
	corpo      []byte
}

// resposta é o que a Apple falsa devolve: o status e o motivo (vazio: sem corpo).
type resposta struct {
	status int
	motivo string
}

// appleFalsa é um servidor TLS com HTTP/2 que devolve as respostas da lista, na ordem; depois da última, repete a
// última.
type appleFalsa struct {
	srv       *httptest.Server
	mu        sync.Mutex
	respostas []resposta
	// porAmbiente, quando tem o ambiente do caminho ("producao" ou "teste"), manda no lugar das respostas.
	porAmbiente map[string]resposta
	vistos      []pedidoVisto
	chegou      chan pedidoVisto
}

func novaAppleFalsa(t *testing.T, respostas ...resposta) *appleFalsa {
	t.Helper()
	f := &appleFalsa{respostas: respostas, chegou: make(chan pedidoVisto, 100)}
	f.srv = httptest.NewUnstartedServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		corpo, _ := io.ReadAll(r.Body)
		v := pedidoVisto{protoMajor: r.ProtoMajor, caminho: r.URL.Path, cabecalhos: r.Header.Clone(), corpo: corpo}
		f.mu.Lock()
		n := len(f.vistos)
		f.vistos = append(f.vistos, v)
		resp := resposta{status: 200}
		if len(f.respostas) > 0 {
			resp = f.respostas[min(n, len(f.respostas)-1)]
		}
		if r, ok := f.porAmbiente[strings.Split(strings.TrimPrefix(r.URL.Path, "/"), "/")[0]]; ok {
			resp = r
		}
		f.mu.Unlock()
		if resp.motivo != "" {
			w.Header().Set("Content-Type", "application/json")
			w.WriteHeader(resp.status)
			io.WriteString(w, `{"reason":"`+resp.motivo+`"}`)
		} else {
			w.WriteHeader(resp.status)
		}
		f.chegou <- v
	}))
	f.srv.EnableHTTP2 = true
	f.srv.StartTLS()
	t.Cleanup(f.srv.Close)
	return f
}

// esperar espera o próximo pedido, até 3 s.
func (f *appleFalsa) esperar(t *testing.T) pedidoVisto {
	t.Helper()
	select {
	case v := <-f.chegou:
		return v
	case <-time.After(3 * time.Second):
		t.Fatal("a Apple falsa não recebeu o pedido")
		return pedidoVisto{}
	}
}

// nadaMais confere que nenhum pedido chega em 300 ms.
func (f *appleFalsa) nadaMais(t *testing.T) {
	t.Helper()
	select {
	case v := <-f.chegou:
		t.Fatalf("um pedido a mais: %s", v.caminho)
	case <-time.After(300 * time.Millisecond):
	}
}

type recusados struct {
	mu    sync.Mutex
	lista []string
}

func (r *recusados) anotar(id int64, token string) {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.lista = append(r.lista, strconv.FormatInt(id, 10)+":"+token)
}

func (r *recusados) copia() []string {
	r.mu.Lock()
	defer r.mu.Unlock()
	return append([]string(nil), r.lista...)
}

// montarApple monta a Apple ligada à falsa, com o relógio de teste e sem esperas, e roda o laço até o fim do teste.
func montarApple(t *testing.T, f *appleFalsa, rel *tempo.Teste, rec *recusados, mudar func(*Config)) *Apple {
	t.Helper()
	ch, err := LerChave(p8DeTeste(t), keyIDDeTeste, teamIDDeTeste)
	if err != nil {
		t.Fatal(err)
	}
	c := Config{
		Chave: ch, Cliente: f.srv.Client(), Producao: f.srv.URL + "/producao", Teste: f.srv.URL + "/teste",
		Relogio: rel, Esperas: []time.Duration{0, 0, 0}, AoRecusarToken: rec.anotar,
	}
	if mudar != nil {
		mudar(&c)
	}
	a := NovaApple(c)
	ctx, cancelar := context.WithCancel(context.Background())
	t.Cleanup(cancelar)
	go a.Rodar(ctx)
	return a
}

func relogioDeTeste() *tempo.Teste {
	return tempo.NovoTeste(time.Date(2026, 12, 21, 15, 0, 0, 0, time.UTC))
}

func TestApple_PedidoComOsCabecalhos(t *testing.T) {
	f := novaAppleFalsa(t)
	rel := relogioDeTeste()
	a := montarApple(t, f, rel, &recusados{}, nil)
	e := envioDeTeste(Mensagem)
	if !a.Enfileirar(e) {
		t.Fatal("Enfileirar: false")
	}
	v := f.esperar(t)
	if v.protoMajor != 2 {
		t.Fatalf("o pedido foi em HTTP/%d", v.protoMajor)
	}
	if v.caminho != "/producao/3/device/"+e.Token {
		t.Fatalf("caminho %s", v.caminho)
	}
	h := v.cabecalhos
	if !strings.HasPrefix(h.Get("Authorization"), "bearer ") || h.Get("Apns-Topic") != "br.com.starsonic.phone" ||
		h.Get("Apns-Push-Type") != "alert" || h.Get("Apns-Priority") != "10" ||
		h.Get("Apns-Collapse-Id") != "conversa-7" ||
		h.Get("Apns-Expiration") != strconv.FormatInt(rel.Agora().Add(24*time.Hour).Unix(), 10) {
		t.Fatalf("cabeçalhos %v", h)
	}
	_, corpo, _, _ := partesDoJWT(t, strings.TrimPrefix(h.Get("Authorization"), "bearer "))
	if corpo["iss"] != teamIDDeTeste {
		t.Fatalf("o JWT %v", corpo)
	}
	resto, cifrado := corpoComoMapa(t, v.corpo)
	if resto["mensagem"] != float64(123) {
		t.Fatalf("corpo %v", resto)
	}
	if titulo, texto, err := Decifrar(e.Chave, cifrado); err != nil || titulo != e.Titulo || texto != e.Texto {
		t.Fatalf("cifrado: %q, %q, %v", titulo, texto, err)
	}
}

func TestApple_AmbienteDeTeste(t *testing.T) {
	f := novaAppleFalsa(t)
	a := montarApple(t, f, relogioDeTeste(), &recusados{}, nil)
	e := envioDeTeste(Numero)
	e.Ambiente = "teste"
	a.Enfileirar(e)
	if v := f.esperar(t); !strings.HasPrefix(v.caminho, "/teste/3/device/") {
		t.Fatalf("caminho %s", v.caminho)
	}
}

func TestApple_TokenRecusado(t *testing.T) {
	for _, r := range []resposta{{410, "Unregistered"}, {400, "BadDeviceToken"}, {400, "DeviceTokenNotForTopic"}} {
		t.Run(r.motivo, func(t *testing.T) {
			f := novaAppleFalsa(t, r)
			rec := &recusados{}
			a := montarApple(t, f, relogioDeTeste(), rec, nil)
			e := envioDeTeste(Mensagem)
			a.Enfileirar(e)
			f.esperar(t)
			f.nadaMais(t)
			if got := rec.copia(); len(got) != 1 || got[0] != "12:"+e.Token {
				t.Fatalf("AoRecusarToken: %v", got)
			}
		})
	}
}

func TestApple_TentaDeNovoEDesiste(t *testing.T) {
	t.Run("500, 500 e 200", func(t *testing.T) {
		f := novaAppleFalsa(t, resposta{500, "InternalServerError"}, resposta{500, ""}, resposta{200, ""})
		a := montarApple(t, f, relogioDeTeste(), &recusados{}, nil)
		a.Enfileirar(envioDeTeste(Mensagem))
		for range 3 {
			f.esperar(t)
		}
		f.nadaMais(t)
	})
	t.Run("429 sempre", func(t *testing.T) {
		f := novaAppleFalsa(t, resposta{429, "TooManyRequests"})
		rec := &recusados{}
		a := montarApple(t, f, relogioDeTeste(), rec, nil)
		a.Enfileirar(envioDeTeste(Mensagem))
		for range 4 {
			f.esperar(t)
		}
		f.nadaMais(t)
		if len(rec.copia()) != 0 {
			t.Fatal("o 429 recusou o token")
		}
	})
}

// Uma chave de um ambiente só (as chaves novas da Apple são de Sandbox ou de Production) é recusada no outro: a
// recusa para só o ambiente dela (a revisão final, I2).
func TestApple_ChaveRecusadaSoNoAmbiente(t *testing.T) {
	f := novaAppleFalsa(t)
	f.porAmbiente = map[string]resposta{"teste": {403, "BadEnvironmentKeyInToken"}, "producao": {200, ""}}
	a := montarApple(t, f, relogioDeTeste(), &recusados{}, nil)
	deTeste := envioDeTeste(Mensagem)
	deTeste.Ambiente = "teste"
	a.Enfileirar(deTeste)
	f.esperar(t)
	prazo := time.Now().Add(3 * time.Second)
	for !a.Parada("teste") {
		if time.Now().After(prazo) {
			t.Fatal("o ambiente de teste não parou")
		}
		time.Sleep(10 * time.Millisecond)
	}
	if a.Parada("producao") {
		t.Fatal("a recusa no teste parou a produção")
	}
	if a.Enfileirar(deTeste) {
		t.Fatal("Enfileirar no teste parado: true")
	}
	if !a.Enfileirar(envioDeTeste(Mensagem)) {
		t.Fatal("Enfileirar na produção: false")
	}
	if v := f.esperar(t); !strings.HasPrefix(v.caminho, "/producao/") {
		t.Fatalf("caminho %s", v.caminho)
	}
}

func TestApple_TokenVencido(t *testing.T) {
	f := novaAppleFalsa(t, resposta{403, "ExpiredProviderToken"}, resposta{200, ""})
	a := montarApple(t, f, relogioDeTeste(), &recusados{}, nil)
	a.Enfileirar(envioDeTeste(Mensagem))
	primeiro, segundo := f.esperar(t), f.esperar(t)
	f.nadaMais(t)
	if primeiro.cabecalhos.Get("Authorization") == segundo.cabecalhos.Get("Authorization") {
		t.Fatal("o JWT não foi refeito depois do ExpiredProviderToken")
	}
	if a.Parada("producao") {
		t.Fatal("o ExpiredProviderToken parou a Apple")
	}
}

func TestApple_ChaveRecusadaPara(t *testing.T) {
	f := novaAppleFalsa(t, resposta{403, "InvalidProviderToken"})
	a := montarApple(t, f, relogioDeTeste(), &recusados{}, nil)
	a.Enfileirar(envioDeTeste(Mensagem))
	f.esperar(t)
	prazo := time.Now().Add(3 * time.Second)
	for !a.Parada("producao") {
		if time.Now().After(prazo) {
			t.Fatal("a Apple não parou")
		}
		time.Sleep(10 * time.Millisecond)
	}
	if a.Enfileirar(envioDeTeste(Mensagem)) {
		t.Fatal("Enfileirar com a Apple parada: true")
	}
	f.nadaMais(t)
}

func TestApple_ReusaOJWT(t *testing.T) {
	f := novaAppleFalsa(t)
	rel := relogioDeTeste()
	a := montarApple(t, f, rel, &recusados{}, nil)
	autorizacao := func() string {
		a.Enfileirar(envioDeTeste(Numero))
		return f.esperar(t).cabecalhos.Get("Authorization")
	}
	primeiro := autorizacao()
	rel.Avancar(39 * time.Minute)
	if autorizacao() != primeiro {
		t.Fatal("o JWT mudou antes dos 40 minutos")
	}
	rel.Avancar(2 * time.Minute)
	if autorizacao() == primeiro {
		t.Fatal("o JWT não mudou depois dos 40 minutos")
	}
}

func TestApple_FilaCheiaNaoEspera(t *testing.T) {
	ch, err := LerChave(p8DeTeste(t), keyIDDeTeste, teamIDDeTeste)
	if err != nil {
		t.Fatal(err)
	}
	a := NovaApple(Config{Chave: ch, TamanhoDaFila: 1}) // sem o Rodar: ninguém tira da fila
	comeco := time.Now()
	if !a.Enfileirar(envioDeTeste(Mensagem)) {
		t.Fatal("o primeiro Enfileirar: false")
	}
	if a.Enfileirar(envioDeTeste(Mensagem)) {
		t.Fatal("o segundo Enfileirar, com a fila cheia: true")
	}
	if d := time.Since(comeco); d > 100*time.Millisecond {
		t.Fatalf("o Enfileirar esperou %v", d)
	}
}

// Nenhum caminho põe no log o token, a chave do aviso, o título ou o texto.
func TestApple_LogSemSegredos(t *testing.T) {
	var buf bytes.Buffer
	var mu sync.Mutex
	antes := slog.Default()
	slog.SetDefault(slog.New(slog.NewTextHandler(&escritorTravado{w: &buf, mu: &mu}, nil)))
	t.Cleanup(func() { slog.SetDefault(antes) })

	e := envioDeTeste(Mensagem)
	e.Titulo, e.Texto = "Fulana Secreta", "texto secreto 4471"
	for _, r := range []resposta{{200, ""}, {410, "Unregistered"}, {500, "InternalServerError"},
		{400, "PayloadTooLarge"}, {403, "InvalidProviderToken"}} {
		f := novaAppleFalsa(t, r)
		a := montarApple(t, f, relogioDeTeste(), &recusados{}, nil)
		a.Enfileirar(e)
		f.esperar(t)
		if r.status == 500 {
			for range 3 {
				f.esperar(t)
			}
		}
		f.nadaMais(t)
	}
	// O erro de rede: a mensagem de erro do Go traz o endereço, com o token dentro.
	fechado := novaAppleFalsa(t)
	a := montarApple(t, fechado, relogioDeTeste(), &recusados{}, nil)
	fechado.srv.Close()
	a.Enfileirar(e)
	time.Sleep(500 * time.Millisecond)

	mu.Lock()
	log := buf.String()
	mu.Unlock()
	if log == "" {
		t.Fatal("o log ficou vazio: o teste não viu nada")
	}
	for _, segredo := range []string{e.Token, base64.StdEncoding.EncodeToString(e.Chave), e.Titulo, e.Texto} {
		if strings.Contains(log, segredo) {
			t.Fatalf("o log tem %q:\n%s", segredo, log)
		}
	}
}

type escritorTravado struct {
	w  io.Writer
	mu *sync.Mutex
}

func (e *escritorTravado) Write(p []byte) (int, error) {
	e.mu.Lock()
	defer e.mu.Unlock()
	return e.w.Write(p)
}
