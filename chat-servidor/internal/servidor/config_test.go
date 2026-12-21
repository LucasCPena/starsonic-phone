package servidor

import (
	"path/filepath"
	"strings"
	"testing"
)

func TestConfig_Mapa(t *testing.T) {
	dados := filepath.Join(t.TempDir(), "dados")
	base := `{"endereco":"chat.example.com","dados":` + quote(dados)
	const enderecoPadrao = "https://tile.openstreetmap.org/{z}/{x}/{y}.png"

	ler := func(mapa string) (Config, error) {
		conteudo := base
		if mapa != "" {
			conteudo += `,"mapa":` + mapa
		}
		return LerConfig(escreverConfig(t, conteudo+`}`))
	}
	t.Run("ausente: os padrões", func(t *testing.T) {
		c, err := ler("")
		if err != nil {
			t.Fatal(err)
		}
		if c.Mapa.Endereco != enderecoPadrao || c.Mapa.Credito != "© OpenStreetMap" {
			t.Fatalf("mapa %+v", c.Mapa)
		}
	})
	t.Run("objeto vazio: os padrões", func(t *testing.T) {
		c, err := ler(`{}`)
		if err != nil || c.Mapa.Endereco != enderecoPadrao || c.Mapa.Credito != "© OpenStreetMap" {
			t.Fatalf("mapa %+v, %v", c.Mapa, err)
		}
	})
	t.Run("só o endereço: o crédito é o padrão", func(t *testing.T) {
		c, err := ler(`{"endereco":"https://tiles.example.org/{z}/{x}/{y}.png"}`)
		if err != nil || c.Mapa.Endereco != "https://tiles.example.org/{z}/{x}/{y}.png" ||
			c.Mapa.Credito != "© OpenStreetMap" {
			t.Fatalf("mapa %+v, %v", c.Mapa, err)
		}
	})
	t.Run("só o crédito: o endereço é o padrão", func(t *testing.T) {
		c, err := ler(`{"credito":"© Mapa do Exemplo"}`)
		if err != nil || c.Mapa.Endereco != enderecoPadrao || c.Mapa.Credito != "© Mapa do Exemplo" {
			t.Fatalf("mapa %+v, %v", c.Mapa, err)
		}
	})
	erros := map[string]string{
		"http":                 `{"endereco":"http://tiles.example.org/{z}/{x}/{y}.png"}`,
		"sem {z}":              `{"endereco":"https://tiles.example.org/{x}/{y}.png"}`,
		"sem {x}":              `{"endereco":"https://tiles.example.org/{z}/{y}.png"}`,
		"sem {y}":              `{"endereco":"https://tiles.example.org/{z}/{x}.png"}`,
		"endereço vazio":       `{"endereco":""}`,
		"crédito vazio":        `{"credito":""}`,
		"crédito em branco":    `{"credito":"   "}`,
		"chave desconhecida":   `{"endereco":"https://tiles.example.org/{z}/{x}/{y}.png","cache":"1GB"}`,
		"null":                 `null`,
		"não é um objeto":      `"https://tiles.example.org/{z}/{x}/{y}.png"`,
		"endereço não é texto": `{"endereco":5}`,
	}
	for nome, m := range erros {
		t.Run(nome, func(t *testing.T) {
			if _, err := ler(m); err == nil {
				t.Fatal("esperava erro")
			}
		})
	}
	t.Run("a chave desconhecida é nomeada", func(t *testing.T) {
		_, err := ler(`{"cache":"1GB"}`)
		if err == nil || !strings.Contains(err.Error(), "cache") {
			t.Fatalf("erro %v; queria um que nomeie a chave cache", err)
		}
	})
}

// Sem "origens", a lista padrão tem a origem do app do Windows e a do iPhone.
func TestLerConfig_OrigensPadraoTemOIphone(t *testing.T) {
	dados := filepath.Join(t.TempDir(), "dados")
	c, err := LerConfig(escreverConfig(t, `{"endereco":"chat.example.com","dados":`+quote(dados)+`}`))
	if err != nil {
		t.Fatal(err)
	}
	if strings.Join(c.Origens, " ") != "https://app.starsonic.local starsonic-app://app" {
		t.Fatalf("origens %v", c.Origens)
	}
}
