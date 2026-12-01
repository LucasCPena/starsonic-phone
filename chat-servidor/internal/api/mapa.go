package api

import (
	"errors"
	"net/http"
	"strconv"
	"strings"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/mapa"
)

// maxMapa é quantas imagens do mapa por minuto um computador pede, numa janela só delas: fora dos 600 do geral.
const maxMapa = 1200

// creditoDoMapa é o crédito que o mapa mostra: o do Mapa, ou o padrão quando a API não tem um.
func (s *servidor) creditoDoMapa() string {
	if s.mapa != nil {
		return s.mapa.Credito()
	}
	return creditoMapa
}

// inteiroDoCaminho lê um inteiro escrito só com dígitos, sem zero à esquerda (assim cada imagem tem um endereço só).
func inteiroDoCaminho(s string) (int, bool) {
	if s == "" || len(s) > 9 {
		return 0, false
	}
	n, err := strconv.Atoi(s)
	return n, err == nil && strconv.Itoa(n) == s
}

// GET /api/v1/mapa/{z}/{x}/{y}.png: a imagem do mapa, só para o PC marcado com "Mostra o mapa". O {y}.png é um
// segmento só do caminho (o ServeMux não parte um segmento).
//
// Nada do pedido (o z, o x, o y) vai para o log nem para uma mensagem de erro.
func (s *servidor) imagemDoMapa(w http.ResponseWriter, r *http.Request) {
	_, emp, ok := computadorDoMapa(w, r)
	if !ok {
		return
	}
	z, okZ := inteiroDoCaminho(r.PathValue("z"))
	x, okX := inteiroDoCaminho(r.PathValue("x"))
	y, okY := inteiroDoCaminho(strings.TrimSuffix(r.PathValue("arquivo"), ".png"))
	if !okZ || !okX || !okY || !strings.HasSuffix(r.PathValue("arquivo"), ".png") {
		escreverErro(w, http.StatusBadRequest, "invalido", nil)
		return
	}
	dados, err := s.mapa.Imagem(r.Context(), emp.ID, z, x, y)
	switch {
	case errors.Is(err, mapa.ErrForaDoMapa):
		escreverErro(w, http.StatusBadRequest, "invalido", nil)
		return
	case err != nil:
		escreverErro(w, http.StatusServiceUnavailable, "mapa", nil)
		return
	}
	w.Header().Set("Content-Type", "image/png")
	w.Header().Set("Cache-Control", "private, max-age=86400")
	w.Header().Set("Content-Length", strconv.Itoa(len(dados)))
	w.Write(dados)
}
