package mapa

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

const uaEsperado = "StarsonicChat/9.9.9 (+https://github.com/LucasCPena/starsonic-phone)"

// pngDe devolve um PNG falso: a assinatura de 8 bytes e mais n bytes, todos de um valor só.
func pngDe(n int, v byte) []byte {
	return append([]byte("\x89PNG\r\n\x1a\n"), bytes.Repeat([]byte{v}, n)...)
}

// fora é o servidor de fora de mentira: conta os pedidos e responde o que o teste mandar.
type fora struct {
	srv       *httptest.Server
	pedidos   atomic.Int32
	mu        sync.Mutex
	agentes   []string
	caminhos  []string
	resposta  func(w http.ResponseWriter, r *http.Request)
	segurar   chan struct{} // se não for nil, cada pedido espera ele fechar
	chegaram  chan struct{}
	pedidosEm atomic.Int32
	// abertos são os pedidos que estão no servidor agora, e maxAbertos, o máximo que esteve de uma vez.
	abertos, maxAbertos atomic.Int32
}

func novoFora(t *testing.T, resposta func(w http.ResponseWriter, r *http.Request)) *fora {
	t.Helper()
	f := &fora{resposta: resposta, chegaram: make(chan struct{}, 100)}
	f.srv = httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		f.pedidos.Add(1)
		// Antes de o manipulador voltar, e por isso antes de a resposta chegar a quem pediu.
		defer f.abertos.Add(-1)
		for n, maximo := f.abertos.Add(1), f.maxAbertos.Load(); n > maximo; maximo = f.maxAbertos.Load() {
			if f.maxAbertos.CompareAndSwap(maximo, n) {
				break
			}
		}
		f.mu.Lock()
		f.agentes = append(f.agentes, r.Header.Get("User-Agent"))
		f.caminhos = append(f.caminhos, r.URL.Path)
		seg := f.segurar
		f.mu.Unlock()
		select {
		case f.chegaram <- struct{}{}:
		default: // os testes contam só as primeiras chegadas: um teste com mais de 100 pedidos não fica preso aqui
		}
		if seg != nil {
			<-seg
		}
		f.resposta(w, r)
	}))
	t.Cleanup(f.srv.Close)
	return f
}

func (f *fora) endereco() string { return f.srv.URL + "/{z}/{x}/{y}.png" }

func umPNG(cab string) func(http.ResponseWriter, *http.Request) {
	return func(w http.ResponseWriter, r *http.Request) {
		if cab != "" {
			w.Header().Set("Cache-Control", cab)
		}
		w.Header().Set("Content-Type", "image/png")
		w.Write(pngDe(100, 7))
	}
}

func novoMapa(t *testing.T, f *fora, rel tempo.Relogio, pasta string, max int64) *Mapa {
	t.Helper()
	if pasta == "" {
		pasta = filepath.Join(t.TempDir(), "mapa")
	}
	m, err := Novo(Config{Endereco: f.endereco(), Credito: "© Teste", Pasta: pasta, Versao: "9.9.9",
		MaxBytes: max, Cliente: f.srv.Client(), Relogio: rel})
	if err != nil {
		t.Fatal(err)
	}
	return m
}

// registroLog guarda as linhas do log (a mensagem e os atributos), para o teste conferir.
type registroLog struct {
	mu     sync.Mutex
	linhas []string
}

func (r *registroLog) Enabled(context.Context, slog.Level) bool { return true }
func (r *registroLog) Handle(_ context.Context, rec slog.Record) error {
	s := rec.Message
	rec.Attrs(func(a slog.Attr) bool {
		s += " " + a.Key + "=" + a.Value.String()
		return true
	})
	r.mu.Lock()
	defer r.mu.Unlock()
	r.linhas = append(r.linhas, s)
	return nil
}
func (r *registroLog) WithAttrs([]slog.Attr) slog.Handler { return r }
func (r *registroLog) WithGroup(string) slog.Handler      { return r }

func (r *registroLog) todas() []string {
	r.mu.Lock()
	defer r.mu.Unlock()
	return slices.Clone(r.linhas)
}

// capturarLog troca o log padrão por um registro até o fim do teste.
func capturarLog(t *testing.T) *registroLog {
	t.Helper()
	antes := slog.Default()
	r := &registroLog{}
	slog.SetDefault(slog.New(r))
	t.Cleanup(func() { slog.SetDefault(antes) })
	return r
}

func TestMain(m *testing.M) {
	slog.SetDefault(slog.New(slog.DiscardHandler)) // os testes não imprimem o log
	os.Exit(m.Run())
}

func relogio() *tempo.Teste { return tempo.NovoTeste(time.Date(2026, 11, 4, 12, 0, 0, 0, time.UTC)) }

func TestMapa_BuscaGuardaEReusa(t *testing.T) {
	f := novoFora(t, umPNG("public, max-age=3600"))
	m := novoMapa(t, f, relogio(), "", 0)
	ctx := t.Context()
	a, err := m.Imagem(ctx, 1, 5, 10, 12)
	if err != nil || !bytes.Equal(a, pngDe(100, 7)) {
		t.Fatalf("1ª: %v, %d bytes", err, len(a))
	}
	b, err := m.Imagem(ctx, 1, 5, 10, 12)
	if err != nil || !bytes.Equal(b, a) {
		t.Fatalf("2ª: %v", err)
	}
	if n := f.pedidos.Load(); n != 1 {
		t.Fatalf("pedidos ao servidor de fora = %d, queria 1", n)
	}
	if f.agentes[0] != uaEsperado {
		t.Fatalf("User-Agent = %q", f.agentes[0])
	}
	if f.caminhos[0] != "/5/10/12.png" {
		t.Fatalf("caminho = %q", f.caminhos[0])
	}
	if _, err := os.Stat(filepath.Join(m.pasta, "1", "5", "10", "12.png")); err != nil {
		t.Fatalf("a cópia não está em <z>/<x>/<y>.png: %v", err)
	}
}

func TestMapa_VencidaEForaDoAr(t *testing.T) {
	rel := relogio()
	ok := atomic.Bool{}
	ok.Store(true)
	f := novoFora(t, func(w http.ResponseWriter, r *http.Request) {
		if !ok.Load() {
			http.Error(w, "x", 500)
			return
		}
		umPNG("max-age=60")(w, r) // vale menos de 7 dias: o mínimo é 7
	})
	m := novoMapa(t, f, rel, "", 0)
	ctx := t.Context()
	a, err := m.Imagem(ctx, 1, 3, 1, 1)
	if err != nil {
		t.Fatal(err)
	}
	// Com 6 dias ainda vale: não pede de novo (o mínimo de 7 dias).
	rel.Avancar(6 * 24 * time.Hour)
	if _, err := m.Imagem(ctx, 1, 3, 1, 1); err != nil || f.pedidos.Load() != 1 {
		t.Fatalf("com 6 dias: %v, %d pedidos", err, f.pedidos.Load())
	}
	// Passados 8 dias a cópia venceu, o servidor de fora está fora do ar: a vencida sai assim mesmo.
	rel.Avancar(2 * 24 * time.Hour)
	ok.Store(false)
	b, err := m.Imagem(ctx, 1, 3, 1, 1)
	if err != nil || !bytes.Equal(a, b) {
		t.Fatalf("vencida com o de fora fora do ar: %v", err)
	}
	if f.pedidos.Load() != 2 {
		t.Fatalf("pedidos = %d, queria 2 (uma tentativa de buscar de novo)", f.pedidos.Load())
	}
	// Sem cópia nenhuma: ErrIndisponivel.
	if _, err := m.Imagem(ctx, 1, 3, 2, 2); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != 2 {
		t.Fatalf("sem cópia: %v", err)
	}
	// De volta ao ar: a vencida é buscada de novo e a cópia nova vale.
	ok.Store(true)
	rel.Avancar(31 * time.Second) // passada a pausa depois da falha
	if _, err := m.Imagem(ctx, 1, 3, 1, 1); err != nil || f.pedidos.Load() != 3 {
		t.Fatalf("de volta: %v, %d pedidos", err, f.pedidos.Load())
	}
	if _, err := m.Imagem(ctx, 1, 3, 1, 1); err != nil || f.pedidos.Load() != 3 {
		t.Fatalf("renovada: %v, %d pedidos", err, f.pedidos.Load())
	}
}

func TestMapa_ValidadeDaCopia(t *testing.T) {
	casos := map[string]struct {
		cab, expires string
		dias         float64 // quantos dias a cópia vale
	}{
		"sem nada, 7 dias":              {"", "", 7},
		"max-age de 10 dias":            {"public, max-age=864000", "", 10},
		"max-age de 100 dias":           {"max-age=8640000", "", 30},
		"max-age sem sentido":           {"max-age=abc", "", 7},
		"expires em 12 dias":            {"", "Mon, 16 Nov 2026 12:00:00 GMT", 12},
		"max-age vale mais que expires": {"max-age=864000", "Mon, 16 Nov 2026 12:00:00 GMT", 10},
		"expires no passado":            {"", "Thu, 01 Jan 2026 00:00:00 GMT", 7},
	}
	for nome, c := range casos {
		t.Run(nome, func(t *testing.T) {
			rel := relogio() // 4 de novembro de 2026, 12:00 UTC
			f := novoFora(t, func(w http.ResponseWriter, r *http.Request) {
				if c.cab != "" {
					w.Header().Set("Cache-Control", c.cab)
				}
				if c.expires != "" {
					w.Header().Set("Expires", c.expires)
				}
				w.Write(pngDe(10, 1))
			})
			m := novoMapa(t, f, rel, "", 0)
			if _, err := m.Imagem(t.Context(), 1, 1, 0, 0); err != nil {
				t.Fatal(err)
			}
			rel.Avancar(time.Duration(c.dias*24)*time.Hour - time.Minute)
			m.Imagem(t.Context(), 1, 1, 0, 0)
			if f.pedidos.Load() != 1 {
				t.Fatalf("pediu de novo antes de %v dias", c.dias)
			}
			rel.Avancar(2 * time.Minute)
			m.Imagem(t.Context(), 1, 1, 0, 0)
			if f.pedidos.Load() != 2 {
				t.Fatalf("não pediu de novo depois de %v dias", c.dias)
			}
		})
	}
}

func TestMapa_RespostaRuim(t *testing.T) {
	casos := map[string]func(w http.ResponseWriter, r *http.Request){
		"404":            func(w http.ResponseWriter, r *http.Request) { http.NotFound(w, r) },
		"200 sem PNG":    func(w http.ResponseWriter, r *http.Request) { w.Write([]byte("<html>nao sou png</html>")) },
		"200 vazia":      func(w http.ResponseWriter, r *http.Request) {},
		"PNG curto":      func(w http.ResponseWriter, r *http.Request) { w.Write([]byte("\x89PNG")) },
		"maior que 2MiB": func(w http.ResponseWriter, r *http.Request) { w.Write(pngDe(2<<20, 1)) },
	}
	for nome, h := range casos {
		t.Run(nome, func(t *testing.T) {
			f := novoFora(t, h)
			m := novoMapa(t, f, relogio(), "", 0)
			if _, err := m.Imagem(t.Context(), 1, 2, 1, 1); !errors.Is(err, ErrIndisponivel) {
				t.Fatalf("erro = %v", err)
			}
			if _, err := os.Stat(filepath.Join(m.pasta, "1", "2", "1", "1.png")); err == nil {
				t.Fatal("guardou uma resposta ruim")
			}
		})
	}
	t.Run("exatamente 2MiB passa", func(t *testing.T) {
		f := novoFora(t, func(w http.ResponseWriter, r *http.Request) { w.Write(pngDe(2<<20-8, 1)) })
		m := novoMapa(t, f, relogio(), "", 0)
		if b, err := m.Imagem(t.Context(), 1, 2, 1, 1); err != nil || len(b) != 2<<20 {
			t.Fatalf("%v, %d bytes", err, len(b))
		}
	})
}

func TestMapa_UmaBuscaPorVez(t *testing.T) {
	f := novoFora(t, umPNG(""))
	f.segurar = make(chan struct{})
	m := novoMapa(t, f, relogio(), "", 0)
	var wg sync.WaitGroup
	erros := make(chan error, 10)
	for range 10 {
		wg.Add(1)
		go func() {
			defer wg.Done()
			b, err := m.Imagem(t.Context(), 1, 4, 3, 3)
			if err == nil && !bytes.Equal(b, pngDe(100, 7)) {
				err = errors.New("bytes diferentes")
			}
			erros <- err
		}()
	}
	<-f.chegaram                       // a primeira busca chegou ao servidor de fora, e está presa lá
	time.Sleep(100 * time.Millisecond) // dá tempo de os outros 9 pedidos chegarem à fila
	close(f.segurar)
	wg.Wait()
	close(erros)
	for err := range erros {
		if err != nil {
			t.Fatal(err)
		}
	}
	if n := f.pedidos.Load(); n != 1 {
		t.Fatalf("pedidos ao servidor de fora = %d, queria 1", n)
	}
}

func TestMapa_Limite(t *testing.T) {
	rel := relogio()
	f := novoFora(t, func(w http.ResponseWriter, r *http.Request) { w.Write(pngDe(92, 1)) }) // 100 bytes cada
	m := novoMapa(t, f, rel, "", 1000)
	ctx := t.Context()
	// 10 imagens = 1000 bytes: ainda dentro do limite.
	for x := range 10 {
		rel.Avancar(time.Second)
		if _, err := m.Imagem(ctx, 1, 4, x, 0); err != nil {
			t.Fatal(err)
		}
	}
	if m.total() != 1000 {
		t.Fatalf("total = %d", m.total())
	}
	// Usa de novo a 0 (a mais velha): ela passa a ser a mais recente.
	rel.Avancar(time.Second)
	if _, err := m.Imagem(ctx, 1, 4, 0, 0); err != nil {
		t.Fatal(err)
	}
	// A 11ª passa de 1000: saem as menos usadas até 900 (90%).
	rel.Avancar(time.Second)
	if _, err := m.Imagem(ctx, 1, 4, 10, 0); err != nil {
		t.Fatal(err)
	}
	if m.total() > 900 {
		t.Fatalf("total = %d depois de passar do limite; queria até 900", m.total())
	}
	existe := func(x int) bool {
		_, err := os.Stat(filepath.Join(m.pasta, "1", "4", fmt.Sprint(x), "0.png"))
		return err == nil
	}
	// Saíram a 1 e a 2 (as menos usadas); a 0 ficou, porque foi usada de novo, e a 10 também.
	if existe(1) || existe(2) || !existe(0) || !existe(10) || !existe(3) {
		t.Fatalf("saiu a imagem errada: 0=%v 1=%v 2=%v 3=%v 10=%v", existe(0), existe(1), existe(2), existe(3),
			existe(10))
	}
	if n := f.pedidos.Load(); n != 11 {
		t.Fatalf("pedidos = %d", n)
	}
}

func TestMapa_SobreviveAoReinicio(t *testing.T) {
	rel := relogio()
	f := novoFora(t, umPNG("max-age=864000")) // 10 dias
	pasta := filepath.Join(t.TempDir(), "mapa")
	m := novoMapa(t, f, rel, pasta, 1000)
	for x := range 3 {
		rel.Avancar(time.Second)
		if _, err := m.Imagem(t.Context(), 1, 4, x, 0); err != nil {
			t.Fatal(err)
		}
	}
	rel.Avancar(time.Second)
	if _, err := m.Imagem(t.Context(), 1, 4, 0, 0); err != nil { // a 0 é a mais usada agora
		t.Fatal(err)
	}
	// Um resto de gravação que não terminou.
	resto := filepath.Join(pasta, "1", "4", "0", ".tmp-12345")
	os.WriteFile(resto, []byte("x"), 0o600)

	// "Reinicia": outro Mapa sobre a mesma pasta e o mesmo relógio.
	m2 := novoMapa(t, f, rel, pasta, 1000)
	rel.Avancar(time.Second)
	if _, err := os.Stat(resto); err == nil {
		t.Fatal("o resto de gravação ficou")
	}
	if m2.total() != 3*int64(len(pngDe(100, 7))) {
		t.Fatalf("total = %d", m2.total())
	}
	if _, err := m2.Imagem(t.Context(), 1, 4, 0, 0); err != nil || f.pedidos.Load() != 3 {
		t.Fatalf("a cópia não valeu depois de reiniciar: %v, %d pedidos", err, f.pedidos.Load())
	}
	// A validade também ficou: com 10 dias e um minuto, vence.
	rel.Avancar(10*24*time.Hour + time.Minute)
	if _, err := m2.Imagem(t.Context(), 1, 4, 2, 0); err != nil || f.pedidos.Load() != 4 {
		t.Fatalf("a validade não ficou: %v, %d pedidos", err, f.pedidos.Load())
	}
	// A ordem do uso também. A 0 tem a validade mais antiga (foi buscada primeiro), mas foi usada por último
	// (depois de reiniciar); a 1 foi a menos usada; a 2 acaba de ser buscada. Com o limite de 400 e uma imagem
	// nova, passa do limite e sai uma só: a menos usada, a 1. Se o último uso fosse lido da validade, sairia a 0.
	m3 := novoMapa(t, f, rel, pasta, 400)
	rel.Avancar(time.Second)
	if _, err := m3.Imagem(t.Context(), 1, 4, 9, 9); err != nil {
		t.Fatal(err)
	}
	existe := func(x int) bool {
		_, err := os.Stat(filepath.Join(pasta, "1", "4", fmt.Sprint(x), "0.png"))
		return err == nil
	}
	if existe(1) || !existe(0) || !existe(2) {
		t.Fatalf("a menos usada (a 1) devia ter saído: 0=%v 1=%v 2=%v", existe(0), existe(1), existe(2))
	}
}

func TestMapa_ForaDoMapa(t *testing.T) {
	f := novoFora(t, umPNG(""))
	m := novoMapa(t, f, relogio(), "", 0)
	casos := [][3]int{{20, 0, 0}, {-1, 0, 0}, {3, 8, 0}, {3, 0, 8}, {0, 1, 0}, {0, 0, 1}, {3, -1, 0},
		{3, 0, -1}, {19, 1 << 19, 0}}
	for _, c := range casos {
		if _, err := m.Imagem(t.Context(), 1, c[0], c[1], c[2]); !errors.Is(err, ErrForaDoMapa) {
			t.Errorf("%v: erro = %v", c, err)
		}
	}
	for _, c := range [][3]int{{0, 0, 0}, {3, 7, 7}, {19, 1<<19 - 1, 1<<19 - 1}} {
		if _, err := m.Imagem(t.Context(), 1, c[0], c[1], c[2]); err != nil {
			t.Errorf("%v: erro = %v", c, err)
		}
	}
	if f.pedidos.Load() != 3 {
		t.Fatalf("pedidos = %d; o fora do mapa nunca vai ao servidor de fora", f.pedidos.Load())
	}
}

func TestMapa_ModoTeste(t *testing.T) {
	cliente := &http.Client{Transport: roundTrip(func(*http.Request) (*http.Response, error) {
		t.Error("o modo de teste usou o Cliente")
		return nil, errors.New("proibido")
	})}
	m, err := Novo(Config{Teste: true, Cliente: cliente, Pasta: filepath.Join(t.TempDir(), "mapa")})
	if err != nil {
		t.Fatal(err)
	}
	b, err := m.Imagem(t.Context(), 1, 5, 1, 1)
	if err != nil || !bytes.HasPrefix(b, []byte("\x89PNG\r\n\x1a\n")) {
		t.Fatalf("%v, %d bytes", err, len(b))
	}
	if _, err := m.Imagem(t.Context(), 1, 5, 99, 1); !errors.Is(err, ErrForaDoMapa) {
		t.Fatalf("fora do mapa no modo de teste: %v", err)
	}
	if m.Credito() != "© OpenStreetMap" {
		t.Fatalf("crédito = %q", m.Credito())
	}
}

type roundTrip func(*http.Request) (*http.Response, error)

func (f roundTrip) RoundTrip(r *http.Request) (*http.Response, error) { return f(r) }

func TestMapa_Novo(t *testing.T) {
	pasta := filepath.Join(t.TempDir(), "mapa")
	ruins := map[string]string{
		"http":     "http://tile.example/{z}/{x}/{y}.png",
		"sem z":    "https://tile.example/{x}/{y}.png",
		"sem x":    "https://tile.example/{z}/{y}.png",
		"sem y":    "https://tile.example/{z}/{x}.png",
		"sem nada": "https://tile.example/a.png",
		"só https": "tile.example/{z}/{x}/{y}.png",
	}
	for nome, e := range ruins {
		if _, err := Novo(Config{Endereco: e, Pasta: pasta}); err == nil {
			t.Errorf("%s: esperava erro", nome)
		}
	}
	m, err := Novo(Config{Pasta: pasta}) // os padrões
	if err != nil {
		t.Fatal(err)
	}
	if m.Credito() != "© OpenStreetMap" || m.endereco != "https://tile.openstreetmap.org/{z}/{x}/{y}.png" {
		t.Fatalf("padrões: %q %q", m.Credito(), m.endereco)
	}
	if _, err := Novo(Config{}); err == nil {
		t.Fatal("sem Pasta (e fora do modo de teste) devia dar erro")
	}
}

// Nenhuma mensagem de erro nem linha de log leva o z, o x ou o y.
func TestMapa_ErroNaoDizOndeEstao(t *testing.T) {
	log := capturarLog(t)
	f := novoFora(t, func(w http.ResponseWriter, r *http.Request) { http.Error(w, "x", 500) })
	m := novoMapa(t, f, relogio(), "", 0)
	_, err := m.Imagem(t.Context(), 1, 17, 12345, 54321)
	if !errors.Is(err, ErrIndisponivel) {
		t.Fatal(err)
	}
	for _, s := range []string{"12345", "54321", "17/", "127.0.0.1"} {
		if strings.Contains(err.Error(), s) {
			t.Fatalf("o erro %q leva %q", err, s)
		}
	}
	_, err = m.Imagem(t.Context(), 1, 17, 999999999, 1)
	if !errors.Is(err, ErrForaDoMapa) || strings.Contains(err.Error(), "999999999") {
		t.Fatalf("erro = %v", err)
	}
	// O log: houve a linha da busca que falhou, e nenhuma leva o z, o x nem o y.
	linhas := log.todas()
	if len(linhas) == 0 {
		t.Fatal("a busca que falhou não deixou uma linha no log")
	}
	for _, l := range linhas {
		for _, s := range []string{"17", "12345", "54321", "999999999"} {
			if strings.Contains(l, s) {
				t.Fatalf("a linha do log %q leva %q", l, s)
			}
		}
	}
}

func TestMapa_CancelarNaoDerrubaOsOutros(t *testing.T) {
	f := novoFora(t, umPNG(""))
	f.segurar = make(chan struct{})
	m := novoMapa(t, f, relogio(), "", 0)
	ctx1, cancela := context.WithCancel(t.Context())
	fim := make(chan error, 1)
	go func() { _, err := m.Imagem(ctx1, 1, 4, 1, 1); fim <- err }()
	<-f.chegaram
	outro := make(chan error, 1)
	go func() { _, err := m.Imagem(t.Context(), 1, 4, 1, 1); outro <- err }()
	time.Sleep(50 * time.Millisecond)
	cancela() // quem começou a busca desiste
	if err := <-fim; err == nil {
		t.Fatal("quem cancelou devia receber o erro do contexto")
	}
	close(f.segurar)
	if err := <-outro; err != nil {
		t.Fatalf("o outro pedido caiu junto: %v", err)
	}
	if f.pedidos.Load() != 1 {
		t.Fatalf("pedidos = %d", f.pedidos.Load())
	}
}

func TestMapa_PausaDepoisDeFalha(t *testing.T) {
	rel := relogio()
	ok := atomic.Bool{}
	ok.Store(true)
	f := novoFora(t, func(w http.ResponseWriter, r *http.Request) {
		if !ok.Load() {
			http.Error(w, "x", 500)
			return
		}
		umPNG("")(w, r)
	})
	m := novoMapa(t, f, rel, "", 0)
	ctx := t.Context()
	// Uma imagem com cópia que depois vence.
	if _, err := m.Imagem(ctx, 1, 4, 1, 1); err != nil {
		t.Fatal(err)
	}
	rel.Avancar(8 * 24 * time.Hour)
	ok.Store(false)
	antes := f.pedidos.Load()

	if _, err := m.Imagem(ctx, 1, 4, 2, 2); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != antes+1 {
		t.Fatalf("A: %v, %d pedidos", err, f.pedidos.Load()-antes)
	}
	rel.Avancar(29 * time.Second)
	if _, err := m.Imagem(ctx, 1, 4, 3, 3); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != antes+1 {
		t.Fatalf("B na pausa: %v, %d pedidos", err, f.pedidos.Load()-antes)
	}
	b, err := m.Imagem(ctx, 1, 4, 1, 1)
	if err != nil || !bytes.Equal(b, pngDe(100, 7)) || f.pedidos.Load() != antes+1 {
		t.Fatalf("vencida na pausa: %v, %d pedidos", err, f.pedidos.Load()-antes)
	}
	rel.Avancar(2 * time.Second) // +31 s
	if _, err := m.Imagem(ctx, 1, 4, 3, 3); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != antes+2 {
		t.Fatalf("depois da pausa: %v, %d pedidos", err, f.pedidos.Load()-antes)
	}
	// A nova falha começa outra pausa.
	if _, err := m.Imagem(ctx, 1, 4, 5, 5); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != antes+2 {
		t.Fatalf("outra pausa: %v, %d pedidos", err, f.pedidos.Load()-antes)
	}
}

// Uma cópia vazia (ou sem a assinatura do PNG), como a que um desligamento no meio da gravação deixa, nunca sai.
func TestMapa_CopiaSemPNGEhRefeita(t *testing.T) {
	rel := relogio()
	f := novoFora(t, umPNG(""))
	pasta := filepath.Join(t.TempDir(), "mapa")
	m := novoMapa(t, f, rel, pasta, 0)
	if _, err := m.Imagem(t.Context(), 1, 4, 1, 1); err != nil {
		t.Fatal(err)
	}
	if _, err := m.Imagem(t.Context(), 1, 4, 2, 2); err != nil {
		t.Fatal(err)
	}
	tamanho := int64(len(pngDe(100, 7)))
	for _, ruim := range [][]byte{{}, []byte("<html>nao sou png</html>")} {
		arq := filepath.Join(pasta, "1", "4", "1", "1.png")
		if err := os.WriteFile(arq, ruim, 0o600); err != nil { // o índice ainda leva a entrada da cópia boa
			t.Fatal(err)
		}
		antes := f.pedidos.Load()
		b, err := m.Imagem(t.Context(), 1, 4, 1, 1)
		if err != nil || !bytes.Equal(b, pngDe(100, 7)) || f.pedidos.Load() != antes+1 {
			t.Fatalf("cópia ruim (%d bytes): %v, %d bytes, %d pedidos", len(ruim), err, len(b), f.pedidos.Load()-antes)
		}
		if m.total() != 2*tamanho {
			t.Fatalf("total = %d; queria %d", m.total(), 2*tamanho)
		}
		if dados, _ := os.ReadFile(arq); !bytes.Equal(dados, pngDe(100, 7)) {
			t.Fatal("a cópia nova não foi guardada")
		}
	}
	// Depois de reiniciar, o mesmo: a volta pela pasta conta a cópia ruim, e o primeiro uso a joga fora.
	if err := os.WriteFile(filepath.Join(pasta, "1", "4", "2", "2.png"), nil, 0o600); err != nil {
		t.Fatal(err)
	}
	m2 := novoMapa(t, f, rel, pasta, 0)
	antes := f.pedidos.Load()
	if b, err := m2.Imagem(t.Context(), 1, 4, 2, 2); err != nil || len(b) == 0 || f.pedidos.Load() != antes+1 {
		t.Fatalf("depois de reiniciar: %v, %d bytes, %d pedidos", err, len(b), f.pedidos.Load()-antes)
	}
	if m2.total() != 2*tamanho {
		t.Fatalf("total depois de reiniciar = %d", m2.total())
	}
}

// Cada empresa tem a sua cópia: a imagem guardada para uma empresa nunca sai para outra.
func TestMapa_UmaCopiaPorEmpresa(t *testing.T) {
	f := novoFora(t, umPNG(""))
	m := novoMapa(t, f, relogio(), "", 0)
	ctx := t.Context()
	if _, err := m.Imagem(ctx, 1, 5, 3, 4); err != nil {
		t.Fatal(err)
	}
	if _, err := m.Imagem(ctx, 1, 5, 3, 4); err != nil || f.pedidos.Load() != 1 {
		t.Fatalf("a mesma empresa: %v, %d pedidos", err, f.pedidos.Load())
	}
	if _, err := m.Imagem(ctx, 2, 5, 3, 4); err != nil || f.pedidos.Load() != 2 {
		t.Fatalf("outra empresa: %v, %d pedidos; queria buscar de fora", err, f.pedidos.Load())
	}
	for _, e := range []string{"1", "2"} {
		if _, err := os.Stat(filepath.Join(m.pasta, e, "5", "3", "4.png")); err != nil {
			t.Fatalf("a cópia da empresa %s não está em <empresa>/<z>/<x>/<y>.png: %v", e, err)
		}
	}
	if m.total() != 2*int64(len(pngDe(100, 7))) {
		t.Fatalf("total = %d", m.total())
	}
	// Depois de reiniciar, cada empresa continua com a sua.
	m2 := novoMapa(t, f, relogio(), m.pasta, 0)
	for _, e := range []int64{1, 2} {
		if _, err := m2.Imagem(ctx, e, 5, 3, 4); err != nil || f.pedidos.Load() != 2 {
			t.Fatalf("empresa %d depois de reiniciar: %v, %d pedidos", e, err, f.pedidos.Load())
		}
	}
}

// Duas empresas pedindo a mesma imagem juntas fazem duas buscas: uma não entra na busca da outra.
func TestMapa_BuscaNaoEhDividida(t *testing.T) {
	f := novoFora(t, umPNG(""))
	f.segurar = make(chan struct{})
	m := novoMapa(t, f, relogio(), "", 0)
	var wg sync.WaitGroup
	for _, e := range []int64{1, 2} {
		for range 3 {
			wg.Add(1)
			go func() {
				defer wg.Done()
				if _, err := m.Imagem(t.Context(), e, 4, 3, 3); err != nil {
					t.Error(err)
				}
			}()
		}
	}
	<-f.chegaram
	time.Sleep(200 * time.Millisecond) // dá tempo de a busca da outra empresa chegar também
	close(f.segurar)
	wg.Wait()
	if n := f.pedidos.Load(); n != 2 {
		t.Fatalf("pedidos = %d, queria 2 (um por empresa)", n)
	}
}

// Na pausa depois de uma falha, uma empresa não fica sabendo o que a outra tem guardado: a que não tem a imagem
// leva ErrIndisponivel, a que tem recebe a dela.
func TestMapa_PausaNaoMostraACopiaDeOutraEmpresa(t *testing.T) {
	ok := atomic.Bool{}
	ok.Store(true)
	f := novoFora(t, func(w http.ResponseWriter, r *http.Request) {
		if !ok.Load() {
			http.Error(w, "x", 500)
			return
		}
		umPNG("")(w, r)
	})
	m := novoMapa(t, f, relogio(), "", 0)
	ctx := t.Context()
	if _, err := m.Imagem(ctx, 1, 4, 1, 1); err != nil { // só a empresa 1 tem esta
		t.Fatal(err)
	}
	ok.Store(false)
	if _, err := m.Imagem(ctx, 2, 4, 9, 9); !errors.Is(err, ErrIndisponivel) { // a falha começa a pausa
		t.Fatal(err)
	}
	antes := f.pedidos.Load()
	if _, err := m.Imagem(ctx, 2, 4, 1, 1); !errors.Is(err, ErrIndisponivel) {
		t.Fatalf("a empresa 2 na pausa: %v; queria ErrIndisponivel", err)
	}
	if _, err := m.Imagem(ctx, 1, 4, 1, 1); err != nil {
		t.Fatalf("a empresa 1 na pausa: %v", err)
	}
	if f.pedidos.Load() != antes {
		t.Fatalf("a pausa chamou o servidor de fora")
	}
}

func existeCopia(m *Mapa, empresa int64, x int) bool {
	_, err := os.Stat(filepath.Join(m.pasta, fmt.Sprint(empresa), "4", fmt.Sprint(x), "0.png"))
	return err == nil
}

// rodar põe o Rodar do mapa para andar, com uma varredura a cada intervalo, até o fim do teste.
func rodar(t *testing.T, m *Mapa, intervalo time.Duration) {
	t.Helper()
	m.intervalo = intervalo
	ctx, parar := context.WithCancel(context.Background())
	feito := make(chan struct{})
	go func() {
		defer close(feito)
		m.Rodar(ctx)
	}()
	t.Cleanup(func() {
		parar()
		<-feito
	})
}

// esperarQue espera a condição valer, por até 5 s; senão, o teste falha com a mensagem.
func esperarQue(t *testing.T, cond func() bool, mensagem string) {
	t.Helper()
	limite := time.Now().Add(5 * time.Second)
	for !cond() {
		if time.Now().After(limite) {
			t.Fatal(mensagem)
		}
		time.Sleep(5 * time.Millisecond)
	}
}

// Uma cópia que nenhum PC pede há mais de 30 dias sai na varredura do relógio, sem nenhum pedido de imagem.
func TestMapa_SemUsoPor30DiasSaiSemPedido(t *testing.T) {
	rel := relogio()
	f := novoFora(t, umPNG("max-age=5184000")) // 60 dias: a validade não é o assunto
	m := novoMapa(t, f, rel, "", 0)
	pedir := func(x int) {
		t.Helper()
		if _, err := m.Imagem(t.Context(), 1, 4, x, 0); err != nil {
			t.Fatal(err)
		}
	}
	pedir(0) // usada em t0
	rel.Avancar(36 * time.Hour)
	pedir(1)                                                   // usada em t0 + 1 dia e meio
	rel.Avancar(30*24*time.Hour - 36*time.Hour + 24*time.Hour) // t0 + 31 dias
	// A 0 está sem uso há 31 dias; a 1, há 29 dias e meio. Daqui em diante, nenhum pedido: só o relógio varre.
	rodar(t, m, 10*time.Millisecond)
	esperarQue(t, func() bool { return !existeCopia(m, 1, 0) },
		"a cópia sem uso há 31 dias ficou no disco depois da varredura do relógio")
	if !existeCopia(m, 1, 1) {
		t.Fatal("a cópia usada há 29 dias e meio saiu")
	}
	if want := int64(len(pngDe(100, 7))); m.total() != want {
		t.Fatalf("total = %d, queria %d (a que saiu não conta mais)", m.total(), want)
	}
	// Um dia depois, a 1 também passa dos 30 dias sem uso e sai numa varredura seguinte, ainda sem pedido.
	rel.Avancar(24 * time.Hour)
	esperarQue(t, func() bool { return !existeCopia(m, 1, 1) },
		"a cópia sem uso há mais de 30 dias ficou depois da varredura seguinte")
	if m.total() != 0 {
		t.Fatalf("total = %d, queria 0", m.total())
	}
	if n := f.pedidos.Load(); n != 2 {
		t.Fatalf("pedidos ao servidor de fora = %d, queria 2: a varredura não busca nada", n)
	}
}

// Nenhum pedido paga pela varredura: o pedido de uma imagem não apaga as cópias sem uso, só o relógio apaga.
func TestMapa_PedidoNaoVarre(t *testing.T) {
	rel := relogio()
	f := novoFora(t, umPNG("max-age=5184000"))
	m := novoMapa(t, f, rel, "", 0)
	if _, err := m.Imagem(t.Context(), 1, 4, 0, 0); err != nil {
		t.Fatal(err)
	}
	rel.Avancar(31 * 24 * time.Hour)
	if _, err := m.Imagem(t.Context(), 1, 4, 1, 0); err != nil {
		t.Fatal(err)
	}
	if !existeCopia(m, 1, 0) {
		t.Fatal("o pedido de outra imagem fez a varredura")
	}
	if want := 2 * int64(len(pngDe(100, 7))); m.total() != want {
		t.Fatalf("total = %d, queria %d", m.total(), want)
	}
}

func TestMapa_SemUsoPor30DiasSaiNoNovo(t *testing.T) {
	rel := relogio()
	f := novoFora(t, umPNG("max-age=5184000"))
	pasta := filepath.Join(t.TempDir(), "mapa")
	m := novoMapa(t, f, rel, pasta, 0)
	for x := range 2 {
		if _, err := m.Imagem(t.Context(), 1, 4, x, 0); err != nil {
			t.Fatal(err)
		}
	}
	// A 0 fica com o último uso de 31 dias atrás; a 1, de 29.
	agora := rel.Agora()
	vence := agora.Add(60 * 24 * time.Hour)
	if err := os.Chtimes(m.caminho(chave{1, 4, 0, 0}), agora.Add(-31*24*time.Hour), vence); err != nil {
		t.Fatal(err)
	}
	if err := os.Chtimes(m.caminho(chave{1, 4, 1, 0}), agora.Add(-29*24*time.Hour), vence); err != nil {
		t.Fatal(err)
	}
	m2 := novoMapa(t, f, rel, pasta, 0)
	if existeCopia(m2, 1, 0) || !existeCopia(m2, 1, 1) {
		t.Fatalf("ao abrir: 0=%v 1=%v", existeCopia(m2, 1, 0), existeCopia(m2, 1, 1))
	}
	if m2.total() != int64(len(pngDe(100, 7))) {
		t.Fatalf("total = %d", m2.total())
	}
}

func TestMapa_ApagarEmpresa(t *testing.T) {
	rel := relogio()
	f := novoFora(t, umPNG("max-age=864000"))
	m := novoMapa(t, f, rel, "", 0)
	for _, emp := range []int64{1, 2} {
		for x := range 2 {
			if _, err := m.Imagem(t.Context(), emp, 4, x, 0); err != nil {
				t.Fatal(err)
			}
		}
	}
	m.ApagarEmpresa(1)
	if _, err := os.Stat(filepath.Join(m.pasta, "1")); err == nil {
		t.Fatal("a pasta da empresa apagada ficou")
	}
	if !existeCopia(m, 2, 0) || !existeCopia(m, 2, 1) {
		t.Fatal("a pasta de outra empresa foi mexida")
	}
	if want := 2 * int64(len(pngDe(100, 7))); m.total() != want {
		t.Fatalf("total = %d, queria %d", m.total(), want)
	}
	// Sem cópia no índice, o pedido busca de novo (4 antes + 1 agora = 5 pedidos).
	if _, err := m.Imagem(t.Context(), 1, 4, 0, 0); err != nil || f.pedidos.Load() != 5 {
		t.Fatalf("a empresa apagada não buscou de novo: %v, %d pedidos", err, f.pedidos.Load())
	}
	var nulo *Mapa
	nulo.ApagarEmpresa(1) // não derruba
}

// Quando a pasta da empresa apagada não sai do disco, o log diz só o motivo e a empresa: nem o erro nem o caminho, que
// levariam o z, o x e o y.
func TestMapa_ApagarEmpresaQueFalhaVaiAoLog(t *testing.T) {
	log := capturarLog(t)
	f := novoFora(t, umPNG(""))
	pasta := filepath.Join(t.TempDir(), "mapa")
	m := novoMapa(t, f, relogio(), pasta, 0)
	if _, err := m.Imagem(t.Context(), 7, 17, 12345, 54321); err != nil {
		t.Fatal(err)
	}
	// A pasta das cópias vira um arquivo: a pasta da empresa não tem como sair, nem para o root.
	if err := os.RemoveAll(pasta); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(pasta, []byte("x"), 0o600); err != nil {
		t.Fatal(err)
	}
	antes := len(log.todas())
	m.ApagarEmpresa(7)
	linhas := log.todas()[antes:]
	if len(linhas) != 1 || linhas[0] != "mapa: não apaguei as cópias de uma empresa apagada motivo=disco empresa=7" {
		t.Fatalf("log = %q; queria uma linha só com o motivo e a empresa", linhas)
	}
}

// soltarNoFim solta os pedidos presos no servidor de fora, uma vez só: no meio do teste, ou no fim dele, antes de o
// servidor fechar (o Close espera os pedidos que estão nele).
func soltarNoFim(t *testing.T, f *fora) func() {
	t.Helper()
	soltar := sync.OnceFunc(func() { close(f.segurar) })
	t.Cleanup(soltar)
	return soltar
}

// No máximo 4 buscas de fora andam juntas, somando as empresas: as outras esperam a vez e saem depois.
func TestMapa_QuatroBuscasJuntas(t *testing.T) {
	f := novoFora(t, umPNG(""))
	f.segurar = make(chan struct{})
	soltar := soltarNoFim(t, f)
	m := novoMapa(t, f, relogio(), "", 0)
	erros := make(chan error, 10)
	for i := range 10 {
		go func() {
			_, err := m.Imagem(t.Context(), int64(1+i%2), 4, i, 0) // duas empresas
			erros <- err
		}()
	}
	for range 4 {
		<-f.chegaram
	}
	time.Sleep(200 * time.Millisecond) // dá tempo de uma quinta chegar, se ela pudesse
	if n := f.pedidos.Load(); n != 4 {
		t.Fatalf("pedidos no servidor de fora com ele parado = %d, queria 4", n)
	}
	soltar()
	for range 10 {
		if err := <-erros; err != nil {
			t.Fatal(err)
		}
	}
	if n := f.pedidos.Load(); n != 10 {
		t.Fatalf("pedidos = %d, queria 10: as que esperaram a vez também saem", n)
	}
	if n := f.maxAbertos.Load(); n != 4 {
		t.Fatalf("o máximo de pedidos abertos de uma vez = %d, queria 4", n)
	}
}

// A busca que esperava a vez não vai para fora quando uma das que andavam falha nesse meio tempo: a pausa de 30 s vale
// também para ela.
func TestMapa_PausaValeParaQuemEsperavaAVez(t *testing.T) {
	f := novoFora(t, func(w http.ResponseWriter, r *http.Request) { http.Error(w, "x", 500) })
	f.segurar = make(chan struct{})
	soltar := soltarNoFim(t, f)
	m := novoMapa(t, f, relogio(), "", 0)
	erros := make(chan error, 5)
	for x := range 5 {
		go func() {
			_, err := m.Imagem(t.Context(), 1, 4, x, 0)
			erros <- err
		}()
	}
	for range 4 {
		<-f.chegaram
	}
	time.Sleep(100 * time.Millisecond) // a quinta já espera a vez
	soltar()                           // as quatro falham, e a pausa começa
	for range 5 {
		if err := <-erros; !errors.Is(err, ErrIndisponivel) {
			t.Fatalf("erro = %v; queria ErrIndisponivel", err)
		}
	}
	if n := f.pedidos.Load(); n != 4 {
		t.Fatalf("pedidos ao servidor de fora = %d, queria 4: a quinta foi para fora na pausa", n)
	}
}

// No máximo 600 buscas de fora por minuto, somando as empresas, no relógio do Mapa. Além disso, a imagem sem cópia que
// vale sai vencida, se houver, ou dá ErrIndisponivel, na hora e sem ir para fora, e a pausa de 30 s não começa.
func TestMapa_SeiscentasBuscasPorMinuto(t *testing.T) {
	rel := relogio()
	f := novoFora(t, umPNG("")) // a validade é a mínima, 7 dias
	m := novoMapa(t, f, rel, "", 0)
	ctx := t.Context()
	if _, err := m.Imagem(ctx, 1, 10, 0, 0); err != nil { // uma cópia que vai vencer
		t.Fatal(err)
	}
	rel.Avancar(8 * 24 * time.Hour) // ela venceu, e o minuto da busca dela já passou
	// 600 imagens diferentes no mesmo minuto, de duas empresas: todas vão para fora.
	for i := range 600 {
		if _, err := m.Imagem(ctx, int64(1+i%2), 10, 1+i, 0); err != nil {
			t.Fatalf("imagem %d: %v", i+1, err)
		}
	}
	antes := f.pedidos.Load()
	if antes != 601 {
		t.Fatalf("pedidos = %d, queria 601", antes)
	}
	rel.Avancar(59 * time.Second)
	if _, err := m.Imagem(ctx, 2, 10, 0, 1); !errors.Is(err, ErrIndisponivel) {
		t.Fatalf("a 601ª imagem diferente do minuto: %v; queria ErrIndisponivel", err)
	}
	if b, err := m.Imagem(ctx, 1, 10, 0, 0); err != nil || !bytes.Equal(b, pngDe(100, 7)) {
		t.Fatalf("a vencida além do limite: %v; queria a cópia vencida", err)
	}
	if n := f.pedidos.Load(); n != antes {
		t.Fatalf("pedidos = %d, queria %d: além do limite, nada vai para fora", n, antes)
	}
	// Um minuto depois das 600 a busca volta. Se o limite tivesse começado a pausa (na 601ª, 2 s antes), ela ainda
	// duraria 28 s.
	rel.Avancar(2 * time.Second)
	if _, err := m.Imagem(ctx, 2, 10, 0, 1); err != nil || f.pedidos.Load() != antes+1 {
		t.Fatalf("um minuto depois: %v, %d pedidos novos; queria buscar de fora", err, f.pedidos.Load()-antes)
	}
}

const textoBloqueio = "Access denied. See https://operations.osmfoundation.org/policies/tiles/"

// bloqueada é a resposta do OpenStreetMap a um servidor que ele bloqueia: 200 com um PNG de verdade e o X-Blocked.
func bloqueada(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("X-Blocked", textoBloqueio)
	w.Header().Set("Cache-Control", "no-cache")
	w.Header().Set("Content-Type", "image/png")
	w.Write(pngDe(100, 9))
}

func TestMapa_ImagemBloqueadaNaoViraCopia(t *testing.T) {
	rel := relogio()
	livre := atomic.Bool{}
	f := novoFora(t, func(w http.ResponseWriter, r *http.Request) {
		if livre.Load() {
			umPNG("")(w, r)
			return
		}
		bloqueada(w, r)
	})
	m := novoMapa(t, f, rel, "", 0)
	ctx := t.Context()
	if _, err := m.Imagem(ctx, 1, 4, 1, 1); !errors.Is(err, ErrIndisponivel) {
		t.Fatalf("bloqueada: %v", err)
	}
	if _, err := os.Stat(filepath.Join(m.pasta, "1", "4", "1", "1.png")); err == nil {
		t.Fatal("guardou a imagem bloqueada")
	}
	if m.total() != 0 {
		t.Fatalf("total = %d; queria 0", m.total())
	}
	// Dentro dos 30 s a pausa vale: o servidor de fora não é procurado.
	rel.Avancar(29 * time.Second)
	if _, err := m.Imagem(ctx, 1, 4, 1, 1); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != 1 {
		t.Fatalf("na pausa: %v, %d pedidos", err, f.pedidos.Load())
	}
	// Passada a pausa, com o bloqueio fora, a imagem vem e vira cópia.
	livre.Store(true)
	rel.Avancar(2 * time.Second)
	b, err := m.Imagem(ctx, 1, 4, 1, 1)
	if err != nil || !bytes.Equal(b, pngDe(100, 7)) || f.pedidos.Load() != 2 {
		t.Fatalf("depois da pausa: %v, %d pedidos", err, f.pedidos.Load())
	}
	if m.total() != int64(len(pngDe(100, 7))) {
		t.Fatalf("total = %d", m.total())
	}
}

func TestMapa_ImagemBloqueadaEntregaACopiaVencida(t *testing.T) {
	rel := relogio()
	bloqueio := atomic.Bool{}
	f := novoFora(t, func(w http.ResponseWriter, r *http.Request) {
		if bloqueio.Load() {
			bloqueada(w, r)
			return
		}
		umPNG("")(w, r)
	})
	m := novoMapa(t, f, rel, "", 0)
	ctx := t.Context()
	if _, err := m.Imagem(ctx, 1, 4, 1, 1); err != nil {
		t.Fatal(err)
	}
	rel.Avancar(8 * 24 * time.Hour)
	bloqueio.Store(true)
	b, err := m.Imagem(ctx, 1, 4, 1, 1)
	if err != nil || !bytes.Equal(b, pngDe(100, 7)) || f.pedidos.Load() != 2 {
		t.Fatalf("vencida com o bloqueio: %v, %d pedidos", err, f.pedidos.Load())
	}
	arq := filepath.Join(m.pasta, "1", "4", "1", "1.png")
	if dados, _ := os.ReadFile(arq); !bytes.Equal(dados, pngDe(100, 7)) {
		t.Fatal("a cópia vencida foi trocada pela imagem bloqueada")
	}
	if m.total() != int64(len(pngDe(100, 7))) {
		t.Fatalf("total = %d", m.total())
	}
}

func TestMapa_BloqueadaVaiAoLogSemCoordenada(t *testing.T) {
	log := capturarLog(t)
	f := novoFora(t, bloqueada)
	m := novoMapa(t, f, relogio(), "", 0)
	if _, err := m.Imagem(t.Context(), 1, 17, 12345, 54321); !errors.Is(err, ErrIndisponivel) {
		t.Fatal(err)
	}
	linhas := log.todas()
	if len(linhas) != 1 || !strings.Contains(linhas[0], "motivo=bloqueado") {
		t.Fatalf("linhas = %q", linhas)
	}
	for _, s := range []string{"17", "12345", "54321", "127.0.0.1", "Access denied", "osmfoundation", "X-Blocked"} {
		if strings.Contains(linhas[0], s) {
			t.Fatalf("a linha do log %q leva %q", linhas[0], s)
		}
	}
}
