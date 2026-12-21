package aviso

import (
	"encoding/json"
	"fmt"
	"io"
)

// Topico é o identificador do app do iPhone (o apns-topic).
const Topico = "br.com.starsonic.phone"

// Os textos que não dizem nada, os que a Apple vê. A extensão das notificações do iPhone troca pelos cifrados.
const (
	TituloGenerico          = "Chat"
	TextoGenerico           = "Nova mensagem"
	TextoGenericoComputador = "Seu chat entrou em outro computador"
)

// Tipo é o tipo do aviso.
type Tipo int

const (
	Mensagem       Tipo = iota + 1 // a mensagem nova: alerta, som, número e o cifrado
	Numero                         // só o número de não lidas (o Não perturbe e o lido em outro aparelho)
	ComputadorNovo                 // o aviso do computador novo: alerta, som e o cifrado, sem o número
)

// Envio é um aviso para um iPhone registrado.
type Envio struct {
	ComputadorID int64
	Token        string // em hexadecimal minúsculo
	Ambiente     string // "producao" ou "teste"
	Chave        []byte // a chave do aviso do aparelho: 32 bytes
	Tipo         Tipo
	Conversa     int64  // Mensagem: a conversa; ComputadorNovo: 0
	Mensagem     int64  // Mensagem: o id da mensagem
	Titulo       string // Mensagem e ComputadorNovo: o título que vai cifrado
	Texto        string // Mensagem e ComputadorNovo: o texto que vai cifrado
	Numero       int    // Mensagem e Numero: as não lidas da pessoa (o badge)
}

// Pedido é o que vai à Apple além do token: o corpo e os cabeçalhos que mudam com o tipo.
type Pedido struct {
	Corpo      []byte
	Prioridade string // apns-priority: "10" (Mensagem e ComputadorNovo) ou "5" (Numero)
	Agrupar    string // apns-collapse-id: "conversa-<id>", "numero" ou "computador"
}

type alerta struct {
	Title string `json:"title"`
	Body  string `json:"body"`
}

type apsDaMensagem struct {
	Alert          alerta `json:"alert"`
	Sound          string `json:"sound"`
	Badge          int    `json:"badge"`
	ThreadID       string `json:"thread-id"`
	MutableContent int    `json:"mutable-content"`
}

type corpoDaMensagem struct {
	Aps      apsDaMensagem `json:"aps"`
	Conversa int64         `json:"conversa"`
	Mensagem int64         `json:"mensagem"`
	Cifrado  string        `json:"cifrado"`
}

type apsDoNumero struct {
	Badge int `json:"badge"`
}

type corpoDoNumero struct {
	Aps apsDoNumero `json:"aps"`
}

type apsDoComputador struct {
	Alert          alerta `json:"alert"`
	Sound          string `json:"sound"`
	ThreadID       string `json:"thread-id"`
	MutableContent int    `json:"mutable-content"`
}

type corpoDoComputador struct {
	Aps      apsDoComputador `json:"aps"`
	Conversa int64           `json:"conversa"`
	Cifrado  string          `json:"cifrado"`
}

// MontarPedido monta o corpo e os cabeçalhos do aviso. O nonce da cifra é lido do aleatorio.
func MontarPedido(e Envio, aleatorio io.Reader) (Pedido, error) {
	var corpo any
	var p Pedido
	switch e.Tipo {
	case Mensagem:
		cifrado, err := Cifrar(e.Chave, e.Titulo, e.Texto, aleatorio)
		if err != nil {
			return Pedido{}, err
		}
		grupo := fmt.Sprintf("conversa-%d", e.Conversa)
		corpo = corpoDaMensagem{
			Aps: apsDaMensagem{Alert: alerta{Title: TituloGenerico, Body: TextoGenerico}, Sound: "default",
				Badge: e.Numero, ThreadID: grupo, MutableContent: 1},
			Conversa: e.Conversa, Mensagem: e.Mensagem, Cifrado: cifrado,
		}
		p.Prioridade, p.Agrupar = "10", grupo
	case Numero:
		corpo = corpoDoNumero{Aps: apsDoNumero{Badge: e.Numero}}
		p.Prioridade, p.Agrupar = "5", "numero"
	case ComputadorNovo:
		cifrado, err := Cifrar(e.Chave, e.Titulo, e.Texto, aleatorio)
		if err != nil {
			return Pedido{}, err
		}
		corpo = corpoDoComputador{
			Aps: apsDoComputador{Alert: alerta{Title: TituloGenerico, Body: TextoGenericoComputador},
				Sound: "default", ThreadID: "computador", MutableContent: 1},
			Conversa: 0, Cifrado: cifrado,
		}
		p.Prioridade, p.Agrupar = "10", "computador"
	default:
		return Pedido{}, fmt.Errorf("aviso: o tipo %d não existe", e.Tipo)
	}
	var err error
	if p.Corpo, err = json.Marshal(corpo); err != nil {
		return Pedido{}, fmt.Errorf("aviso: o corpo: %w", err)
	}
	return p, nil
}
