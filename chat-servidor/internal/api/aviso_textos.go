package api

import (
	"strings"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
)

// Os textos do aviso do iPhone são os do aviso do PC (windows/ui/src/chat/formato.ts e textos.ts): o iPhone mostra o
// que o Windows mostra.
const (
	comecoNoAviso        = 120 // o COMECO_NO_AVISO do PC, em pontos de código
	fotoNoAviso          = "Foto"
	arquivoNoAviso       = "Arquivo: "
	seuChatEntrouEmOutro = "Seu chat entrou em outro computador: "
)

// marcasDeDirecao são os caracteres que trocam a direção do texto (o MARCAS_DE_DIRECAO do PC): o nome
// "Proposta<U+202E>fdp.exe" aparece como outro nome.
var marcasDeDirecao = strings.NewReplacer(
	"\u061C", "", "\u200E", "", "\u200F", "",
	"\u202A", "", "\u202B", "", "\u202C", "", "\u202D", "", "\u202E", "",
	"\u2066", "", "\u2067", "", "\u2068", "", "\u2069", "",
)

// tituloDoAviso é o título do aviso: o nome de quem escreveu e, no grupo, "<nome> no <grupo>".
func tituloDoAviso(tipoConversa, nomeDoGrupo, nomeDoAutor string) string {
	if tipoConversa == "grupo" {
		return nomeDoAutor + " no " + nomeDoGrupo
	}
	return nomeDoAutor
}

// textoDoAviso é o texto do aviso: o começo da mensagem (120 pontos de código, com "…" quando corta), "Foto", ou
// "Arquivo: <nome>", com o nome sem as marcas de direção.
func textoDoAviso(m banco.Mensagem) string {
	if m.Tipo == "arquivo" {
		if m.Arquivo != nil && m.Arquivo.Foto {
			return fotoNoAviso
		}
		nome := ""
		if m.Arquivo != nil {
			nome = m.Arquivo.Nome
		}
		return arquivoNoAviso + marcasDeDirecao.Replace(nome)
	}
	pontos := []rune(m.Texto)
	if len(pontos) <= comecoNoAviso {
		return m.Texto
	}
	return string(pontos[:comecoNoAviso]) + "…"
}

// textoDoComputadorNovo é o texto do aviso do computador novo, o do PC.
func textoDoComputadorNovo(nome string) string { return seuChatEntrouEmOutro + nome }
