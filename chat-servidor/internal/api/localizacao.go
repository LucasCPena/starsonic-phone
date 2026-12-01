package api

import (
	"errors"
	"net/http"
	"strconv"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/localizacao"
)

const (
	// maxPosicao é quantas posições por minuto um celular manda, além do limite geral.
	maxPosicao = 10

	maxPrecisao = 100000            // metros
	maxIdadeMs  = 600000            // 10 minutos
	creditoMapa = "© OpenStreetMap" // até o mapa da Task 6 dar o dele
)

// msOuNil é o instante em ms desde 1970 (UTC), ou null quando é zero.
func msOuNil(t time.Time) any {
	if t.IsZero() {
		return nil
	}
	return t.UnixMilli()
}

// GET /api/v1/localizacao: as escolhas da empresa e o estado da pessoa da vez. Não precisa de pessoa: sem ela,
// manda e pausada são false.
func (s *servidor) lerLocalizacao(w http.ResponseWriter, r *http.Request) {
	c, emp := computadorDe(r)
	manda, pausada := false, false
	if c.PessoaID != 0 {
		m, em, _, err := s.banco.MarcasDaPessoa(r.Context(), c.EmpresaID, c.PessoaID)
		if err != nil && !errors.Is(err, banco.ErrNaoEncontrado) {
			erroServidor(w, err)
			return
		}
		manda, pausada = m, em != 0
	}
	var exp any
	if emp.Localizacao && emp.Expediente != nil {
		exp = emp.Expediente
	}
	dentro, muda := localizacao.Dentro(emp, s.banco.Relogio().Agora())
	escreverJSON(w, http.StatusOK, map[string]any{
		"ligada":      emp.Localizacao,
		"expediente":  exp,
		"dentro":      dentro,
		"muda":        msOuNil(muda),
		"manda":       manda,
		"pausada":     pausada,
		"mostraMapa":  c.MostraMapa,
		"creditoMapa": creditoMapa,
	})
}

// PUT /api/v1/localizacao/posicao: o celular manda onde a pessoa da vez está, ou diz que está sem localização.
// Só vale com a localização ligada, para uma pessoa marcada e não pausada, dentro do expediente.
//
// A posição só vai para a memória do servidor: nunca para o banco, o log ou uma mensagem de erro.
func (s *servidor) mandarPosicao(w http.ResponseWriter, r *http.Request) {
	c, emp := computadorDe(r)
	if c.Tipo != banco.TipoCelular {
		escreverErro(w, http.StatusForbidden, "proibido", nil)
		return
	}
	var corpo struct {
		Lat            *float64 `json:"lat"`
		Lon            *float64 `json:"lon"`
		Precisao       *float64 `json:"precisao"`
		IdadeMs        *float64 `json:"idadeMs"`
		SemLocalizacao *bool    `json:"semLocalizacao"`
	}
	if !lerJSON(w, r, &corpo) {
		return
	}
	sem := corpo.SemLocalizacao != nil && *corpo.SemLocalizacao
	if !sem {
		switch {
		case corpo.Lat == nil || *corpo.Lat < -90 || *corpo.Lat > 90:
			erroCampo(w, "lat")
			return
		case corpo.Lon == nil || *corpo.Lon < -180 || *corpo.Lon > 180:
			erroCampo(w, "lon")
			return
		case corpo.Precisao == nil || *corpo.Precisao < 0 || *corpo.Precisao > maxPrecisao:
			erroCampo(w, "precisao")
			return
		case corpo.IdadeMs == nil || *corpo.IdadeMs < 0 || *corpo.IdadeMs > maxIdadeMs:
			erroCampo(w, "idadeMs")
			return
		}
	}

	if !emp.Localizacao {
		escreverErro(w, http.StatusConflict, "desligada", nil)
		return
	}
	manda, pausadaEm, _, err := s.banco.MarcasDaPessoa(r.Context(), c.EmpresaID, c.PessoaID)
	if errors.Is(err, banco.ErrNaoEncontrado) {
		escreverErro(w, http.StatusConflict, "pessoa", nil) // a pessoa da vez saiu
		return
	}
	if err != nil {
		erroServidor(w, err)
		return
	}
	if !manda {
		escreverErro(w, http.StatusConflict, "naoManda", nil)
		return
	}
	if pausadaEm != 0 {
		escreverErro(w, http.StatusConflict, "pausada", nil)
		return
	}
	agora := s.banco.Relogio().Agora()
	if dentro, _ := localizacao.Dentro(emp, agora); !dentro {
		escreverErro(w, http.StatusConflict, "foraDoExpediente", nil)
		return
	}

	dado := localizacao.Dado{Chegou: agora, Computador: c.ID}
	if sem {
		dado.SemLocalizacao = true
	} else {
		idade := time.Duration(*corpo.IdadeMs * float64(time.Millisecond))
		em := agora.Add(-idade)
		// A posição também tem de ter sido tirada dentro do expediente.
		if dentro, _ := localizacao.Dentro(emp, em); !dentro {
			escreverErro(w, http.StatusConflict, "foraDoExpediente", nil)
			return
		}
		dado.Posicao = &localizacao.Posicao{Lat: *corpo.Lat, Lon: *corpo.Lon, Precisao: *corpo.Precisao, Em: em}
	}
	s.localizacao.Memoria().Guardar(c.EmpresaID, c.PessoaID, dado)
	// A troca de pessoa, a pausa ou a marca tirada podem ter chegado depois das conferências acima: o Conferir relê
	// o celular e a pessoa, apaga o que não vale mais e avisa os mapas, sem depender do cliente seguir ligado.
	s.localizacao.Conferir(r.Context(), c.EmpresaID, c.ID, c.PessoaID)
	w.WriteHeader(http.StatusNoContent)
}

// computadorDoMapa deixa passar só o computador (nunca o celular) marcado com "Mostra o mapa", numa empresa com a
// localização ligada. A pessoa da vez no PC não importa. Senão, responde 403 semMapa e devolve ok false.
func computadorDoMapa(w http.ResponseWriter, r *http.Request) (c banco.Computador, emp banco.Empresa, ok bool) {
	c, emp = computadorDe(r)
	if !emp.Localizacao || c.Tipo != banco.TipoComputador || !c.MostraMapa {
		escreverErro(w, http.StatusForbidden, "semMapa", nil)
		return c, emp, false
	}
	return c, emp, true
}

// GET /api/v1/localizacao/motoristas: os motoristas da empresa, com a posição de cada um dentro do expediente.
func (s *servidor) listarMotoristas(w http.ResponseWriter, r *http.Request) {
	c, emp, ok := computadorDoMapa(w, r)
	if !ok {
		return
	}
	agora := s.banco.Relogio().Agora()
	lista, err := s.localizacao.Motoristas(r.Context(), c.EmpresaID, agora)
	if err != nil {
		erroServidor(w, err)
		return
	}
	var exp any
	if emp.Expediente != nil {
		exp = emp.Expediente
	}
	dentro, muda := localizacao.Dentro(emp, agora)
	escreverJSON(w, http.StatusOK, map[string]any{
		"motoristas": lista, // nunca null: o Motoristas devolve uma lista, mesmo vazia
		"dentro":     dentro,
		"muda":       msOuNil(muda),
		"expediente": exp,
	})
}

// motoristaDoCaminho lê o {id} da rota. Um id que não é um inteiro positivo responde 404 naoEncontrado.
func motoristaDoCaminho(w http.ResponseWriter, r *http.Request) (int64, bool) {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil || id <= 0 {
		escreverErro(w, http.StatusNotFound, "naoEncontrado", nil)
		return 0, false
	}
	return id, true
}

// quemPausou é o nome da pessoa da vez no computador do mapa; sem pessoa (ou se ela saiu), o nome do computador.
func (s *servidor) quemPausou(r *http.Request, c banco.Computador) (string, error) {
	if c.PessoaID == 0 {
		return c.Nome, nil
	}
	p, err := s.banco.PessoaPorID(r.Context(), c.EmpresaID, c.PessoaID)
	if errors.Is(err, banco.ErrNaoEncontrado) || (err == nil && p.Saiu) {
		return c.Nome, nil
	}
	if err != nil {
		return "", err
	}
	return p.Nome, nil
}

// POST /api/v1/localizacao/motoristas/{id}/pausa: pausa o motorista. O dado dele some e os mapas ficam sabendo.
func (s *servidor) pausarMotorista(w http.ResponseWriter, r *http.Request) {
	c, _, ok := computadorDoMapa(w, r)
	if !ok {
		return
	}
	id, ok := motoristaDoCaminho(w, r)
	if !ok {
		return
	}
	por, err := s.quemPausou(r, c)
	if err != nil {
		erroServidor(w, err)
		return
	}
	err = s.banco.Pausar(r.Context(), c.EmpresaID, id, por, s.banco.Relogio().Agora().UnixMilli())
	if errors.Is(err, banco.ErrNaoEncontrado) {
		escreverErro(w, http.StatusNotFound, "naoEncontrado", nil)
		return
	}
	if err != nil {
		erroServidor(w, err)
		return
	}
	// Depois do commit: o PUT de uma posição guarda e confere de novo, e só enxerga a pausa se ela já está no banco.
	s.localizacao.ApagarPessoa(r.Context(), c.EmpresaID, id)
	w.WriteHeader(http.StatusNoContent)
}

// DELETE /api/v1/localizacao/motoristas/{id}/pausa: retoma o motorista e avisa os mapas.
func (s *servidor) retomarMotorista(w http.ResponseWriter, r *http.Request) {
	c, _, ok := computadorDoMapa(w, r)
	if !ok {
		return
	}
	id, ok := motoristaDoCaminho(w, r)
	if !ok {
		return
	}
	err := s.banco.Retomar(r.Context(), c.EmpresaID, id)
	if errors.Is(err, banco.ErrNaoEncontrado) {
		escreverErro(w, http.StatusNotFound, "naoEncontrado", nil)
		return
	}
	if err != nil {
		erroServidor(w, err)
		return
	}
	s.localizacao.AvisarMotorista(r.Context(), c.EmpresaID, id)
	w.WriteHeader(http.StatusNoContent)
}
