package api

import (
	"strings"
	"testing"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
)

// Os textos do aviso do iPhone são os do aviso do PC (windows/ui/src/chat/formato.ts e textos.ts).
func TestTituloDoAviso(t *testing.T) {
	if got := tituloDoAviso("dupla", "", "Ana"); got != "Ana" {
		t.Errorf("dupla: %q", got)
	}
	if got := tituloDoAviso("grupo", "Comercial", "Ana"); got != "Ana no Comercial" {
		t.Errorf("grupo: %q", got)
	}
}

func TestTextoDoAviso(t *testing.T) {
	casos := []struct {
		nome   string
		m      banco.Mensagem
		queria string
	}{
		{"texto de 120", banco.Mensagem{Tipo: "texto", Texto: strings.Repeat("a", 120)}, strings.Repeat("a", 120)},
		{"121 emojis", banco.Mensagem{Tipo: "texto", Texto: strings.Repeat("🚚", 121)}, strings.Repeat("🚚", 120) + "…"},
		{"foto", banco.Mensagem{Tipo: "arquivo", Arquivo: &banco.Arquivo{Nome: "x.png", Foto: true}}, "Foto"},
		{"arquivo com marca de direção", banco.Mensagem{Tipo: "arquivo",
			Arquivo: &banco.Arquivo{Nome: "\u202eRelatório\u200f.pdf"}}, "Arquivo: Relatório.pdf"},
	}
	for _, c := range casos {
		if got := textoDoAviso(c.m); got != c.queria {
			t.Errorf("%s: %q; queria %q", c.nome, got, c.queria)
		}
	}
}

func TestTextoDoComputadorNovo(t *testing.T) {
	if got := textoDoComputadorNovo("RECEPCAO-02"); got != "Seu chat entrou em outro computador: RECEPCAO-02" {
		t.Errorf("%q", got)
	}
}
