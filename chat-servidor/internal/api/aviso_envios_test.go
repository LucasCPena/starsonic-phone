package api_test

import (
	"bytes"
	"fmt"
	"log/slog"
	"net/http"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/apitest"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/aviso"
)

// avisosFalsos faz o papel da Apple: guarda os envios num canal. Com o travar, o Enfileirar espera o teste soltar.
// Com o recusar, o Enfileirar recusa tudo; com o parada, ele diz que os dois ambientes pararam.
type avisosFalsos struct {
	ch      chan aviso.Envio
	travar  chan struct{}
	recusar bool
	parada  bool
}

func (f *avisosFalsos) Parada(string) bool { return f.parada }

func novosAvisosFalsos() *avisosFalsos { return &avisosFalsos{ch: make(chan aviso.Envio, 100)} }

func (f *avisosFalsos) Enfileirar(e aviso.Envio) bool {
	if f.travar != nil {
		<-f.travar
	}
	f.ch <- e
	return !f.recusar
}

func esperarEnvio(t *testing.T, f *avisosFalsos) aviso.Envio {
	t.Helper()
	select {
	case e := <-f.ch:
		return e
	case <-time.After(2 * time.Second):
		t.Fatal("nenhum envio chegou")
		return aviso.Envio{}
	}
}

func semEnvio(t *testing.T, f *avisosFalsos) {
	t.Helper()
	select {
	case e := <-f.ch:
		t.Fatalf("um envio que não devia: %+v", e)
	case <-time.After(300 * time.Millisecond):
	}
}

const tokenDaBia = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

// cenaDoAviso: a Ana no PC dela, a Bia no PC e no celular dela, e a Carla no PC dela, todas da ACME.
type cenaDoAviso struct {
	a                     *apitest.Ambiente
	f                     *avisosFalsos
	codigo                string
	kAna, kBiaPC, kBiaCel string
	kCarla                string
	ana, bia, carla       apitest.Pessoa
	celDaBia              int64
}

func novaCenaDoAviso(t *testing.T, f *avisosFalsos) *cenaDoAviso {
	t.Helper()
	a := apitest.Novo(t, apitest.ComAviso(f))
	e := a.Empresa("ACME Comércio Ltda")
	c := &cenaDoAviso{a: a, f: f, codigo: e.Codigo}
	c.kAna = a.Ligar(e.Codigo, "PC-ANA")
	c.ana = a.Entrar(c.kAna, "2003", "Ana")
	c.kBiaPC = a.Ligar(e.Codigo, "PC-BIA")
	c.bia = a.Entrar(c.kBiaPC, "2004", "Beatriz")
	c.kBiaCel, c.celDaBia = ligarCelular(a, e, "CEL-BIA")
	a.Entrar(c.kBiaCel, "2004", "Beatriz")
	c.kCarla = a.Ligar(e.Codigo, "PC-CARLA")
	c.carla = a.Entrar(c.kCarla, "2005", "Carla")
	return c
}

// registrarBia registra o celular da Bia para o aviso.
func (c *cenaDoAviso) registrarBia(t *testing.T, naoPerturbe bool) {
	t.Helper()
	resp := c.a.Pedir(c.kBiaCel, "PUT", rotaDoAviso, corpoDoAviso(tokenDaBia, "producao", chaveDoAvisoB64(32), naoPerturbe))
	if resp.StatusCode != http.StatusNoContent {
		t.Fatalf("registrar: %d", resp.StatusCode)
	}
}

func (c *cenaDoAviso) dupla(t *testing.T, chave string, com int64) int64 {
	t.Helper()
	resp := c.a.Pedir(chave, "POST", "/api/v1/conversas", map[string]any{"tipo": "dupla", "com": com})
	if resp.StatusCode != http.StatusCreated && resp.StatusCode != http.StatusOK {
		t.Fatalf("dupla: %d", resp.StatusCode)
	}
	return apitest.LerJSON[struct{ Conversa conversaResp }](t, resp).Conversa.ID
}

func (c *cenaDoAviso) grupo(t *testing.T, chave, nome string, pessoas ...int64) int64 {
	t.Helper()
	resp := c.a.Pedir(chave, "POST", "/api/v1/conversas", map[string]any{"tipo": "grupo", "nome": nome, "pessoas": pessoas})
	if resp.StatusCode != http.StatusCreated {
		t.Fatalf("grupo: %d", resp.StatusCode)
	}
	return apitest.LerJSON[struct{ Conversa conversaResp }](t, resp).Conversa.ID
}

var idLocais sync.Map

// mandar manda a mensagem e devolve o id dela; o corpo é {"texto"} ou {"arquivo"}.
func (c *cenaDoAviso) mandar(t *testing.T, chave string, conversa int64, corpo map[string]any) int64 {
	t.Helper()
	n, _ := idLocais.LoadOrStore(t.Name(), new(int))
	p := n.(*int)
	*p++
	corpo["idLocal"] = fmt.Sprintf("local-%d", *p)
	resp := c.a.Pedir(chave, "POST", fmt.Sprintf("/api/v1/conversas/%d/mensagens", conversa), corpo)
	if resp.StatusCode != http.StatusCreated {
		t.Fatalf("mandar: %d", resp.StatusCode)
	}
	return apitest.LerJSON[struct {
		Mensagem struct {
			ID int64 `json:"id"`
		} `json:"mensagem"`
	}](t, resp).Mensagem.ID
}

func (c *cenaDoAviso) texto(t *testing.T, chave string, conversa int64, s string) int64 {
	t.Helper()
	return c.mandar(t, chave, conversa, map[string]any{"texto": s})
}

func TestEnvio_MensagemNaDupla(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, false)
	conv := c.dupla(t, c.kAna, c.bia.ID)
	id := c.texto(t, c.kAna, conv, "Oi")
	e := esperarEnvio(t, c.f)
	if e.Tipo != aviso.Mensagem || e.ComputadorID != c.celDaBia || e.Conversa != conv || e.Mensagem != id ||
		e.Titulo != "Ana" || e.Texto != "Oi" || e.Numero != 1 || e.Token != tokenDaBia || e.Ambiente != "producao" ||
		!bytes.Equal(e.Chave, mustB64(t, chaveDoAvisoB64(32))) {
		t.Fatalf("envio %+v", e)
	}
	semEnvio(t, c.f)
}

func TestEnvio_QuemEscreveuNaoRecebe(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, false)
	conv := c.dupla(t, c.kBiaCel, c.ana.ID)
	c.texto(t, c.kBiaCel, conv, "Oi, Ana")
	semEnvio(t, c.f)
}

func TestEnvio_MensagemNoGrupo(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, false)
	g := c.grupo(t, c.kAna, "Comercial", c.bia.ID)
	c.texto(t, c.kAna, g, "Reunião às 15h")
	if e := esperarEnvio(t, c.f); e.Titulo != "Ana no Comercial" || e.Texto != "Reunião às 15h" {
		t.Fatalf("envio %+v", e)
	}
}

func TestEnvio_ArquivoFoto(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, false)
	conv := c.dupla(t, c.kAna, c.bia.ID)
	foto := c.a.Enviar(c.kAna, "foto.png", "image/png", []byte("x"))
	c.mandar(t, c.kAna, conv, map[string]any{"arquivo": foto.ID})
	if e := esperarEnvio(t, c.f); e.Tipo != aviso.Mensagem || e.Texto != "Foto" {
		t.Fatalf("envio %+v", e)
	}
}

func TestEnvio_AvisoDeGrupoNaoAvisa(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, false)
	g := c.grupo(t, c.kAna, "Comercial", c.carla.ID)
	if resp := c.a.Pedir(c.kAna, "POST", fmt.Sprintf("/api/v1/conversas/%d/membros", g),
		map[string]any{"pessoas": []int64{c.bia.ID}}); resp.StatusCode != http.StatusOK && resp.StatusCode != http.StatusNoContent {
		t.Fatalf("pôr a Bia: %d", resp.StatusCode)
	}
	semEnvio(t, c.f)
}

func TestEnvio_NaoPerturbe(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, true)
	conv := c.dupla(t, c.kAna, c.bia.ID)
	c.texto(t, c.kAna, conv, "Oi")
	if e := esperarEnvio(t, c.f); e.Tipo != aviso.Numero || e.Numero != 1 || e.Titulo != "" || e.Texto != "" {
		t.Fatalf("envio %+v", e)
	}
}

func TestEnvio_SemRegistro(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	conv := c.dupla(t, c.kAna, c.bia.ID)
	c.texto(t, c.kAna, conv, "Oi")
	semEnvio(t, c.f)
}

func TestEnvio_CelularDeOutraPessoaAgora(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, false)
	c.a.Entrar(c.kBiaCel, "2006", "Daniela") // o celular passa à Daniela
	conv := c.dupla(t, c.kAna, c.bia.ID)
	c.texto(t, c.kAna, conv, "Oi, Bia")
	semEnvio(t, c.f)
}

func TestEnvio_Lido(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, false)
	conv := c.dupla(t, c.kAna, c.bia.ID)
	id := c.texto(t, c.kAna, conv, "Oi")
	esperarEnvio(t, c.f)
	if resp := c.a.Pedir(c.kBiaPC, "POST", fmt.Sprintf("/api/v1/conversas/%d/lida", conv), map[string]any{"ate": id}); resp.StatusCode != http.StatusNoContent {
		t.Fatalf("lida: %d", resp.StatusCode)
	}
	if e := esperarEnvio(t, c.f); e.Tipo != aviso.Numero || e.Numero != 0 || e.ComputadorID != c.celDaBia {
		t.Fatalf("envio %+v", e)
	}
}

func TestEnvio_LidoNoProprioCelular(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, false)
	conv := c.dupla(t, c.kAna, c.bia.ID)
	id := c.texto(t, c.kAna, conv, "Oi")
	esperarEnvio(t, c.f)
	if resp := c.a.Pedir(c.kBiaCel, "POST", fmt.Sprintf("/api/v1/conversas/%d/lida", conv), map[string]any{"ate": id}); resp.StatusCode != http.StatusNoContent {
		t.Fatalf("lida: %d", resp.StatusCode)
	}
	semEnvio(t, c.f)
}

func TestEnvio_ComputadorNovo(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, false)
	c.a.Entrar(c.a.Ligar(c.codigo, "RECEPCAO-02"), "2004", "Beatriz")
	e := esperarEnvio(t, c.f)
	if e.Tipo != aviso.ComputadorNovo || e.ComputadorID != c.celDaBia || e.Titulo != "Chat" ||
		e.Texto != "Seu chat entrou em outro computador: RECEPCAO-02" {
		t.Fatalf("envio %+v", e)
	}
	semEnvio(t, c.f)
}

func TestEnvio_ComputadorNovoNoNaoPerturbe(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, true)
	c.a.Entrar(c.a.Ligar(c.codigo, "RECEPCAO-02"), "2004", "Beatriz")
	semEnvio(t, c.f)
}

func TestEnvio_NaOrdem(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	c.registrarBia(t, false)
	conv := c.dupla(t, c.kAna, c.bia.ID)
	c.texto(t, c.kAna, conv, "um")
	c.texto(t, c.kAna, conv, "dois")
	if a, b := esperarEnvio(t, c.f), esperarEnvio(t, c.f); a.Texto != "um" || b.Texto != "dois" || b.Numero != 2 {
		t.Fatalf("envios %q (%d) e %q (%d)", a.Texto, a.Numero, b.Texto, b.Numero)
	}
}

// O aviso não segura o pedido: com o Enfileirar travado, a mensagem responde mesmo assim.
func TestEnvio_NaoSegura(t *testing.T) {
	f := novosAvisosFalsos()
	f.travar = make(chan struct{})
	c := novaCenaDoAviso(t, f)
	c.registrarBia(t, false)
	conv := c.dupla(t, c.kAna, c.bia.ID)
	feito := make(chan struct{})
	go func() {
		defer close(feito)
		c.texto(t, c.kAna, conv, "Oi")
	}()
	select {
	case <-feito:
	case <-time.After(2 * time.Second):
		t.Fatal("o POST da mensagem esperou o aviso")
	}
	close(f.travar)
	esperarEnvio(t, f)
}

func TestEnvio_LogSemNomes(t *testing.T) {
	c := novaCenaDoAviso(t, novosAvisosFalsos())
	var buf bytes.Buffer
	var mu sync.Mutex
	antes := slog.Default()
	t.Cleanup(func() { slog.SetDefault(antes) })
	slog.SetDefault(slog.New(slog.NewTextHandler(&escritorTravadoAPI{w: &buf, mu: &mu},
		&slog.HandlerOptions{Level: slog.LevelDebug})))
	c.registrarBia(t, false)
	conv := c.dupla(t, c.kAna, c.bia.ID)
	c.texto(t, c.kAna, conv, "Oi segredo")
	esperarEnvio(t, c.f)
	time.Sleep(100 * time.Millisecond)
	mu.Lock()
	log := buf.String()
	mu.Unlock()
	if !strings.Contains(log, "aviso do iPhone") {
		t.Fatalf("o log não falou do aviso:\n%s", log)
	}
	for _, s := range []string{"Ana", "Beatriz", "Oi segredo", tokenDaBia} {
		if strings.Contains(log, s) {
			t.Fatalf("o log tem %q:\n%s", s, log)
		}
	}
}

type escritorTravadoAPI struct {
	w  *bytes.Buffer
	mu *sync.Mutex
}

func (e *escritorTravadoAPI) Write(p []byte) (int, error) {
	e.mu.Lock()
	defer e.mu.Unlock()
	return e.w.Write(p)
}

// Quem entra no grupo depois de uma mensagem não recebe o aviso dela, mesmo com a fila atrasada (a revisão final, I1).
func TestEnvio_QuemEntrouDepoisNaoRecebe(t *testing.T) {
	f := novosAvisosFalsos()
	f.travar = make(chan struct{})
	c := novaCenaDoAviso(t, f)
	c.registrarBia(t, false)
	// O celular da Carla, registrado.
	kCelCarla := c.a.Pedir("", "POST", "/api/v1/computadores",
		map[string]string{"codigo": c.codigo, "computador": "CEL-CARLA", "tipo": "celular"})
	chaveCarla := apitest.LerJSON[struct {
		Chave string `json:"chave"`
	}](t, kCelCarla).Chave
	c.a.Entrar(chaveCarla, "2005", "Carla")
	const tokenDaCarla = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
	if st := c.a.Pedir(chaveCarla, "PUT", rotaDoAviso, corpoDoAviso(tokenDaCarla, "producao", chaveDoAvisoB64(32), false)).StatusCode; st != 204 {
		t.Fatalf("registrar a Carla: %d", st)
	}

	g := c.grupo(t, c.kAna, "Comercial", c.bia.ID)
	c.texto(t, c.kAna, g, "um")                        // o laço trava no envio desta
	c.texto(t, c.kAna, g, "segredo de antes da Carla") // fica na fila
	c.a.Relogio.Avancar(time.Second)
	if resp := c.a.Pedir(c.kAna, "POST", fmt.Sprintf("/api/v1/conversas/%d/membros", g),
		map[string]any{"pessoas": []int64{c.carla.ID}}); resp.StatusCode != http.StatusOK && resp.StatusCode != http.StatusNoContent {
		t.Fatalf("pôr a Carla: %d", resp.StatusCode)
	}
	close(f.travar)
	for _, queria := range []string{"um", "segredo de antes da Carla"} {
		if e := esperarEnvio(t, f); e.Token != tokenDaBia || e.Texto != queria {
			t.Fatalf("envio %+v; queria o %q da Bia", e, queria)
		}
	}
	semEnvio(t, f)
	c.texto(t, c.kAna, g, "agora a Carla está")
	recebidos := map[string]string{}
	for range 2 {
		e := esperarEnvio(t, f)
		recebidos[e.Token] = e.Texto
	}
	if recebidos[tokenDaCarla] != "agora a Carla está" || recebidos[tokenDaBia] != "agora a Carla está" {
		t.Fatalf("depois de a Carla entrar: %v", recebidos)
	}
}

// Com a Apple parada nos dois ambientes, a fila da API não trabalha: nada chega ao Enfileirar (a revisão final, I4).
func TestEnvio_ParadaNaoTrabalha(t *testing.T) {
	f := novosAvisosFalsos()
	f.parada = true
	c := novaCenaDoAviso(t, f)
	c.registrarBia(t, false)
	conv := c.dupla(t, c.kAna, c.bia.ID)
	c.texto(t, c.kAna, conv, "Oi")
	semEnvio(t, f)
}

// Os envios que a Apple não aceita viram uma linha só no log, por mensagem (a revisão final, I4).
func TestEnvio_RecusadosNumaLinha(t *testing.T) {
	f := novosAvisosFalsos()
	f.recusar = true
	c := novaCenaDoAviso(t, f)
	c.registrarBia(t, false)
	kCel := c.a.Pedir("", "POST", "/api/v1/computadores",
		map[string]string{"codigo": c.codigo, "computador": "CEL-CARLA", "tipo": "celular"})
	chaveCarla := apitest.LerJSON[struct {
		Chave string `json:"chave"`
	}](t, kCel).Chave
	c.a.Entrar(chaveCarla, "2005", "Carla")
	c.a.Pedir(chaveCarla, "PUT", rotaDoAviso, corpoDoAviso(strings.Repeat("cd", 32), "producao", chaveDoAvisoB64(32), false))
	var buf bytes.Buffer
	var mu sync.Mutex
	antes := slog.Default()
	t.Cleanup(func() { slog.SetDefault(antes) })
	slog.SetDefault(slog.New(slog.NewTextHandler(&escritorTravadoAPI{w: &buf, mu: &mu}, nil)))
	g := c.grupo(t, c.kAna, "Comercial", c.bia.ID, c.carla.ID)
	c.texto(t, c.kAna, g, "Oi")
	esperarEnvio(t, f)
	esperarEnvio(t, f)
	time.Sleep(100 * time.Millisecond)
	mu.Lock()
	log := buf.String()
	mu.Unlock()
	if n := strings.Count(log, "aviso do iPhone: envios recusados"); n != 1 || !strings.Contains(log, "recusados=2") {
		t.Fatalf("queria uma linha com recusados=2:\n%s", log)
	}
}
