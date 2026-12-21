package aviso

import (
	"bytes"
	"context"
	"crypto/rand"
	"encoding/json"
	"io"
	"log/slog"
	"net/http"
	"strconv"
	"sync/atomic"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

// Os endereços do APNs.
const (
	EnderecoProducao = "https://api.push.apple.com"
	EnderecoTeste    = "https://api.sandbox.push.apple.com"
)

const (
	validadeDoJWT    = 40 * time.Minute // a Apple quer um JWT novo entre 20 e 60 minutos
	validadeDoAviso  = 24 * time.Hour   // o apns-expiration: a Apple guarda o aviso de um iPhone desligado por até 1 dia
	tamanhoPadrao    = 1000
	limiteDaResposta = 4096
)

// Config é a configuração da Apple.
type Config struct {
	Chave          Chave
	Cliente        *http.Client    // nil: &http.Client{Timeout: 30 * time.Second} (o Go fala HTTP/2 com a Apple)
	Producao       string          // vazio: EnderecoProducao
	Teste          string          // vazio: EnderecoTeste
	Relogio        tempo.Relogio   // nil: tempo.Real()
	Esperas        []time.Duration // as esperas entre as tentativas; nil: 1 s, 5 s e 30 s
	TamanhoDaFila  int             // 0: 1000
	AoRecusarToken func(computadorID int64, token string)
	Aleatorio      io.Reader // nil: crypto/rand.Reader
}

// Apple leva os envios ao APNs, um por vez, na ordem da fila.
type Apple struct {
	c    Config
	fila chan Envio

	// Cada ambiente para sozinho: as chaves novas da Apple valem só para um (Sandbox ou Production), e uma chave
	// de produção recusada no teste não pode calar os iPhones da loja.
	paradaProducao, paradaTeste atomic.Bool

	// Só o laço do Rodar mexe no JWT.
	jwt   string
	jwtEm time.Time
}

// NovaApple monta a Apple com os padrões no lugar do que a Config deixou vazio.
func NovaApple(c Config) *Apple {
	if c.Cliente == nil {
		c.Cliente = &http.Client{Timeout: 30 * time.Second}
	}
	if c.Producao == "" {
		c.Producao = EnderecoProducao
	}
	if c.Teste == "" {
		c.Teste = EnderecoTeste
	}
	if c.Relogio == nil {
		c.Relogio = tempo.Real()
	}
	if c.Esperas == nil {
		c.Esperas = []time.Duration{time.Second, 5 * time.Second, 30 * time.Second}
	}
	if c.TamanhoDaFila <= 0 {
		c.TamanhoDaFila = tamanhoPadrao
	}
	if c.AoRecusarToken == nil {
		c.AoRecusarToken = func(int64, string) {}
	}
	if c.Aleatorio == nil {
		c.Aleatorio = rand.Reader
	}
	return &Apple{c: c, fila: make(chan Envio, c.TamanhoDaFila)}
}

// Enfileirar põe o envio na fila. Ele volta false com a fila cheia ou com o ambiente do envio parado, e nunca
// espera.
func (a *Apple) Enfileirar(e Envio) bool {
	if a.Parada(e.Ambiente) {
		return false
	}
	select {
	case a.fila <- e:
		return true
	default:
		return false
	}
}

// Parada diz se a Apple recusou a chave no ambiente ("producao" ou "teste"): um 403 que não é o
// ExpiredProviderToken. Parado, o ambiente não manda mais nada até o servidor reiniciar; o outro segue.
func (a *Apple) Parada(ambiente string) bool {
	m := a.marca(ambiente)
	return m != nil && m.Load()
}

// marca é a marca de parada do ambiente, ou nil para um ambiente que não existe.
func (a *Apple) marca(ambiente string) *atomic.Bool {
	switch ambiente {
	case "producao":
		return &a.paradaProducao
	case "teste":
		return &a.paradaTeste
	}
	return nil
}

// Rodar é o laço da fila: manda um envio por vez, até o ctx acabar.
func (a *Apple) Rodar(ctx context.Context) {
	for {
		select {
		case <-ctx.Done():
			return
		case e := <-a.fila:
			if a.Parada(e.Ambiente) {
				continue // a chave foi recusada nesse ambiente: o que sobrou dele na fila é descartado
			}
			a.enviar(ctx, e)
		}
	}
}

// resultado é o que um pedido deu: o status (0 num erro de rede) e o motivo que a Apple mandou.
type resultado struct {
	status int
	motivo string
}

func (a *Apple) enviar(ctx context.Context, e Envio) {
	id := slog.Int64("aparelho", e.ComputadorID)
	p, err := MontarPedido(e, a.c.Aleatorio)
	if err != nil {
		slog.Warn("aviso do iPhone: o aviso não se montou", id)
		return
	}
	var base string
	switch e.Ambiente {
	case "producao":
		base = a.c.Producao
	case "teste":
		base = a.c.Teste
	default:
		slog.Warn("aviso do iPhone: o ambiente do aparelho não existe", id)
		return
	}
	renovou, renovar := false, false
	for tentativa := 0; ; {
		r := a.pedir(ctx, base, e.Token, p, renovar)
		renovar = false // o JWT novo vale para os pedidos seguintes: a Apple não quer um JWT novo a cada pedido
		switch {
		case r.status == http.StatusOK:
			return
		case r.status == http.StatusGone ||
			(r.status == http.StatusBadRequest && (r.motivo == "BadDeviceToken" || r.motivo == "DeviceTokenNotForTopic")):
			slog.Info("aviso do iPhone: a Apple recusou o token do aparelho", id, slog.Int("status", r.status),
				slog.String("motivo", r.motivo))
			a.c.AoRecusarToken(e.ComputadorID, e.Token)
			return
		case r.status == http.StatusForbidden && r.motivo == "ExpiredProviderToken" && !renovou:
			renovou, renovar = true, true // refaz o JWT e tenta de novo, sem contar
			continue
		case r.status == http.StatusForbidden:
			a.marca(e.Ambiente).Store(true)
			slog.Error("aviso do iPhone: a Apple recusou a chave; os avisos desse ambiente param até o servidor reiniciar",
				slog.String("ambiente", e.Ambiente), slog.String("motivo", r.motivo))
			return
		case r.status == 0 || r.status == http.StatusTooManyRequests || r.status >= 500:
			if tentativa >= len(a.c.Esperas) {
				slog.Warn("aviso do iPhone: desisti do aviso", id, slog.Int("tentativas", tentativa+1),
					slog.Int("status", r.status), slog.String("motivo", r.motivo))
				return
			}
			espera := time.NewTimer(a.c.Esperas[tentativa])
			select {
			case <-ctx.Done():
				espera.Stop()
				return
			case <-espera.C:
			}
			tentativa++
		default:
			slog.Warn("aviso do iPhone: a Apple recusou o aviso", id, slog.Int("status", r.status),
				slog.String("motivo", r.motivo))
			return
		}
	}
}

// pedir faz um pedido à Apple. Um erro de rede volta como o status 0; a mensagem do erro não vai ao log, porque
// traz o endereço, com o token dentro.
func (a *Apple) pedir(ctx context.Context, base, token string, p Pedido, renovar bool) resultado {
	agora := a.c.Relogio.Agora()
	if renovar || a.jwt == "" || agora.Sub(a.jwtEm) >= validadeDoJWT {
		jwt, err := a.c.Chave.Token(agora)
		if err != nil {
			return resultado{status: http.StatusForbidden, motivo: "chave"}
		}
		a.jwt, a.jwtEm = jwt, agora
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost, base+"/3/device/"+token, bytes.NewReader(p.Corpo))
	if err != nil {
		return resultado{status: http.StatusBadRequest, motivo: "pedido"}
	}
	h := req.Header
	h.Set("Authorization", "bearer "+a.jwt)
	h.Set("Apns-Topic", Topico)
	h.Set("Apns-Push-Type", "alert")
	h.Set("Apns-Priority", p.Prioridade)
	h.Set("Apns-Expiration", strconv.FormatInt(agora.Add(validadeDoAviso).Unix(), 10))
	if p.Agrupar != "" {
		h.Set("Apns-Collapse-Id", p.Agrupar)
	}
	h.Set("Content-Type", "application/json")
	resp, err := a.c.Cliente.Do(req)
	if err != nil {
		return resultado{}
	}
	defer resp.Body.Close()
	var corpo struct {
		Reason string `json:"reason"`
	}
	if dados, err := io.ReadAll(io.LimitReader(resp.Body, limiteDaResposta)); err == nil && len(dados) > 0 {
		_ = json.Unmarshal(dados, &corpo)
	}
	return resultado{status: resp.StatusCode, motivo: corpo.Reason}
}
