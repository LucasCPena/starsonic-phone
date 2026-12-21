package aviso

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"errors"
	"regexp"
	"time"
)

// idDaApple é o formato do Key ID e do Team ID da Apple: 10 letras maiúsculas ou números.
var idDaApple = regexp.MustCompile(`^[A-Z0-9]{10}$`)

// Chave é a chave do APNs da conta da Apple (o arquivo .p8), com o Key ID e o Team ID.
type Chave struct {
	KeyID, TeamID string
	privada       *ecdsa.PrivateKey
}

// Os erros do LerChave dizem o que está errado sem mostrar a chave.
var (
	ErrKeyID        = errors.New("o keyId tem de ter 10 letras maiúsculas ou números")
	ErrTeamID       = errors.New("o teamId tem de ter 10 letras maiúsculas ou números")
	ErrChaveDaApple = errors.New("a chave da Apple não se lê: o .p8 tem de ser a chave EC P-256 que a Apple dá")
)

// LerChave lê o .p8 da Apple: o PEM "PRIVATE KEY" (PKCS#8) de uma chave EC P-256. O keyID e o teamID têm 10
// caracteres de [A-Z0-9].
func LerChave(pemBytes []byte, keyID, teamID string) (Chave, error) {
	if !idDaApple.MatchString(keyID) {
		return Chave{}, ErrKeyID
	}
	if !idDaApple.MatchString(teamID) {
		return Chave{}, ErrTeamID
	}
	bloco, _ := pem.Decode(pemBytes)
	if bloco == nil || bloco.Type != "PRIVATE KEY" {
		return Chave{}, ErrChaveDaApple
	}
	k, err := x509.ParsePKCS8PrivateKey(bloco.Bytes)
	if err != nil {
		return Chave{}, ErrChaveDaApple
	}
	ec, ok := k.(*ecdsa.PrivateKey)
	if !ok || ec.Curve != elliptic.P256() {
		return Chave{}, ErrChaveDaApple
	}
	return Chave{KeyID: keyID, TeamID: teamID, privada: ec}, nil
}

// Token é o JWT ES256 da Apple: o cabeçalho {"alg":"ES256","kid":KeyID} e o corpo {"iss":TeamID,"iat":agora.Unix()},
// em base64url sem "=", e a assinatura r||s de 64 bytes.
func (c Chave) Token(agora time.Time) (string, error) {
	if c.privada == nil {
		return "", ErrChaveDaApple
	}
	cab, err := json.Marshal(struct {
		Alg string `json:"alg"`
		Kid string `json:"kid"`
	}{"ES256", c.KeyID})
	if err != nil {
		return "", err
	}
	corpo, err := json.Marshal(struct {
		Iss string `json:"iss"`
		Iat int64  `json:"iat"`
	}{c.TeamID, agora.Unix()})
	if err != nil {
		return "", err
	}
	b64 := base64.RawURLEncoding
	assinado := b64.EncodeToString(cab) + "." + b64.EncodeToString(corpo)
	h := sha256.Sum256([]byte(assinado))
	r, s, err := ecdsa.Sign(rand.Reader, c.privada, h[:])
	if err != nil {
		return "", err
	}
	sig := make([]byte, 64)
	r.FillBytes(sig[:32])
	s.FillBytes(sig[32:])
	return assinado + "." + b64.EncodeToString(sig), nil
}
