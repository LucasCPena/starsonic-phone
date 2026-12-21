package api

import (
	"errors"
	"log/slog"
	"net/http"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/regras"
)

// pessoaJSON é a Pessoa da seção 4 do protocolo.
type pessoaJSON struct {
	ID    int64  `json:"id"`
	Ramal string `json:"ramal"`
	Nome  string `json:"nome"`
	Saiu  bool   `json:"saiu"`
}

func novaPessoaJSON(p banco.Pessoa) pessoaJSON {
	return pessoaJSON{ID: p.ID, Ramal: p.Ramal, Nome: p.Nome, Saiu: p.Saiu}
}

// eventoComputadorNovo avisa a pessoa de um computador novo dela (seção 7 do protocolo).
type eventoComputadorNovo struct {
	Tipo       string `json:"tipo"`
	Computador string `json:"computador"`
}

// POST /api/v1/pessoas/eu: o computador passa a agir como a pessoa do ramal.
func (s *servidor) entrarComoPessoa(w http.ResponseWriter, r *http.Request) {
	c, _ := computadorDe(r)
	var corpo struct {
		Ramal string `json:"ramal"`
		Nome  string `json:"nome"`
	}
	if !lerJSON(w, r, &corpo) {
		return
	}
	ramal, err := regras.Ramal(corpo.Ramal)
	if err != nil {
		erroCampo(w, "ramal")
		return
	}
	nome, err := regras.NomePessoa(corpo.Nome)
	if err != nil {
		erroCampo(w, "nome")
		return
	}

	soltar := s.travar(c.ID)
	p, outros, err := s.banco.EntrarComoPessoa(r.Context(), c.ID, c.EmpresaID, ramal, nome)
	if err == nil {
		s.hub.DefinirPessoa(c.ID, p.ID)
	}
	soltar()
	if errors.Is(err, banco.ErrNaoEncontrado) {
		// O computador saiu entre a conferência da chave e a entrada.
		escreverErro(w, http.StatusUnauthorized, "chave", nil)
		return
	}
	if err != nil {
		erroServidor(w, err)
		return
	}
	if c.Tipo == banco.TipoCelular && c.PessoaID != 0 && c.PessoaID != p.ID {
		// O celular passou para outra pessoa: o que ele mandou da pessoa de antes não vale mais.
		if s.localizacao != nil {
			for _, id := range s.localizacao.Memoria().ApagarDoComputador(c.EmpresaID, c.ID) {
				s.localizacao.AvisarMotorista(r.Context(), c.EmpresaID, id)
			}
		}
		// E o registro do aviso do iPhone sai: o app registra de novo, com uma chave do aviso nova, e um aviso
		// feito para a pessoa de antes não se abre mais nele.
		if err := s.banco.ApagarAviso(r.Context(), c.ID); err != nil {
			slog.Error("aviso do iPhone: o registro não saiu na troca de pessoa", "aparelho", c.ID, "erro", err)
		}
	}
	if len(outros) > 0 {
		s.hub.ParaComputadores(outros, eventoComputadorNovo{Tipo: "computadorNovo", Computador: c.Nome})
		s.iphone.computadorNovo(p.ID, outros, c.Nome)
	}
	escreverJSON(w, http.StatusOK, map[string]any{"pessoa": novaPessoaJSON(p)})
}

// GET /api/v1/pessoas: os colegas da pessoa da vez.
func (s *servidor) colegas(w http.ResponseWriter, r *http.Request) {
	c, _ := computadorDe(r)
	lista, err := s.banco.Colegas(r.Context(), c.EmpresaID, c.PessoaID)
	if err != nil {
		erroServidor(w, err)
		return
	}
	pessoas := make([]pessoaJSON, 0, len(lista))
	for _, p := range lista {
		pessoas = append(pessoas, novaPessoaJSON(p))
	}
	escreverJSON(w, http.StatusOK, map[string]any{"pessoas": pessoas})
}
