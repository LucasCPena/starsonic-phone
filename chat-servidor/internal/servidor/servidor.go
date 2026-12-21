// Package servidor põe o chat no ar: monta a API e a página de administração, abre o banco e
// os arquivos, tranca tudo com o certificado do Let's Encrypt (autocert) e desliga com calma.
// O modo de teste faz o mesmo em HTTP, só no 127.0.0.1 ou no [::1].
package servidor

import (
	"context"
	"crypto/tls"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"net/http"
	"net/url"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"

	"golang.org/x/crypto/acme/autocert"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/admin"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/agenda"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/api"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/armazem"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/eventos"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/localizacao"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/mapa"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/pagina"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/reunioes"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tarefas"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/video"
)

// ErroModoTeste é o erro do RodarTeste com um endereço que não é local.
var ErroModoTeste = errors.New("o modo de teste só escuta em 127.0.0.1 ou [::1]")

// Os prazos de leitura e de escrita de cada pedido (R32 e R34). O servidor da 443 não tem
// ReadTimeout nem WriteTimeout, por causa dos envios e dos downloads: o tempo fica nas rotas.
// São variáveis para os testes poderem encurtar.
var (
	prazoArquivos = 5 * time.Minute // o envio, o download e a miniatura
	prazoGeral    = time.Minute     // o resto da API, a página e a raiz
)

const (
	prazoCabecalhos = 10 * time.Second
	prazoOcioso     = 120 * time.Second
	prazoDesligar   = 10 * time.Second

	hsts = "max-age=31536000"

	// maxBytesDoMapa é quanto as cópias das imagens do mapa podem ocupar no disco.
	maxBytesDoMapa = 1 << 30
)

// Deps é o que a montagem usa. O Hub é um só, da API e da página.
type Deps struct {
	Banco   *banco.Banco
	Hub     *eventos.Hub
	Armazem *armazem.Armazem
	Origens []string
	Teste   bool // o modo de teste é HTTP: os cookies da página vão sem o Secure
	// Gerente é o das reuniões: o da API, o da página e o da administração, que o exige.
	Gerente *reunioes.Gerente
	// Base é o começo do link das reuniões, sem a barra do fim: https:// mais o hostPublico em produção, e http://
	// mais o endereço em que o chat escuta no modo de teste.
	Base string
	// Localizacao é o serviço da localização dos motoristas: o da API e o da página de administração.
	Localizacao *localizacao.Servico
	// Mapa serve as imagens do mapa pela API. Nil: a rota das imagens não existe.
	Mapa *mapa.Mapa
	// Agenda é o leitor das planilhas de contatos das empresas: o da página de administração. Nil: a página não
	// tem a lista de contatos.
	Agenda *agenda.Leitor
	// Aviso leva o aviso do iPhone à Apple. Nil: nenhum aviso do iPhone sai.
	Aviso api.Avisos
	// Contexto é a vida da fila dos avisos do iPhone na API. Nil: context.Background().
	Contexto context.Context
}

// Montar monta o servidor: a API em /api/v1/, a página de administração em /admin/, e a raiz
// que leva para ela. Cada pedido recebe os prazos de leitura e de escrita da sua rota.
func Montar(d Deps) http.Handler {
	h, _, _ := montar(d)
	return h
}

// montar também devolve a contagem dos WebSockets abertos (os eventos do app e os canais da página): o desligamento
// espera por eles, porque o http.Server.Shutdown não espera uma conexão sequestrada. E devolve o conjunto dos canais
// da página, que o desligamento fecha com 1001 (o hub faz isso com os eventos).
func montar(d Deps) (http.Handler, *sync.WaitGroup, *api.Canais) {
	mux := http.NewServeMux()
	canais := api.NovosCanais()
	mux.Handle("/api/v1/", api.Novo(api.Deps{Banco: d.Banco, Hub: d.Hub, Armazem: d.Armazem, Origens: d.Origens,
		Gerente: d.Gerente, Base: d.Base, Canais: canais, Localizacao: d.Localizacao, Mapa: d.Mapa,
		Aviso: d.Aviso, Contexto: d.Contexto}))
	mux.Handle("/admin/", registrarAdmin(admin.Novo(admin.Deps{Banco: d.Banco, Hub: d.Hub, Armazem: d.Armazem, Teste: d.Teste,
		Gerente: d.Gerente, Base: d.Base, Localizacao: d.Localizacao, Mapa: d.Mapa,
		Agenda: d.Agenda})))
	// A página das reuniões não passa pelo registrarAdmin: o código do link vai no caminho e não vai para o log.
	// As origens a mais para mostrar a página dentro de si só valem no modo de teste: fora dele, o d.Origens é o do CORS
	// do config, e só o app (pagina.OrigemDoApp) pode emoldurar a página.
	var origensDaMoldura []string
	if d.Teste {
		origensDaMoldura = d.Origens
	}
	mux.Handle("/r/", pagina.Novo(pagina.Deps{Video: func() string { return videoDe(d.Gerente) }, OrigemCanal: origemCanal(d.Base),
		OrigensDoApp: origensDaMoldura}))
	mux.HandleFunc("GET /{$}", func(w http.ResponseWriter, r *http.Request) {
		http.Redirect(w, r, "/admin/", http.StatusFound)
	})
	sockets := &sync.WaitGroup{}
	return comPrazos(contarSockets(mux, sockets)), sockets, canais
}

// videoDe é o WSS do vídeo de agora; sem gerente ou sem vídeo ligado, "".
func videoDe(g *reunioes.Gerente) string {
	if g == nil {
		return ""
	}
	if v := g.Video(); v != nil {
		return v.WSS()
	}
	return ""
}

// origemCanal troca o esquema do Base pelo do WebSocket: https vira wss, http vira ws.
func origemCanal(base string) string {
	if resto, ok := strings.CutPrefix(base, "https://"); ok {
		return "wss://" + resto
	}
	if resto, ok := strings.CutPrefix(base, "http://"); ok {
		return "ws://" + resto
	}
	return ""
}

// ehEventos diz se o pedido é um WebSocket de longa vida: o dos eventos do app ou o canal da página (para contá-lo
// no desligamento).
func ehEventos(r *http.Request) bool {
	return r.Method == http.MethodGet && (r.URL.Path == "/api/v1/eventos" || r.URL.Path == "/api/v1/pagina/canal")
}

// comPrazos põe os prazos de leitura e de escrita do pedido antes do manipulador: 5 min em
// /api/v1/arquivos, 1 min em todo o resto, o GET /api/v1/eventos também (R34). Quando o
// pedido vira WebSocket, o Go zera os prazos da conexão no Hijack, e ela fica aberta; o
// TestPrazos_WebSocketSobreviveAoPrazo guarda esse comportamento do Go.
func comPrazos(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		prazo := prazoGeral
		if r.URL.Path == "/api/v1/arquivos" || strings.HasPrefix(r.URL.Path, "/api/v1/arquivos/") {
			prazo = prazoArquivos
		}
		rc := http.NewResponseController(w)
		fim := time.Now().Add(prazo)
		rc.SetReadDeadline(fim)  // sem suporte (um gravador de teste): fica sem prazo
		rc.SetWriteDeadline(fim) // idem
		next.ServeHTTP(w, r)
	})
}

// contarSockets conta os pedidos do WebSocket até o manipulador voltar.
func contarSockets(next http.Handler, n *sync.WaitGroup) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if ehEventos(r) {
			n.Add(1)
			defer n.Done()
		}
		next.ServeHTTP(w, r)
	})
}

// registrarAdmin anota o pedido da página no log, no mesmo formato do log da API: o método,
// o padrão da rota, o status e o tempo. Nunca o caminho, a query string, um campo de
// formulário nem o corpo (a entrada leva a senha).
func registrarAdmin(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		inicio := time.Now()
		g := &gravador{ResponseWriter: w}
		next.ServeHTTP(g, r)
		padrao := r.Pattern // o ServeMux da página preenche no próprio r
		if padrao == "" {
			padrao = "-"
		}
		status := g.status
		if status == 0 {
			status = http.StatusOK
		}
		slog.Info("pedido", "metodo", r.Method, "rota", padrao, "status", status,
			"ms", time.Since(inicio).Milliseconds())
	})
}

type gravador struct {
	http.ResponseWriter
	status int
}

func (g *gravador) WriteHeader(status int) {
	if g.status == 0 {
		g.status = status
	}
	g.ResponseWriter.WriteHeader(status)
}

func (g *gravador) Write(b []byte) (int, error) {
	if g.status == 0 {
		g.status = http.StatusOK
	}
	return g.ResponseWriter.Write(b)
}

func (g *gravador) Unwrap() http.ResponseWriter { return g.ResponseWriter }

// producao põe o Strict-Transport-Security em toda resposta por HTTPS.
func producao(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Strict-Transport-Security", hsts)
		next.ServeHTTP(w, r)
	})
}

// gerenciador é o autocert: só o Endereco recebe certificado, e o cache fica em
// <dados>/certificados.
func gerenciador(c Config) *autocert.Manager {
	return &autocert.Manager{
		Prompt:     autocert.AcceptTOS,
		Cache:      autocert.DirCache(filepath.Join(c.Dados, "certificados")),
		HostPolicy: autocert.HostWhitelist(c.Endereco),
	}
}

// redirecionador é o manipulador da porta 80: atende ao desafio do certificado
// (/.well-known/acme-challenge/) e manda o resto, com o caminho e a query, para o HTTPS de
// host com 301. host é o Endereco, com a porta pública quando ela não é a 443 (veja
// hostPublico). O Host do pedido não conta: o destino é sempre o da configuração.
//
// Com cv (o "certificadoDoVideo"), o desafio do certificado do nome do vídeo vai primeiro para a VM do
// vídeo (veja repassarDesafioDoVideo); tudo o mais segue como está.
func redirecionador(m *autocert.Manager, host string, cv *CertificadoDoVideo) http.Handler {
	padrao := m.HTTPHandler(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		// Montado por partes: um alvo como "a:@evil.example/x" não pode mudar o host.
		destino := url.URL{Scheme: "https", Host: host, Path: r.URL.Path, RawPath: r.URL.RawPath, RawQuery: r.URL.RawQuery}
		// Sem cache: o destino muda quando a porta pública muda, e um 301 guardado no navegador
		// levaria para a porta velha.
		w.Header().Set("Cache-Control", "no-store")
		http.Redirect(w, r, destino.String(), http.StatusMovedPermanently)
	}))
	if cv == nil {
		return padrao
	}
	return repassarDesafioDoVideo(cv, padrao)
}

// hostPublico é o Endereco como se chega nele de fora: sozinho na porta 443 (ou sem porta na
// configuração), e com a porta quando o roteador traduz outra para a 443, como em
// chat.exemplo.com.br:8443.
func hostPublico(c Config) string {
	if c.Porta == 0 || c.Porta == portaPadrao {
		return c.Endereco
	}
	return net.JoinHostPort(c.Endereco, strconv.Itoa(c.Porta))
}

// novoHTTP é um http.Server com os tempos de cabeçalhos e de conexão parada. Não tem
// ReadTimeout nem WriteTimeout: no servidor da 443 eles valem por rota (comPrazos).
func novoHTTP(addr string, h http.Handler) *http.Server {
	return &http.Server{
		Addr:              addr,
		Handler:           h,
		ReadHeaderTimeout: prazoCabecalhos,
		IdleTimeout:       prazoOcioso,
	}
}

// servico é um http.Server e a função que o serve até ele fechar.
type servico struct {
	srv    *http.Server
	servir func() error
}

// Os endereços de produção.
const (
	enderecoHTTPS = ":443"
	enderecoHTTP  = ":80"
)

// servidoresProducao monta os dois servidores de produção, sem abrir porta: o da 443 (HTTPS,
// com o certificado do Let's Encrypt e o HSTS) e o da 80 (o desafio do certificado e o
// redirecionamento). O da 80 não serve WebSocket nem corpo grande, e por isso tem prazo de
// leitura e de escrita de uma vez, o prazo geral.
func servidoresProducao(c Config, h http.Handler) (https, http80 *http.Server) {
	m := gerenciador(c)
	https = novoHTTP(enderecoHTTPS, producao(h))
	https.TLSConfig = m.TLSConfig()
	https.TLSConfig.MinVersion = tls.VersionTLS12
	http80 = novoHTTP(enderecoHTTP, redirecionador(m, hostPublico(c), c.CertificadoDoVideo))
	http80.ReadTimeout = prazoGeral
	http80.WriteTimeout = prazoGeral
	return https, http80
}

// escutarTodos abre todas as portas, ou nenhuma: se uma falha, fecha as que já abriu e
// devolve o erro.
func escutarTodos(enderecos ...string) ([]net.Listener, error) {
	var abertas []net.Listener
	for _, e := range enderecos {
		l, err := net.Listen("tcp", e)
		if err != nil {
			for _, a := range abertas {
				a.Close()
			}
			return nil, fmt.Errorf("servidor: escutar em %s: %w", e, err)
		}
		abertas = append(abertas, l)
	}
	return abertas, nil
}

// Rodar põe o servidor no ar em produção: HTTPS na 443, com o certificado do Let's Encrypt, e
// a porta 80 só para o desafio e o redirecionamento. As duas portas abrem antes de qualquer
// coisa começar. Volta quando o ctx acaba (sem erro) ou quando um dos servidores falha.
func Rodar(ctx context.Context, c Config) error {
	if c.Endereco == "" || c.Dados == "" {
		return errors.New("servidor: faltam o endereço e a pasta de dados")
	}
	ls, err := escutarTodos(enderecoHTTPS, enderecoHTTP)
	if err != nil {
		return err
	}
	defer func() { // fecha de novo as que o Shutdown já fechou: sem efeito
		for _, l := range ls {
			l.Close()
		}
	}()
	return rodar(ctx, c, false, "https://"+hostPublico(c), func(h http.Handler) []servico {
		https, http80 := servidoresProducao(c, h)
		return []servico{
			{https, func() error { return https.ServeTLS(ls[0], "", "") }},
			{http80, func() error { return http80.Serve(ls[1]) }},
		}
	})
}

// ValidarEscutar confere o endereço do modo de teste: o host tem de ser exatamente 127.0.0.1
// ou ::1. Senão, devolve o ErroModoTeste.
func ValidarEscutar(escutar string) error {
	host, _, err := net.SplitHostPort(escutar)
	if err != nil || (host != "127.0.0.1" && host != "::1") {
		return ErroModoTeste
	}
	return nil
}

// RodarTeste põe o servidor no ar em HTTP, só no 127.0.0.1 ou no [::1], com a pasta
// c.Dados. Não usa o certificado.
func RodarTeste(ctx context.Context, c Config, escutar string) error {
	if err := ValidarEscutar(escutar); err != nil {
		return err
	}
	if c.Dados == "" {
		return errors.New("servidor: falta a pasta de dados")
	}
	l, err := net.Listen("tcp", escutar)
	if err != nil {
		return fmt.Errorf("servidor: escutar em %s: %w", escutar, err)
	}
	return servirTeste(ctx, c, l)
}

// servirTeste é o RodarTeste sobre um listener que já existe. Fecha o listener em qualquer
// saída, também quando o banco não abre.
func servirTeste(ctx context.Context, c Config, l net.Listener) error {
	defer l.Close()
	return rodar(ctx, c, true, "http://"+l.Addr().String(), func(h http.Handler) []servico {
		srv := novoHTTP(l.Addr().String(), h)
		return []servico{{srv, func() error { return srv.Serve(l) }}}
	})
}

// ligarVideo liga o gerente ao servidor de vídeo guardado no banco, se houver um. Um que não vale (o endereço ou a
// chave) ou que não se lê deixa o gerente sem vídeo: o chat sobe do mesmo jeito, e o entrar das reuniões dá
// 503 servidorVideo (spec 11.1, item 1). O log leva só um código, nunca o endereço nem a chave.
func ligarVideo(ctx context.Context, b *banco.Banco, g *reunioes.Gerente, teste bool) {
	cfg, err := b.ConfigReunioes(ctx)
	if err != nil {
		slog.Warn("reunioes: não li o servidor de vídeo guardado", "erro", "banco")
		return
	}
	if cfg.Endereco == "" || cfg.Chave == "" {
		return
	}
	cliente, err := video.NovoCliente(cfg.Endereco, cfg.Chave, teste)
	if err != nil {
		slog.Warn("reunioes: o servidor de vídeo guardado não vale", "erro", "invalido")
		return
	}
	g.Ligar(cliente)
}

// rodar abre o banco e os arquivos, monta o servidor, sobe os servicos e espera o ctx acabar
// ou um deles falhar. base é o começo do link das reuniões. Depois desliga com calma: os servidores (Shutdown, até 10 s) e os
// WebSockets (1001) e, quando as tarefas também voltaram, o banco, que fecha por último. Um
// desligamento pelo ctx não é erro.
func rodar(ctx context.Context, c Config, teste bool, base string, servicos func(http.Handler) []servico) (erro error) {
	b, err := banco.Abrir(filepath.Join(c.Dados, banco.NomeArquivo), tempo.Real())
	if err != nil {
		return err
	}
	// O banco fecha por último, depois dos servidores e das tarefas (veja o fim).
	defer func() {
		if err := b.Fechar(); err != nil && erro == nil {
			erro = fmt.Errorf("servidor: fechar o banco: %w", err)
		}
	}()
	a, err := armazem.Novo(filepath.Join(c.Dados, "arquivos"))
	if err != nil {
		return err
	}
	hub := eventos.NovoHub(eventos.Config{})
	gerente := reunioes.Novo(reunioes.Deps{Banco: b, Avisos: hub, Relogio: tempo.Real()})
	loc := localizacao.Novo(b, hub, tempo.Real())
	// As cópias das imagens do mapa ficam em <dados>/mapa, fora da cópia de segurança (que leva o banco e os arquivos).
	mp, err := mapa.Novo(mapa.Config{Endereco: c.Mapa.Endereco, Credito: c.Mapa.Credito,
		Pasta: filepath.Join(c.Dados, "mapa"), Versao: c.Versao, MaxBytes: maxBytesDoMapa, Teste: teste})
	if err != nil {
		return err
	}
	// O leitor das planilhas de contatos das empresas: no modo de teste, ele lê também o http://127.0.0.1.
	leitor := agenda.NovoLeitor(agenda.Config{Banco: b, Relogio: tempo.Real(), Versao: c.Versao, Teste: teste,
		Avisos: hub})
	ligarVideo(ctx, b, gerente, teste)
	// O aviso do iPhone, pelo apple.json ao lado do config.json (não no modo de teste). A fila da API e a da Apple
	// param antes de o banco fechar: o defer delas roda antes do que fecha o banco.
	ctxAviso, pararAviso := context.WithCancel(ctx)
	defer pararAviso()
	var av api.Avisos // nil de verdade sem a Apple: um *aviso.Apple nil dentro da interface valeria como ligado
	if !teste {
		apple, linha := MontarAviso(c.PastaDoConfig, b, tempo.Real())
		slog.Info(linha)
		if apple != nil {
			go apple.Rodar(ctxAviso)
			av = apple
		}
	}
	h, sockets, canais := montar(Deps{Banco: b, Hub: hub, Armazem: a, Origens: c.Origens, Teste: teste, Gerente: gerente, Base: base,
		Localizacao: loc, Mapa: mp, Agenda: leitor, Aviso: av, Contexto: ctxAviso})

	// O ctx das tarefas acaba junto com o ctx do servidor, ou seja, quando o desligamento
	// começa (ou, se um servidor falhar, no defer abaixo). O defer espera as tarefas voltarem;
	// ele roda antes do que fecha o banco, que fecha por último. O gerente das reuniões roda junto com as
	// tarefas: o Rodar dele também para o laço dos eventos do servidor de vídeo, quando o ctx acaba.
	ctxTarefas, pararTarefas := context.WithCancel(ctx)
	defer pararTarefas()
	tarefasFeitas := make(chan struct{})
	go func() {
		defer close(tarefasFeitas)
		tarefas.Rodar(ctxTarefas, b, a)
	}()
	gerenteFeito := make(chan struct{})
	go func() {
		defer close(gerenteFeito)
		gerente.Rodar(ctxTarefas)
	}()
	// A varredura do expediente da localização para junto das tarefas.
	locFeita := make(chan struct{})
	go func() {
		defer close(locFeita)
		loc.Rodar(ctxTarefas)
	}()
	// A varredura diária das cópias do mapa sem uso também para junto das tarefas.
	mapaFeito := make(chan struct{})
	go func() {
		defer close(mapaFeito)
		mp.Rodar(ctxTarefas)
	}()
	// As leituras das planilhas (na partida e a cada 15 minutos) também param junto das tarefas: no fim, o Rodar do
	// leitor cancela as leituras abertas e espera por elas, e só então o banco fecha.
	leitorFeito := make(chan struct{})
	go func() {
		defer close(leitorFeito)
		leitor.Rodar(ctxTarefas)
	}()
	defer func() {
		pararTarefas()
		<-tarefasFeitas
		<-gerenteFeito
		<-locFeita
		<-mapaFeito
		<-leitorFeito
	}()

	lista := servicos(h)
	falhas := make(chan error, len(lista))
	var servidores sync.WaitGroup
	for _, s := range lista {
		s.srv.RegisterOnShutdown(hub.Encerrar)
		s.srv.RegisterOnShutdown(canais.Encerrar)
		servidores.Go(func() {
			if err := s.servir(); !errors.Is(err, http.ErrServerClosed) {
				falhas <- fmt.Errorf("servidor: %s: %w", s.srv.Addr, err)
			}
		})
	}
	slog.Info("servidor no ar", "teste", teste)

	select {
	case <-ctx.Done():
	case erro = <-falhas:
	}

	// Desliga: Shutdown espera os pedidos em andamento (até 10 s), e o Encerrar fecha os
	// WebSockets (os eventos e os canais da página) com 1001. Os WebSockets não contam para o Shutdown: espera por eles aqui.
	slog.Info("servidor desligando")
	limite, cancelar := context.WithTimeout(context.Background(), prazoDesligar)
	defer cancelar()
	var desligando sync.WaitGroup
	for _, s := range lista {
		desligando.Go(func() {
			if err := s.srv.Shutdown(limite); err != nil {
				s.srv.Close()
			}
		})
	}
	desligando.Wait()
	hub.Encerrar() // também sem nenhum Shutdown que o chame
	canais.Encerrar()
	esperar(limite, sockets)
	servidores.Wait()
	return erro
}

// esperar espera o grupo até o ctx acabar.
func esperar(ctx context.Context, g *sync.WaitGroup) {
	feito := make(chan struct{})
	go func() { g.Wait(); close(feito) }()
	select {
	case <-feito:
	case <-ctx.Done():
	}
}
