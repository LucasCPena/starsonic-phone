package agenda

import (
	"crypto/tls"
	"errors"
	"log/slog"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"sync"
	"syscall"
	"time"
)

// A rede do leitor: o cliente HTTP que busca as planilhas. O link vem de quem cola, e o servidor não pode virar uma
// porta para a rede de dentro: o cliente só abre o https:// (no modo de teste, também o http://127.0.0.1) e, na conexão
// de cada pedido e de cada redirecionamento, já com o IP que o nome deu, recusa os endereços internos e os desta
// máquina.

// Os prazos do leitor. São variáveis para os testes poderem encurtar.
var (
	// prazoConexao é o tempo da conexão de cada pedido, com o TLS.
	prazoConexao = 10 * time.Second
	// prazoLeitura é o tempo da leitura inteira: as conexões, os redirecionamentos e o corpo.
	prazoLeitura = 60 * time.Second
)

// maxRedirecionamentos é quantos redirecionamentos o leitor segue.
const maxRedirecionamentos = 5

// errEnderecoRecusado é o erro da conexão a um endereço que o leitor não abre. Ele não leva o endereço.
var errEnderecoRecusado = errors.New("agenda: endereço recusado")

// faixasRecusadas são as faixas recusadas além das que o netip confere (IsLoopback, IsPrivate...):
//   - a do NAT das operadoras (100.64.0.0/10), a do IETF (192.0.0.0/24) e a dos testes de desempenho (198.18.0.0/15);
//   - o resto do 0.0.0.0/8 e o reservado 240.0.0.0/4 (com o 255.255.255.255);
//   - os IPv6 que levam a um IPv4, que pode ser um da rede de dentro: o NAT64 (64:ff9b::/96), o NAT64 local
//     (64:ff9b:1::/48), o 6to4 (2002::/16) e o Teredo (2001::/32).
var faixasRecusadas = []netip.Prefix{
	netip.MustParsePrefix("100.64.0.0/10"),
	netip.MustParsePrefix("192.0.0.0/24"),
	netip.MustParsePrefix("198.18.0.0/15"),
	netip.MustParsePrefix("0.0.0.0/8"),
	netip.MustParsePrefix("240.0.0.0/4"),
	netip.MustParsePrefix("64:ff9b::/96"),
	netip.MustParsePrefix("64:ff9b:1::/48"),
	netip.MustParsePrefix("2002::/16"),
	netip.MustParsePrefix("2001::/32"),
}

// localDeTeste é o único endereço recusado que o modo de teste abre.
var localDeTeste = netip.MustParseAddr("127.0.0.1")

// enderecosDaMaquina são os endereços desta máquina. É uma variável para o teste poder trocar.
var enderecosDaMaquina = net.InterfaceAddrs

// avisoSemEnderecos põe no log, uma vez só, que o leitor não abre nada porque não leu os endereços desta máquina. É
// uma variável para o teste poder começar de novo.
var avisoSemEnderecos = new(sync.Once)

// permitido diz se o leitor abre uma conexão para o ip. Ele recusa os endereços de loopback, privados, link-local,
// multicast e não especificados, os das faixasRecusadas e os desta máquina. O IPv4 dentro do IPv6 (::ffff:a.b.c.d) é
// julgado como IPv4. No modo de teste, só o 127.0.0.1 passa, entre esses.
func permitido(ip netip.Addr, teste bool) bool {
	ip = ip.Unmap().WithZone("")
	if teste && ip == localDeTeste {
		return true
	}
	if !ip.IsValid() || ip.IsLoopback() || ip.IsPrivate() || ip.IsLinkLocalUnicast() || ip.IsMulticast() ||
		ip.IsUnspecified() {
		return false
	}
	for _, faixa := range faixasRecusadas {
		if faixa.Contains(ip) {
			return false
		}
	}
	return !daMaquina(ip)
}

// daMaquina diz se o ip é um endereço desta máquina. Os endereços são lidos a cada conexão (eles mudam); sem a lista
// deles, diz que sim: o leitor não sabe o que é desta máquina, e não abre nada. O log diz isso uma vez só (sem ele,
// toda leitura mostraria só o "Não consegui abrir o link", e o técnico iria mexer no compartilhamento da planilha).
func daMaquina(ip netip.Addr) bool {
	enderecos, err := enderecosDaMaquina()
	if err != nil {
		avisoSemEnderecos.Do(func() {
			slog.Warn("lista da empresa: nenhum endereço é aberto, porque não deu para ler os endereços desta máquina")
		})
		return true
	}
	for _, e := range enderecos {
		var bruto net.IP
		switch e := e.(type) {
		case *net.IPNet:
			bruto = e.IP
		case *net.IPAddr:
			bruto = e.IP
		}
		if daqui, ok := netip.AddrFromSlice(bruto); ok && daqui.Unmap() == ip {
			return true
		}
	}
	return false
}

// segue diz se o leitor segue um redirecionamento para o endereço: só o https:// e, no modo de teste, também o
// http:// com o host 127.0.0.1 (com qualquer porta).
func segue(u *url.URL, teste bool) bool {
	return u.Scheme == "https" || teste && u.Scheme == "http" && u.Hostname() == "127.0.0.1"
}

// novoCliente é o cliente do leitor:
//   - a conexão de cada pedido passa pelo permitido, já com o IP (o Control do net.Dialer roda antes de conectar), e
//     a recusa dá o errEnderecoRecusado;
//   - o prazoConexao vale para a conexão com o TLS (o tls.Dialer põe os dois no mesmo prazo), e o prazoLeitura para
//     a leitura inteira;
//   - segue até maxRedirecionamentos, e só para onde o segue deixa; o redirecionamento recusado devolve a resposta
//     3xx, que o ResultadoHTTP julga como sem conexão;
//   - não usa o proxy do ambiente, e não guarda conexões: cada pedido conecta de novo (e passa pelo permitido).
func novoCliente(teste bool) *http.Client {
	discador := &net.Dialer{
		Timeout: prazoConexao,
		Control: func(_, endereco string, _ syscall.RawConn) error {
			destino, err := netip.ParseAddrPort(endereco)
			if err != nil || !permitido(destino.Addr(), teste) {
				return errEnderecoRecusado
			}
			return nil
		},
	}
	return &http.Client{
		Transport: &http.Transport{
			Proxy:             nil, // nunca o proxy do ambiente
			DialContext:       discador.DialContext,
			DialTLSContext:    (&tls.Dialer{NetDialer: discador}).DialContext,
			DisableKeepAlives: true,
		},
		CheckRedirect: func(pedido *http.Request, anteriores []*http.Request) error {
			if len(anteriores) > maxRedirecionamentos || !segue(pedido.URL, teste) {
				return http.ErrUseLastResponse
			}
			return nil
		},
		Timeout: prazoLeitura,
	}
}
