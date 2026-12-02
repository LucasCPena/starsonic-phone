package api

import (
	"errors"
	"net/http"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/limites"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/regras"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/segredo"
)

// POST /api/v1/computadores: liga um computador a uma empresa pelo código.
func (s *servidor) ligarComputador(w http.ResponseWriter, r *http.Request) {
	var corpo struct {
		Codigo     string  `json:"codigo"`
		Computador string  `json:"computador"`
		Tipo       *string `json:"tipo"` // sem ele (ou null), é um computador
	}
	if !lerJSON(w, r, &corpo) {
		return
	}
	nome, err := regras.NomeComputador(corpo.Computador)
	if err != nil {
		var e *regras.Erro
		if errors.As(err, &e) {
			erroCampo(w, e.Campo)
		} else {
			erroCampo(w, "computador")
		}
		return
	}

	tipo := banco.TipoComputador
	if corpo.Tipo != nil {
		tipo = *corpo.Tipo
		if tipo != banco.TipoComputador && tipo != banco.TipoCelular {
			erroCampo(w, "tipo")
			return
		}
	}

	// Cada tentativa reserva um lugar na janela do endereço (assim, tentativas juntas
	// não furam o limite). O código certo devolve o lugar: só o errado conta.
	end := limites.Endereco(r)
	if ok, esperar := s.erradas.Usar(end, 1); !ok {
		erroEspera(w, "tentativas", esperar)
		return
	}
	var emp banco.Empresa
	codigo, ok := segredo.NormalizarCodigo(corpo.Codigo)
	if ok {
		emp, err = s.banco.EmpresaPorCodigo(r.Context(), codigo)
		if errors.Is(err, banco.ErrNaoEncontrado) {
			ok = false
		} else if err != nil {
			s.erradas.Devolver(end, 1)
			erroServidor(w, err)
			return
		}
	}
	if !ok {
		escreverErro(w, http.StatusNotFound, "codigo", nil)
		return
	}
	s.erradas.Devolver(end, 1)

	chave, hash := segredo.NovaChave()
	if _, err := s.banco.LigarComputador(r.Context(), emp.ID, nome, hash, tipo); err != nil {
		erroServidor(w, err)
		return
	}
	escreverJSON(w, http.StatusCreated, map[string]any{
		"chave":   chave,
		"empresa": map[string]any{"nome": emp.Nome},
	})
}

// DELETE /api/v1/computadores/eu: a chave deixa de valer, e o WebSocket do computador recebe
// o fora e fecha com 4001.
func (s *servidor) desligarComputador(w http.ResponseWriter, r *http.Request) {
	c, _ := computadorDe(r)
	if err := s.banco.DesligarComputador(r.Context(), c.ID); err != nil {
		erroServidor(w, err)
		return
	}
	// Depois do banco: quem conectar daqui em diante já é recusado por ele.
	s.hub.Fora([]int64{c.ID})
	if s.localizacao != nil {
		// O celular que sai leva a posição que mandou (spec 4.3); os mapas ficam sabendo de cada pessoa apagada.
		for _, pessoa := range s.localizacao.Memoria().ApagarDoComputador(c.EmpresaID, c.ID) {
			s.localizacao.AvisarMotorista(r.Context(), c.EmpresaID, pessoa)
		}
	}
	w.WriteHeader(http.StatusNoContent)
}

const (
	maxErradas     = 10
	periodoErradas = time.Hour
)
