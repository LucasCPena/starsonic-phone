// Package mapa serve as imagens do mapa (os ladrilhos do OpenStreetMap) pelo chat. O servidor só busca uma imagem
// quando alguém a pede, guarda uma cópia no disco e nunca diz de onde veio o pedido: quem pede é o PC marcado com
// "Mostra o mapa", e o servidor de fora só vê o servidor do chat.
//
// Nenhuma mensagem de erro nem linha de log leva o z, o x ou o y: num zoom alto a imagem diz onde os motoristas
// estão.
package mapa

import (
	"bytes"
	"context"
	_ "embed"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"log/slog"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"slices"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/limites"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

const (
	// EnderecoPadrao é onde se busca cada imagem, com {z}, {x} e {y} no lugar do zoom e da posição.
	EnderecoPadrao = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"
	// CreditoPadrao é o texto que o mapa mostra sempre.
	CreditoPadrao = "© OpenStreetMap"

	maxZoom        = 19
	maxImagem      = 2 << 20 // o corpo da resposta de fora: acima disso, a busca falha
	maxBytesPadrao = 1 << 30
	prazoBusca     = 10 * time.Second
	// maxBuscasJuntas é quantas buscas de fora andam de uma vez, somando todas as empresas (o servidor de fora vê um
	// endereço e um User-Agent só): as outras esperam a vez, dentro dos 10 s de cada uma.
	maxBuscasJuntas = 4
	// maxBuscasPorMinuto é quantas buscas de fora começam por minuto, somando todas as empresas, no relógio do Mapa.
	maxBuscasPorMinuto = 600
	// pausaDepoisDeFalha é quanto o Mapa não busca nada de fora depois de uma busca que falhou: o servidor de fora
	// é dividido por todos os clientes, e o mapa não deve esperar 10 s por imagem.
	pausaDepoisDeFalha = 30 * time.Second
	validadeMinima     = 7 * 24 * time.Hour
	validadeMaxima     = 30 * 24 * time.Hour
	// semUsoMaximo é quanto uma cópia fica no disco sem nenhum PC a pedir: passado isso, ela sai na varredura seguinte
	// (a do Novo ou a do Rodar), qualquer que seja a validade dela.
	semUsoMaximo = 30 * 24 * time.Hour
	// intervaloDaVarredura é de quanto em quanto tempo o Rodar apaga as cópias sem uso.
	intervaloDaVarredura = 24 * time.Hour
	prefixoTemp          = ".tmp-"
	assinaturaPNG        = "\x89PNG\r\n\x1a\n"
)

var (
	// ErrForaDoMapa é o pedido de uma imagem que não existe: z de 0 a 19, e x e y de 0 a 2^z - 1.
	ErrForaDoMapa = errors.New("mapa: a imagem está fora do mapa")
	// ErrIndisponivel é a imagem que não se tem nem se consegue buscar agora.
	ErrIndisponivel = errors.New("mapa: a imagem não está disponível")
)

//go:embed teste.png
var imagemDeTeste []byte

// Config é o que o Novo usa.
type Config struct {
	Endereco string // https://, com {z}, {x} e {y}; vazio vale o EnderecoPadrao
	Credito  string // vazio vale o CreditoPadrao
	Pasta    string // onde ficam as cópias (<Pasta>/<empresa>/<z>/<x>/<y>.png); obrigatória, a não ser no modo de teste
	Versao   string // a versão do servidor, para o User-Agent
	MaxBytes int64  // o tanto de cópias no disco; 0 vale 1 GiB
	// Teste faz o Imagem entregar sempre a imagem de teste, sem usar o Cliente nem o disco.
	Teste bool
	// Cliente busca as imagens de fora. Nil vale um com o prazo de 10 s, que só segue redirecionamentos para https.
	Cliente *http.Client
	// Relogio é o relógio da validade e do uso das cópias. Nil vale o do sistema.
	Relogio tempo.Relogio
}

// chave é uma imagem de uma empresa: cada empresa tem a sua cópia, e nada de uma chega a outra.
type chave struct {
	empresa int64
	z, x, y int
}

type entrada struct {
	tamanho int64
	vence   time.Time // até quando a cópia vale
	uso     time.Time // quando foi usada pela última vez
}

// busca é a busca de uma imagem que está em andamento: quem pede a mesma imagem espera o fim dela.
type busca struct {
	pronto chan struct{}
	dados  []byte
	err    error
}

// Mapa serve as imagens do mapa. É seguro entre goroutines.
type Mapa struct {
	endereco string
	credito  string
	pasta    string
	versao   string
	max      int64
	teste    bool
	cliente  *http.Client
	rel      tempo.Relogio
	// intervalo é de quanto em quanto tempo o Rodar varre as cópias sem uso: o intervaloDaVarredura (o teste encurta).
	intervalo time.Duration
	vagas     chan struct{}   // as vagas das buscas de fora (maxBuscasJuntas)
	porMinuto *limites.Janela // as buscas de fora do último minuto (maxBuscasPorMinuto)

	mu       sync.Mutex
	indice   map[chave]*entrada // as cópias no disco, lidas uma vez no Novo
	soma     int64              // os bytes de todas as cópias
	buscas   map[chave]*busca
	pausaAte time.Time // até quando nenhuma busca vai ao servidor de fora
}

// ValidarEndereco confere o endereço das imagens: https://, com {z}, {x} e {y}.
func ValidarEndereco(e string) error {
	u, err := url.Parse(e)
	if err != nil || u.Scheme != "https" || u.Host == "" {
		return errors.New("o endereço do mapa tem de começar com https://")
	}
	for _, p := range []string{"{z}", "{x}", "{y}"} {
		if !strings.Contains(e, p) {
			return fmt.Errorf("o endereço do mapa tem de ter %s", p)
		}
	}
	return nil
}

// Novo cria o mapa. Lê as cópias que já estão na pasta (a validade e o último uso de cada uma ficam nelas, e o
// tanto que ocupam entra na soma) e apaga os restos de gravações que não terminaram.
func Novo(c Config) (*Mapa, error) {
	if c.Endereco == "" {
		c.Endereco = EnderecoPadrao
	}
	if c.Credito == "" {
		c.Credito = CreditoPadrao
	}
	if err := ValidarEndereco(c.Endereco); err != nil {
		return nil, err
	}
	if c.MaxBytes <= 0 {
		c.MaxBytes = maxBytesPadrao
	}
	if c.Cliente == nil {
		c.Cliente = &http.Client{Timeout: prazoBusca, CheckRedirect: soHTTPS}
	}
	if c.Relogio == nil {
		c.Relogio = tempo.Real()
	}
	m := &Mapa{endereco: c.Endereco, credito: c.Credito, pasta: c.Pasta, versao: c.Versao, max: c.MaxBytes,
		teste: c.Teste, cliente: c.Cliente, rel: c.Relogio, intervalo: intervaloDaVarredura,
		vagas: make(chan struct{}, maxBuscasJuntas), indice: map[chave]*entrada{}, buscas: map[chave]*busca{},
		porMinuto: limites.Nova(maxBuscasPorMinuto, time.Minute, c.Relogio)}
	if c.Teste {
		return m, nil
	}
	if c.Pasta == "" {
		return nil, errors.New("mapa: falta a pasta das cópias")
	}
	if err := os.MkdirAll(c.Pasta, 0o700); err != nil {
		return nil, fmt.Errorf("mapa: criar a pasta: %w", err)
	}
	if err := m.lerPasta(); err != nil {
		return nil, fmt.Errorf("mapa: ler a pasta: %w", err)
	}
	m.varrerSemUso(m.rel.Agora())
	return m, nil
}

// soHTTPS recusa o redirecionamento para um endereço que não é https.
func soHTTPS(r *http.Request, via []*http.Request) error {
	if r.URL.Scheme != "https" || len(via) >= 5 {
		return http.ErrUseLastResponse
	}
	return nil
}

// Credito é o texto que o mapa mostra sempre.
func (m *Mapa) Credito() string { return m.credito }

// caminho é o arquivo da cópia: <Pasta>/<empresa>/<z>/<x>/<y>.png.
func (m *Mapa) caminho(k chave) string {
	return filepath.Join(m.pasta, strconv.FormatInt(k.empresa, 10), strconv.Itoa(k.z), strconv.Itoa(k.x),
		strconv.Itoa(k.y)+".png")
}

// numero lê um inteiro escrito do jeito que o caminho() escreve, ou diz que não é.
func numero(s string) (int, bool) {
	n, err := strconv.Atoi(s)
	return n, err == nil && strconv.Itoa(n) == s
}

// lerPasta faz a única volta pela pasta: monta o índice (o mtime é a validade e o atime, o último uso), soma os
// bytes e apaga os restos de gravação.
func (m *Mapa) lerPasta() error {
	return filepath.WalkDir(m.pasta, func(caminho string, d fs.DirEntry, err error) error {
		if err != nil || d.IsDir() {
			return nil
		}
		if strings.HasPrefix(d.Name(), prefixoTemp) {
			os.Remove(caminho)
			return nil
		}
		rel, err := filepath.Rel(m.pasta, caminho)
		if err != nil {
			return nil
		}
		partes := strings.Split(filepath.ToSlash(rel), "/")
		if len(partes) != 4 || !strings.HasSuffix(partes[3], ".png") {
			return nil
		}
		emp, err := strconv.ParseInt(partes[0], 10, 64)
		z, ok1 := numero(partes[1])
		x, ok2 := numero(partes[2])
		y, ok3 := numero(strings.TrimSuffix(partes[3], ".png"))
		if err != nil || emp <= 0 || strconv.FormatInt(emp, 10) != partes[0] || !ok1 || !ok2 || !ok3 ||
			dentro(z, x, y) != nil {
			return nil
		}
		fi, err := d.Info()
		if err != nil {
			return nil
		}
		m.indice[chave{emp, z, x, y}] = &entrada{tamanho: fi.Size(), vence: fi.ModTime(), uso: ultimoUso(fi)}
		m.soma += fi.Size()
		return nil
	})
}

// dentro diz se a imagem existe: z de 0 a 19, e x e y de 0 a 2^z - 1.
func dentro(z, x, y int) error {
	if z < 0 || z > maxZoom || x < 0 || y < 0 || x >= 1<<z || y >= 1<<z {
		return ErrForaDoMapa
	}
	return nil
}

// Imagem devolve o PNG da imagem z/x/y para a empresa. Quem chama não muda o que volta (no modo de teste, é sempre
// o mesmo slice).
//
// Cada empresa tem a sua cópia: a imagem guardada para uma empresa nunca sai para outra, nem no tempo da resposta
// nem na pausa depois de uma falha. Com a cópia da empresa no disco valendo, ela sai de lá. Senão a imagem é buscada
// de fora, e só uma busca por imagem de cada empresa anda de cada vez. Se a busca falha, sai a cópia vencida, se
// houver; sem ela, o erro é o ErrIndisponivel.
func (m *Mapa) Imagem(ctx context.Context, empresaID int64, z, x, y int) ([]byte, error) {
	if err := dentro(z, x, y); err != nil {
		return nil, err
	}
	if m.teste {
		return imagemDeTeste, nil
	}
	k := chave{empresaID, z, x, y}
	if dados, vencida, ok := m.daCopia(k); ok && !vencida {
		return dados, nil
	}
	m.mu.Lock()
	b := m.buscas[k]
	if b == nil {
		b = &busca{pronto: make(chan struct{})}
		m.buscas[k] = b
		go m.buscar(k, b) // em outra goroutine: quem pediu pode desistir sem derrubar quem espera a mesma imagem
	}
	m.mu.Unlock()
	select {
	case <-b.pronto:
		return b.dados, b.err
	case <-ctx.Done():
		return nil, ctx.Err()
	}
}

// buscar faz a busca de k e avisa quem espera.
func (m *Mapa) buscar(k chave, b *busca) {
	defer func() {
		m.mu.Lock()
		delete(m.buscas, k)
		m.mu.Unlock()
		close(b.pronto)
	}()
	// Outra busca da mesma imagem pode ter acabado entre a conferência do Imagem e esta.
	dados, vencida, tem := m.daCopia(k)
	if tem && !vencida {
		b.dados = dados
		return
	}
	novos, vence, err := m.buscarFora(k)
	switch {
	case err == nil:
		m.guardar(k, novos, vence)
		b.dados = novos
	case tem:
		b.dados = dados // a vencida, melhor que nada
	default:
		b.err = ErrIndisponivel
	}
}

// pausada diz se uma busca falhou há menos de 30 s.
func (m *Mapa) pausada() bool {
	m.mu.Lock()
	defer m.mu.Unlock()
	return m.rel.Agora().Before(m.pausaAte)
}

// daCopia lê a cópia do disco e conta como uso dela. vencida diz que a validade passou.
func (m *Mapa) daCopia(k chave) (dados []byte, vencida, ok bool) {
	m.mu.Lock()
	e := m.indice[k]
	if e == nil {
		m.mu.Unlock()
		return nil, false, false
	}
	vence := e.vence
	m.mu.Unlock()

	dados, err := os.ReadFile(m.caminho(k))
	if err == nil && !bytes.HasPrefix(dados, []byte(assinaturaPNG)) {
		// Uma cópia vazia ou estragada (um desligamento no meio da gravação pode deixar uma): sai do disco e a imagem
		// é buscada como se não houvesse cópia.
		os.Remove(m.caminho(k))
		err = errors.New("cópia sem PNG")
	}
	if err != nil { // a cópia sumiu do disco ou não vale: o índice esquece dela
		m.mu.Lock()
		if m.indice[k] == e {
			m.soma -= e.tamanho
			delete(m.indice, k)
		}
		m.mu.Unlock()
		return nil, false, false
	}
	agora := m.rel.Agora()
	m.mu.Lock()
	if m.indice[k] == e {
		e.uso = agora
	}
	m.mu.Unlock()
	os.Chtimes(m.caminho(k), agora, vence) // o último uso passa a valer também depois de reiniciar
	return dados, !agora.Before(vence), true
}

// guardar grava a cópia (num arquivo de passagem, no mesmo lugar, que depois troca de nome) e, se a soma passa do
// limite, apaga as menos usadas. Se não consegue gravar, a imagem sai assim mesmo, sem cópia.
func (m *Mapa) guardar(k chave, dados []byte, vence time.Time) {
	agora := m.rel.Agora()
	final := m.caminho(k)
	if err := gravar(final, dados, agora, vence); err != nil {
		slog.Warn("mapa: não guardei a cópia de uma imagem", "motivo", "disco")
		return
	}
	m.mu.Lock()
	defer m.mu.Unlock()
	if antiga := m.indice[k]; antiga != nil {
		m.soma -= antiga.tamanho
	}
	m.indice[k] = &entrada{tamanho: int64(len(dados)), vence: vence, uso: agora}
	m.soma += int64(len(dados))
	if m.soma > m.max {
		m.podar()
	}
}

// gravar escreve o arquivo inteiro numa passagem e troca de nome: nunca fica uma cópia pela metade.
func gravar(final string, dados []byte, uso, vence time.Time) (err error) {
	dir := filepath.Dir(final)
	if err = os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	f, err := os.CreateTemp(dir, prefixoTemp+"*")
	if err != nil {
		return err
	}
	tmp := f.Name()
	defer func() {
		if err != nil {
			os.Remove(tmp)
		}
	}()
	if _, err = f.Write(dados); err != nil {
		f.Close()
		return err
	}
	if err = f.Close(); err != nil {
		return err
	}
	if err = os.Chtimes(tmp, uso, vence); err != nil {
		return err
	}
	return os.Rename(tmp, final)
}

// podar apaga as cópias menos usadas, uma a uma, até a soma chegar a 90% do limite. Com m.mu travado.
func (m *Mapa) podar() {
	type par struct {
		k chave
		e *entrada
	}
	todas := make([]par, 0, len(m.indice))
	for k, e := range m.indice {
		todas = append(todas, par{k, e})
	}
	slices.SortFunc(todas, func(a, b par) int {
		if c := a.e.uso.Compare(b.e.uso); c != 0 {
			return c
		}
		return slices.Compare([]int64{a.k.empresa, int64(a.k.z), int64(a.k.x), int64(a.k.y)},
			[]int64{b.k.empresa, int64(b.k.z), int64(b.k.x), int64(b.k.y)})
	})
	alvo := m.max / 10 * 9
	for _, p := range todas {
		if m.soma <= alvo {
			return
		}
		if err := os.Remove(m.caminho(p.k)); err != nil && !errors.Is(err, fs.ErrNotExist) {
			continue // não saiu do disco: continua contando
		}
		m.soma -= p.e.tamanho
		delete(m.indice, p.k)
	}
}

// total é a soma dos bytes das cópias.
func (m *Mapa) total() int64 {
	m.mu.Lock()
	defer m.mu.Unlock()
	return m.soma
}

// buscarFora busca a imagem no servidor de fora. Na pausa depois de uma falha, ou passadas as maxBuscasPorMinuto do
// minuto, nada vai para fora: o ErrIndisponivel volta na hora, e a pausa não começa (não houve falha de fora). A
// busca espera a vez entre as maxBuscasJuntas, e essa espera conta nos 10 s dela; a pausa que começou nesse meio
// tempo também vale para ela. Só vale um 200 sem o cabeçalho X-Blocked (o OpenStreetMap bloqueia com um 200 e um PNG
// de verdade, a imagem "acesso negado") e com um PNG de até 2 MiB; toda falha, também a da espera que passa dos 10 s,
// começa a pausa. O erro nunca leva o endereço (que tem o z, o x e o y); o log leva só um motivo.
func (m *Mapa) buscarFora(k chave) (dados []byte, vence time.Time, err error) {
	if m.pausada() {
		return nil, time.Time{}, ErrIndisponivel
	}
	if ok, _ := m.porMinuto.Usar("fora", 1); !ok {
		return nil, time.Time{}, ErrIndisponivel
	}
	falhou := func(motivo string, extra ...any) ([]byte, time.Time, error) {
		slog.Warn("mapa: a busca de uma imagem falhou", append([]any{"motivo", motivo}, extra...)...)
		m.mu.Lock()
		m.pausaAte = m.rel.Agora().Add(pausaDepoisDeFalha)
		m.mu.Unlock()
		return nil, time.Time{}, ErrIndisponivel
	}
	ctx, cancela := context.WithTimeout(context.Background(), prazoBusca)
	defer cancela()
	select {
	case m.vagas <- struct{}{}:
		defer func() { <-m.vagas }() // roda depois do falhou: a pausa começa antes de a vaga passar adiante
	case <-ctx.Done():
		return falhou("espera")
	}
	if m.pausada() { // uma das que andavam falhou enquanto esta esperava a vez
		return nil, time.Time{}, ErrIndisponivel
	}
	endereco := strings.NewReplacer("{z}", strconv.Itoa(k.z), "{x}", strconv.Itoa(k.x), "{y}", strconv.Itoa(k.y)).
		Replace(m.endereco)
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, endereco, nil)
	if err != nil {
		return falhou("pedido")
	}
	req.Header.Set("User-Agent", "StarsonicChat/"+m.versao+" (+https://github.com/LucasCPena/starsonic-phone)")
	req.Header.Set("Accept", "image/png")
	resp, err := m.cliente.Do(req)
	if err != nil {
		return falhou("rede")
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return falhou("status", "status", resp.StatusCode)
	}
	if resp.Header.Get("X-Blocked") != "" { // o OpenStreetMap bloqueia com um 200 e a imagem "acesso negado"
		return falhou("bloqueado")
	}
	dados, err = io.ReadAll(io.LimitReader(resp.Body, maxImagem+1))
	if err != nil {
		return falhou("rede")
	}
	if len(dados) > maxImagem {
		return falhou("tamanho")
	}
	if !bytes.HasPrefix(dados, []byte(assinaturaPNG)) {
		return falhou("formato")
	}
	agora := m.rel.Agora()
	return dados, agora.Add(validade(resp.Header, agora)), nil
}

// validade é quanto a cópia vale: o max-age do Cache-Control ou, sem ele, o Expires; sem nenhum dos dois, o mínimo.
// Fica sempre entre 7 e 30 dias.
func validade(h http.Header, agora time.Time) time.Duration {
	d := validadeMinima
	if seg, ok := maxAge(h.Get("Cache-Control")); ok {
		d = time.Duration(min(seg, int64(validadeMaxima/time.Second))) * time.Second
	} else if t, err := http.ParseTime(h.Get("Expires")); err == nil {
		d = t.Sub(agora)
	}
	return min(max(d, validadeMinima), validadeMaxima)
}

// maxAge acha o max-age de um Cache-Control, em segundos.
func maxAge(cc string) (int64, bool) {
	for _, d := range strings.Split(cc, ",") {
		nome, valor, ok := strings.Cut(strings.TrimSpace(d), "=")
		if !ok || !strings.EqualFold(nome, "max-age") {
			continue
		}
		if n, err := strconv.ParseInt(strings.Trim(valor, `"`), 10, 64); err == nil && n >= 0 {
			return n, true
		}
	}
	return 0, false
}

// ApagarEmpresa apaga as cópias de uma empresa: a pasta dela, as entradas do índice e os bytes da soma. Nil e o
// modo de teste não têm nada a apagar.
func (m *Mapa) ApagarEmpresa(empresaID int64) {
	if m == nil || m.teste {
		return
	}
	m.mu.Lock()
	defer m.mu.Unlock()
	for k, e := range m.indice {
		if k.empresa == empresaID {
			m.soma -= e.tamanho
			delete(m.indice, k)
		}
	}
	if err := os.RemoveAll(filepath.Join(m.pasta, strconv.FormatInt(empresaID, 10))); err != nil {
		// Só o motivo e a empresa: o erro leva o caminho, e o caminho leva o z, o x e o y.
		slog.Warn("mapa: não apaguei as cópias de uma empresa apagada", "motivo", "disco", "empresa", empresaID)
	}
}

// varrerSemUso apaga as cópias que nenhum PC pediu há mais de semUsoMaximo (do disco, do índice e da soma). Roda
// uma vez no Novo e, depois, a cada intervaloDaVarredura, no Rodar: nunca num pedido. Com m.mu travado.
func (m *Mapa) varrerSemUso(agora time.Time) {
	for k, e := range m.indice {
		if agora.Sub(e.uso) <= semUsoMaximo {
			continue
		}
		if err := os.Remove(m.caminho(k)); err != nil && !errors.Is(err, fs.ErrNotExist) {
			continue // não saiu do disco: continua contando
		}
		m.soma -= e.tamanho
		delete(m.indice, k)
	}
}

// Rodar varre as cópias sem uso a cada intervaloDaVarredura (24 h), haja pedido ou não, até o ctx acabar. A primeira
// varredura é a do Novo. No modo de teste, e com o Mapa nil, volta na hora: não há cópias.
func (m *Mapa) Rodar(ctx context.Context) {
	if m == nil || m.teste {
		return
	}
	t := time.NewTicker(m.intervalo)
	defer t.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-t.C:
			m.mu.Lock()
			m.varrerSemUso(m.rel.Agora())
			m.mu.Unlock()
		}
	}
}
