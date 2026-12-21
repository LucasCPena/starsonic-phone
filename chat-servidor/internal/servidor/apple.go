package servidor

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"io/fs"
	"log/slog"
	"os"
	"path/filepath"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/aviso"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

// NomeDoAppleJSON é o arquivo da chave da Apple, na mesma pasta do config.json.
const NomeDoAppleJSON = "apple.json"

// arquivoApple é o apple.json: o Key ID e o Team ID da chave do APNs e o caminho do .p8 (inteiro, ou a partir da
// pasta do apple.json).
type arquivoApple struct {
	KeyID  string `json:"keyId"`
	TeamID string `json:"teamId"`
	Chave  string `json:"chave"`
}

func desligado(motivo string) string { return "aviso do iPhone: desligado (" + motivo + ")" }

// MontarAviso lê o apple.json da pasta e monta a Apple, com o AoRecusarToken apagando o registro pelo
// ApagarAvisoDoToken. Devolve nil sem o arquivo ou com um erro, e sempre a linha do log que diz o que aconteceu. A
// linha nunca mostra o conteúdo da chave.
func MontarAviso(pasta string, b *banco.Banco, rel tempo.Relogio) (apple *aviso.Apple, linha string) {
	if pasta == "" {
		return nil, desligado("sem o " + NomeDoAppleJSON)
	}
	dados, err := os.ReadFile(filepath.Join(pasta, NomeDoAppleJSON))
	if errors.Is(err, fs.ErrNotExist) {
		return nil, desligado("sem o " + NomeDoAppleJSON)
	}
	if err != nil {
		return nil, desligado("o " + NomeDoAppleJSON + " não se lê")
	}
	var a arquivoApple
	dec := json.NewDecoder(bytes.NewReader(dados))
	dec.DisallowUnknownFields()
	if err := dec.Decode(&a); err != nil {
		return nil, desligado("o " + NomeDoAppleJSON + " não se lê")
	}
	if _, err := dec.Token(); err != io.EOF {
		return nil, desligado("o " + NomeDoAppleJSON + " não se lê")
	}
	caminho := a.Chave
	if caminho != "" && !filepath.IsAbs(caminho) {
		caminho = filepath.Join(pasta, caminho)
	}
	var pemBytes []byte
	if caminho != "" {
		pemBytes, _ = os.ReadFile(caminho) // um .p8 que não se lê cai no LerChave, como uma chave errada
	}
	chave, err := aviso.LerChave(pemBytes, a.KeyID, a.TeamID)
	switch {
	case errors.Is(err, aviso.ErrKeyID):
		return nil, desligado("o keyId tem de ter 10 letras maiúsculas ou números")
	case errors.Is(err, aviso.ErrTeamID):
		return nil, desligado("o teamId tem de ter 10 letras maiúsculas ou números")
	case err != nil:
		return nil, desligado("a chave da Apple não se lê")
	}
	return aviso.NovaApple(aviso.Config{Chave: chave, Relogio: rel, AoRecusarToken: apagarTokenRecusado(b)}),
		"aviso do iPhone: ligado"
}

// apagarTokenRecusado apaga do banco o registro do aparelho cujo token a Apple recusou, se o token ainda é esse.
func apagarTokenRecusado(b *banco.Banco) func(computadorID int64, token string) {
	return func(computadorID int64, token string) {
		if err := b.ApagarAvisoDoToken(context.Background(), computadorID, token); err != nil {
			slog.Error("aviso do iPhone: apagar o token recusado", "aparelho", computadorID, "erro", err)
		}
	}
}
