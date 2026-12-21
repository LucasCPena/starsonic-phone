// Package aviso leva ao iPhone, pelo serviço de avisos da Apple (o APNs), o aviso de mensagem nova do chat, o número
// de não lidas e o aviso do computador novo (seção 15 do docs/chat-protocolo.md).
//
// O nome e o texto do aviso vão cifrados com a chave do aviso do aparelho: a Apple entrega, mas não lê. No iPhone, a
// extensão das notificações abre o cifrado e põe o nome e o texto na notificação.
package aviso

import (
	"crypto/aes"
	"crypto/cipher"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
)

// TamanhoDaChave é o tamanho da chave do aviso de um aparelho: 32 bytes (AES-256).
const TamanhoDaChave = 32

const tamanhoDoNonce = 12 // o nonce padrão do GCM

// claro é o que vai cifrado: o título e o texto da notificação.
type claro struct {
	Titulo string `json:"titulo"`
	Texto  string `json:"texto"`
}

// Cifrar cifra o título e o texto com a chave do aviso do aparelho, em AES-256-GCM e sem dados adicionais. O nonce
// (12 bytes) é lido do aleatorio. O resultado é o base64 padrão de nonce || texto cifrado || marca.
func Cifrar(chave []byte, titulo, texto string, aleatorio io.Reader) (string, error) {
	gcm, err := novoGCM(chave)
	if err != nil {
		return "", err
	}
	textoClaro, err := json.Marshal(claro{Titulo: titulo, Texto: texto})
	if err != nil {
		return "", fmt.Errorf("aviso: o texto claro: %w", err)
	}
	nonce := make([]byte, tamanhoDoNonce, tamanhoDoNonce+len(textoClaro)+gcm.Overhead())
	if _, err := io.ReadFull(aleatorio, nonce); err != nil {
		return "", fmt.Errorf("aviso: o nonce: %w", err)
	}
	return base64.StdEncoding.EncodeToString(gcm.Seal(nonce, nonce, textoClaro, nil)), nil
}

// Decifrar abre o que o Cifrar fez. Ele recusa um cifrado que não é base64, curto demais ou mexido.
func Decifrar(chave []byte, cifrado string) (titulo, texto string, err error) {
	gcm, err := novoGCM(chave)
	if err != nil {
		return "", "", err
	}
	dados, err := base64.StdEncoding.DecodeString(cifrado)
	if err != nil {
		return "", "", errors.New("aviso: o cifrado não é base64")
	}
	if len(dados) < tamanhoDoNonce+gcm.Overhead() {
		return "", "", errors.New("aviso: o cifrado é curto demais")
	}
	textoClaro, err := gcm.Open(nil, dados[:tamanhoDoNonce], dados[tamanhoDoNonce:], nil)
	if err != nil {
		return "", "", errors.New("aviso: o cifrado não confere com a chave")
	}
	var c claro
	if err := json.Unmarshal(textoClaro, &c); err != nil {
		return "", "", errors.New("aviso: o texto claro não é o JSON esperado")
	}
	return c.Titulo, c.Texto, nil
}

func novoGCM(chave []byte) (cipher.AEAD, error) {
	if len(chave) != TamanhoDaChave {
		return nil, fmt.Errorf("aviso: a chave do aviso tem %d bytes; queria %d", len(chave), TamanhoDaChave)
	}
	bloco, err := aes.NewCipher(chave)
	if err != nil {
		return nil, fmt.Errorf("aviso: a cifra: %w", err)
	}
	return cipher.NewGCM(bloco)
}
