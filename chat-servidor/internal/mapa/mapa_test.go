package mapa

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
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
}

func novoFora(t *testing.T, resposta func(w http.ResponseWriter, r *http.Request)) *fora {
	t.Helper()
	f := &fora{resposta: resposta, chegaram: make(chan struct{}, 100)}
	f.srv = httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		f.pedidos.Add(1)
		f.mu.Lock()
		f.agentes = append(f.agentes, r.Header.Get("User-Agent"))
		f.caminhos = append(f.caminhos, r.URL.Path)
		seg := f.segurar
		f.mu.Unlock()
		f.chegaram <- struct{}{}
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

func relogio() *tempo.Teste { return tempo.NovoTeste(time.Date(2026, 11, 4, 12, 0, 0, 0, time.UTC)) }

func TestMapa_BuscaGuardaEReusa(t *testing.T) {
	f := novoFora(t, umPNG("public, max-age=3600"))
	m := novoMapa(t, f, relogio(), "", 0)
	ctx := t.Context()
	a, err := m.Imagem(ctx, 5, 10, 12)
	if err != nil || !bytes.Equal(a, pngDe(100, 7)) {
		t.Fatalf("1ª: %v, %d bytes", err, len(a))
	}
	b, err := m.Imagem(ctx, 5, 10, 12)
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
	if _, err := os.Stat(filepath.Join(m.pasta, "5", "10", "12.png")); err != nil {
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
	a, err := m.Imagem(ctx, 3, 1, 1)
	if err != nil {
		t.Fatal(err)
	}
	// Com 6 dias ainda vale: não pede de novo (o mínimo de 7 dias).
	rel.Avancar(6 * 24 * time.Hour)
	if _, err := m.Imagem(ctx, 3, 1, 1); err != nil || f.pedidos.Load() != 1 {
		t.Fatalf("com 6 dias: %v, %d pedidos", err, f.pedidos.Load())
	}
	// Passados 8 dias a cópia venceu, o servidor de fora está fora do ar: a vencida sai assim mesmo.
	rel.Avancar(2 * 24 * time.Hour)
	ok.Store(false)
	b, err := m.Imagem(ctx, 3, 1, 1)
	if err != nil || !bytes.Equal(a, b) {
		t.Fatalf("vencida com o de fora fora do ar: %v", err)
	}
	if f.pedidos.Load() != 2 {
		t.Fatalf("pedidos = %d, queria 2 (uma tentativa de buscar de novo)", f.pedidos.Load())
	}
	// Sem cópia nenhuma: ErrIndisponivel.
	if _, err := m.Imagem(ctx, 3, 2, 2); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != 2 {
		t.Fatalf("sem cópia: %v", err)
	}
	// De volta ao ar: a vencida é buscada de novo e a cópia nova vale.
	ok.Store(true)
	rel.Avancar(31 * time.Second) // passada a pausa depois da falha
	if _, err := m.Imagem(ctx, 3, 1, 1); err != nil || f.pedidos.Load() != 3 {
		t.Fatalf("de volta: %v, %d pedidos", err, f.pedidos.Load())
	}
	if _, err := m.Imagem(ctx, 3, 1, 1); err != nil || f.pedidos.Load() != 3 {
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
			if _, err := m.Imagem(t.Context(), 1, 0, 0); err != nil {
				t.Fatal(err)
			}
			rel.Avancar(time.Duration(c.dias*24)*time.Hour - time.Minute)
			m.Imagem(t.Context(), 1, 0, 0)
			if f.pedidos.Load() != 1 {
				t.Fatalf("pediu de novo antes de %v dias", c.dias)
			}
			rel.Avancar(2 * time.Minute)
			m.Imagem(t.Context(), 1, 0, 0)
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
			if _, err := m.Imagem(t.Context(), 2, 1, 1); !errors.Is(err, ErrIndisponivel) {
				t.Fatalf("erro = %v", err)
			}
			if _, err := os.Stat(filepath.Join(m.pasta, "2", "1", "1.png")); err == nil {
				t.Fatal("guardou uma resposta ruim")
			}
		})
	}
	t.Run("exatamente 2MiB passa", func(t *testing.T) {
		f := novoFora(t, func(w http.ResponseWriter, r *http.Request) { w.Write(pngDe(2<<20-8, 1)) })
		m := novoMapa(t, f, relogio(), "", 0)
		if b, err := m.Imagem(t.Context(), 2, 1, 1); err != nil || len(b) != 2<<20 {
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
			b, err := m.Imagem(t.Context(), 4, 3, 3)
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
		if _, err := m.Imagem(ctx, 4, x, 0); err != nil {
			t.Fatal(err)
		}
	}
	if m.total() != 1000 {
		t.Fatalf("total = %d", m.total())
	}
	// Usa de novo a 0 (a mais velha): ela passa a ser a mais recente.
	rel.Avancar(time.Second)
	if _, err := m.Imagem(ctx, 4, 0, 0); err != nil {
		t.Fatal(err)
	}
	// A 11ª passa de 1000: saem as menos usadas até 900 (90%).
	rel.Avancar(time.Second)
	if _, err := m.Imagem(ctx, 4, 10, 0); err != nil {
		t.Fatal(err)
	}
	if m.total() > 900 {
		t.Fatalf("total = %d depois de passar do limite; queria até 900", m.total())
	}
	existe := func(x int) bool {
		_, err := os.Stat(filepath.Join(m.pasta, "4", fmt.Sprint(x), "0.png"))
		return err == nil
	}
	// Saíram a 1 e a 2 (as menos usadas); a 0 ficou, porque foi usada de novo, e a 10 também.
	if existe(1) || existe(2) || !existe(0) || !existe(10) || !existe(3) {
		t.Fatalf("saiu a imagem errada: 0=%v 1=%v 2=%v 3=%v 10=%v", existe(0), existe(1), existe(2), existe(3), existe(10))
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
		if _, err := m.Imagem(t.Context(), 4, x, 0); err != nil {
			t.Fatal(err)
		}
	}
	rel.Avancar(time.Second)
	if _, err := m.Imagem(t.Context(), 4, 0, 0); err != nil { // a 0 é a mais usada agora
		t.Fatal(err)
	}
	// Um resto de gravação que não terminou.
	resto := filepath.Join(pasta, "4", "0", ".tmp-12345")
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
	if _, err := m2.Imagem(t.Context(), 4, 1, 0); err != nil || f.pedidos.Load() != 3 {
		t.Fatalf("a cópia não valeu depois de reiniciar: %v, %d pedidos", err, f.pedidos.Load())
	}
	// A validade também ficou: com 10 dias e um minuto, vence.
	rel.Avancar(10*24*time.Hour + time.Minute)
	if _, err := m2.Imagem(t.Context(), 4, 2, 0); err != nil || f.pedidos.Load() != 4 {
		t.Fatalf("a validade não ficou: %v, %d pedidos", err, f.pedidos.Load())
	}
	// A ordem do uso também: a 1 foi usada depois de reiniciar, a 0 antes e a 2 acaba de ser buscada. Estoura o
	// limite de 1000 com 8 imagens novas: a mais velha (a 0) sai primeiro.
	m3 := novoMapa(t, f, rel, pasta, 400)
	rel.Avancar(time.Second)
	if _, err := m3.Imagem(t.Context(), 4, 9, 9); err != nil {
		t.Fatal(err)
	}
	if _, err := os.Stat(filepath.Join(pasta, "4", "0", "0.png")); err == nil {
		t.Fatal("a menos usada devia ter saído primeiro")
	}
}

func TestMapa_ForaDoMapa(t *testing.T) {
	f := novoFora(t, umPNG(""))
	m := novoMapa(t, f, relogio(), "", 0)
	casos := [][3]int{{20, 0, 0}, {-1, 0, 0}, {3, 8, 0}, {3, 0, 8}, {0, 1, 0}, {0, 0, 1}, {3, -1, 0},
		{3, 0, -1}, {19, 1 << 19, 0}}
	for _, c := range casos {
		if _, err := m.Imagem(t.Context(), c[0], c[1], c[2]); !errors.Is(err, ErrForaDoMapa) {
			t.Errorf("%v: erro = %v", c, err)
		}
	}
	for _, c := range [][3]int{{0, 0, 0}, {3, 7, 7}, {19, 1<<19 - 1, 1<<19 - 1}} {
		if _, err := m.Imagem(t.Context(), c[0], c[1], c[2]); err != nil {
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
	b, err := m.Imagem(t.Context(), 5, 1, 1)
	if err != nil || !bytes.HasPrefix(b, []byte("\x89PNG\r\n\x1a\n")) {
		t.Fatalf("%v, %d bytes", err, len(b))
	}
	if _, err := m.Imagem(t.Context(), 5, 99, 1); !errors.Is(err, ErrForaDoMapa) {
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
	f := novoFora(t, func(w http.ResponseWriter, r *http.Request) { http.Error(w, "x", 500) })
	m := novoMapa(t, f, relogio(), "", 0)
	_, err := m.Imagem(t.Context(), 17, 12345, 54321)
	if !errors.Is(err, ErrIndisponivel) {
		t.Fatal(err)
	}
	for _, s := range []string{"12345", "54321", "17/", "127.0.0.1"} {
		if strings.Contains(err.Error(), s) {
			t.Fatalf("o erro %q leva %q", err, s)
		}
	}
	_, err = m.Imagem(t.Context(), 17, 999999999, 1)
	if !errors.Is(err, ErrForaDoMapa) || strings.Contains(err.Error(), "999999999") {
		t.Fatalf("erro = %v", err)
	}
}

func TestMapa_CancelarNaoDerrubaOsOutros(t *testing.T) {
	f := novoFora(t, umPNG(""))
	f.segurar = make(chan struct{})
	m := novoMapa(t, f, relogio(), "", 0)
	ctx1, cancela := context.WithCancel(t.Context())
	fim := make(chan error, 1)
	go func() { _, err := m.Imagem(ctx1, 4, 1, 1); fim <- err }()
	<-f.chegaram
	outro := make(chan error, 1)
	go func() { _, err := m.Imagem(t.Context(), 4, 1, 1); outro <- err }()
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
	if _, err := m.Imagem(ctx, 4, 1, 1); err != nil {
		t.Fatal(err)
	}
	rel.Avancar(8 * 24 * time.Hour)
	ok.Store(false)
	antes := f.pedidos.Load()

	if _, err := m.Imagem(ctx, 4, 2, 2); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != antes+1 {
		t.Fatalf("A: %v, %d pedidos", err, f.pedidos.Load()-antes)
	}
	rel.Avancar(29 * time.Second)
	if _, err := m.Imagem(ctx, 4, 3, 3); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != antes+1 {
		t.Fatalf("B na pausa: %v, %d pedidos", err, f.pedidos.Load()-antes)
	}
	if b, err := m.Imagem(ctx, 4, 1, 1); err != nil || !bytes.Equal(b, pngDe(100, 7)) || f.pedidos.Load() != antes+1 {
		t.Fatalf("vencida na pausa: %v, %d pedidos", err, f.pedidos.Load()-antes)
	}
	rel.Avancar(2 * time.Second) // +31 s
	if _, err := m.Imagem(ctx, 4, 3, 3); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != antes+2 {
		t.Fatalf("depois da pausa: %v, %d pedidos", err, f.pedidos.Load()-antes)
	}
	// A nova falha começa outra pausa.
	if _, err := m.Imagem(ctx, 4, 5, 5); !errors.Is(err, ErrIndisponivel) || f.pedidos.Load() != antes+2 {
		t.Fatalf("outra pausa: %v, %d pedidos", err, f.pedidos.Load()-antes)
	}
}
