package api

import (
	"encoding/base64"
	"net/http"
	"strings"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/aviso"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
)

// O token do APNs: só hexadecimal, com 64 a 200 caracteres, e um número par deles (bytes inteiros).
const (
	minToken = 64
	maxToken = 200
)

func tokenValido(t string) bool {
	if len(t) < minToken || len(t) > maxToken || len(t)%2 != 0 {
		return false
	}
	for _, r := range t {
		if !(r >= '0' && r <= '9' || r >= 'a' && r <= 'f' || r >= 'A' && r <= 'F') {
			return false
		}
	}
	return true
}

// PUT /api/v1/computadores/eu/aviso: o iPhone registra o endereço dos avisos dele (o token da Apple), a chave do
// aviso que ele criou, o ambiente da Apple e o Não perturbe. O registro novo troca o de antes. Só para celular.
//
// O token e a chave não vão para o log nem para uma mensagem de erro.
func (s *servidor) guardarAviso(w http.ResponseWriter, r *http.Request) {
	c, _ := computadorDe(r)
	if c.Tipo != banco.TipoCelular {
		escreverErro(w, http.StatusForbidden, "proibido", nil)
		return
	}
	var corpo struct {
		Token       *string `json:"token"`
		Ambiente    *string `json:"ambiente"`
		Chave       *string `json:"chave"`
		NaoPerturbe *bool   `json:"naoPerturbe"`
	}
	if !lerJSON(w, r, &corpo) {
		return
	}
	if corpo.Token == nil || !tokenValido(*corpo.Token) {
		erroCampo(w, "token")
		return
	}
	if corpo.Ambiente == nil || (*corpo.Ambiente != "producao" && *corpo.Ambiente != "teste") {
		erroCampo(w, "ambiente")
		return
	}
	var chave []byte
	if corpo.Chave != nil {
		var err error
		if chave, err = base64.StdEncoding.DecodeString(*corpo.Chave); err != nil {
			chave = nil
		}
	}
	if len(chave) != aviso.TamanhoDaChave {
		erroCampo(w, "chave")
		return
	}
	if corpo.NaoPerturbe == nil {
		erroCampo(w, "naoPerturbe")
		return
	}
	if err := s.banco.GuardarAviso(r.Context(), c.ID, strings.ToLower(*corpo.Token), *corpo.Ambiente, chave,
		*corpo.NaoPerturbe); err != nil {
		erroDoBanco(w, err)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}

// DELETE /api/v1/computadores/eu/aviso: o iPhone apaga o registro dele. Sem registro, também 204. Só para celular.
func (s *servidor) apagarAviso(w http.ResponseWriter, r *http.Request) {
	c, _ := computadorDe(r)
	if c.Tipo != banco.TipoCelular {
		escreverErro(w, http.StatusForbidden, "proibido", nil)
		return
	}
	if err := s.banco.ApagarAviso(r.Context(), c.ID); err != nil {
		erroDoBanco(w, err)
		return
	}
	w.WriteHeader(http.StatusNoContent)
}
