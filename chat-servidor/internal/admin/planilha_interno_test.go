package admin

import (
	"slices"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
)

func TestSituacaoDaLista(t *testing.T) {
	agora := time.Date(2026, 11, 4, 12, 0, 0, 0, time.UTC) // 09:00 em Brasília
	hoje := agora.UnixMilli()
	ontem := agora.Add(-24 * time.Hour).UnixMilli()
	for _, c := range []struct {
		nome           string
		lista          banco.ListaDeContatos
		temLink, lendo bool
		quero          []string
	}{
		{"lendo", banco.ListaDeContatos{Link: "x", LidaEm: hoje, Quantos: 3}, true, true,
			[]string{"Lendo a planilha…"}},
		{"lendo, com erro de antes", banco.ListaDeContatos{Link: "x", Erro: "conexao"}, true, true,
			[]string{"Lendo a planilha…"}},
		{"erro sem leitura boa", banco.ListaDeContatos{Link: "x", Erro: "fechado"}, true, false,
			[]string{"Não consegui abrir o link. Confira se a planilha está compartilhada para qualquer pessoa com o link."}},
		{"erro com leitura boa", banco.ListaDeContatos{Link: "x", Erro: "conexao", LidaEm: hoje, Quantos: 3}, true, false,
			[]string{"Sem conexão com a planilha. Fica a última lista.", "Última lista: às 09:00 · 3 contatos"}},
		{"leitura de hoje", banco.ListaDeContatos{Link: "x", LidaEm: hoje, Quantos: 230}, true, false,
			[]string{"Atualizada às 09:00 · 230 contatos"}},
		{"leitura de ontem", banco.ListaDeContatos{Link: "x", LidaEm: ontem, Quantos: 1}, true, false,
			[]string{"Atualizada em 03/11 às 09:00 · 1 contato"}},
		{"sem contatos", banco.ListaDeContatos{Link: "x", LidaEm: hoje}, true, false,
			[]string{"Atualizada às 09:00 · 0 contatos"}},
		{"com link e sem leitura", banco.ListaDeContatos{Link: "x"}, true, false, nil},
		{"sem link", banco.ListaDeContatos{}, false, false, nil},
		{"sem link, lendo", banco.ListaDeContatos{}, false, true, nil},
	} {
		t.Run(c.nome, func(t *testing.T) {
			got := situacaoDaLista(c.lista, c.temLink, c.lendo, agora)
			if !slices.Equal(got, c.quero) {
				t.Fatalf("situacaoDaLista = %q; queria %q", got, c.quero)
			}
		})
	}
}
