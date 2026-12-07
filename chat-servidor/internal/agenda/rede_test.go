package agenda

import (
	"errors"
	"io"
	"net"
	"net/http"
	"net/http/httptest"
	"net/netip"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

// Os testes da rede do leitor: os endereços que ele abre e a recusa na conexão.

func TestPermitido(t *testing.T) {
	casos := []struct {
		ip       string
		semTeste bool // permitido(ip, false)
		comTeste bool // permitido(ip, true)
	}{
		// O loopback e os não especificados: só o 127.0.0.1 passa, e só no modo de teste.
		{"127.0.0.1", false, true},
		{"127.0.0.2", false, false},
		{"::1", false, false},
		{"0.0.0.0", false, false},
		{"::", false, false},
		// Os privados.
		{"10.1.2.3", false, false},
		{"172.16.0.1", false, false},
		{"192.168.1.1", false, false},
		{"fc00::1", false, false},
		// Os link-local (o 169.254.169.254 é o dos metadados das nuvens).
		{"169.254.169.254", false, false},
		{"fe80::1", false, false},
		// As faixas a mais: o NAT das operadoras, a do IETF e a dos testes de desempenho.
		{"100.64.0.1", false, false},
		{"192.0.0.8", false, false},
		{"198.18.0.1", false, false},
		// O resto do 0.0.0.0/8 e o 240.0.0.0/4 (o reservado, com o 255.255.255.255).
		{"0.1.2.3", false, false},
		{"240.0.0.1", false, false},
		// Os IPv6 que levam a um IPv4: o NAT64 (o 64:ff9b::a00:1 chega ao 10.0.0.1), o NAT64 local, o 6to4 e o Teredo.
		{"64:ff9b::a00:1", false, false},
		{"64:ff9b:1::a00:1", false, false},
		{"2002:a00:1::1", false, false},
		{"2001::a00:1", false, false},
		// O multicast.
		{"224.0.0.1", false, false},
		// O IPv4 dentro do IPv6 é julgado como IPv4.
		{"::ffff:10.0.0.1", false, false},
		{"::ffff:127.0.0.1", false, true},
		{"::ffff:8.8.8.8", true, true},
		// Os da internet.
		{"8.8.8.8", true, true},
		{"200.160.2.3", true, true},
		{"2606:4700::1111", true, true},
		{"2001:4860:4860::8888", true, true}, // fora do 2001::/32 do Teredo
	}
	for _, c := range casos {
		ip := netip.MustParseAddr(c.ip)
		if got := permitido(ip, false); got != c.semTeste {
			t.Errorf("permitido(%s, false) = %v; queria %v", c.ip, got, c.semTeste)
		}
		if got := permitido(ip, true); got != c.comTeste {
			t.Errorf("permitido(%s, true) = %v; queria %v", c.ip, got, c.comTeste)
		}
	}
}

func TestPermitido_EnderecoDestaMaquina(t *testing.T) {
	enderecos, err := net.InterfaceAddrs()
	if err != nil {
		t.Fatalf("net.InterfaceAddrs: %v", err)
	}
	achou := false
	for _, e := range enderecos {
		rede, ok := e.(*net.IPNet)
		if !ok {
			continue
		}
		ip, ok := netip.AddrFromSlice(rede.IP)
		if !ok || ip.Unmap().IsLoopback() {
			continue
		}
		achou = true
		for _, teste := range []bool{false, true} {
			if permitido(ip, teste) {
				t.Errorf("permitido(%s, %v) = true; é um endereço desta máquina", ip, teste)
			}
		}
	}
	if !achou {
		t.Skip("esta máquina só tem endereços de loopback")
	}
}

// Um endereço da internet que fosse desta máquina também é recusado: a regra não depende de o endereço ser privado.
func TestPermitido_EnderecoPublicoDestaMaquina(t *testing.T) {
	antes := enderecosDaMaquina
	t.Cleanup(func() { enderecosDaMaquina = antes })
	enderecosDaMaquina = func() ([]net.Addr, error) {
		return []net.Addr{&net.IPNet{IP: net.ParseIP("200.160.2.3"), Mask: net.CIDRMask(24, 32)}}, nil
	}
	if permitido(netip.MustParseAddr("200.160.2.3"), false) {
		t.Error("permitido(200.160.2.3) = true; é um endereço desta máquina")
	}
	if !permitido(netip.MustParseAddr("200.160.2.4"), false) {
		t.Error("permitido(200.160.2.4) = false; não é desta máquina")
	}
}

// Sem a lista dos endereços desta máquina, o leitor não sabe o que é dela: nada passa.
func TestPermitido_SemOsEnderecosDestaMaquina(t *testing.T) {
	antes := enderecosDaMaquina
	t.Cleanup(func() { enderecosDaMaquina = antes })
	enderecosDaMaquina = func() ([]net.Addr, error) { return nil, errors.New("sem a lista") }
	if permitido(netip.MustParseAddr("8.8.8.8"), false) {
		t.Error("permitido(8.8.8.8) sem a lista desta máquina = true; queria false")
	}
}

// Sem a lista dos endereços desta máquina, o log diz por que o leitor não abre nada, uma vez só (e não a cada conexão).
func TestPermitido_SemOsEnderecosDestaMaquinaAvisaUmaVez(t *testing.T) {
	log := capturarLog(t)
	encurtar(t, &avisoSemEnderecos, new(sync.Once))
	encurtar(t, &enderecosDaMaquina, func() ([]net.Addr, error) { return nil, errors.New("sem a lista") })
	for range 3 {
		permitido(netip.MustParseAddr("8.8.8.8"), false)
	}
	aviso := "nenhum endereço é aberto, porque não deu para ler os endereços desta máquina"
	if n := strings.Count(log.String(), aviso); n != 1 {
		t.Fatalf("o aviso apareceu %d vezes; queria 1:\n%s", n, log.String())
	}
}

// O leitor não usa o proxy do ambiente (o HTTPS_PROXY da máquina): a conexão é sempre a dele, e é ela que passa pelo
// permitido.
func TestNovoCliente_SemProxy(t *testing.T) {
	for _, teste := range []bool{false, true} {
		transporte, ok := novoCliente(teste).Transport.(*http.Transport)
		if !ok || transporte.Proxy != nil {
			t.Fatalf("novoCliente(%v): o transporte usa o proxy do ambiente", teste)
		}
	}
}

// O prazo da conexão vale para a conexão com o TLS: um servidor que aceita a conexão e não responde ao TLS esgota o
// prazoConexao, e não o prazoLeitura.
func TestDiscar_PrazoDaConexaoComOTLS(t *testing.T) {
	encurtar(t, &prazoConexao, 200*time.Millisecond)
	encurtar(t, &prazoLeitura, 30*time.Second)
	escuta, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { escuta.Close() })
	go func() {
		for {
			conexao, err := escuta.Accept()
			if err != nil {
				return
			}
			go func() { // lê o que chega e não responde nada, até o cliente desistir
				io.Copy(io.Discard, conexao)
				conexao.Close()
			}()
		}
	}()

	inicio := time.Now()
	resp, err := novoCliente(true).Get("https://" + escuta.Addr().String() + "/")
	if err == nil {
		resp.Body.Close()
		t.Fatal("o GET deu certo sem o TLS")
	}
	if d := time.Since(inicio); d > 5*time.Second {
		t.Fatalf("o GET desistiu em %v; queria no prazo da conexão, de 200 ms", d)
	}
}

func TestDiscar_RecusaAntesDeConectar(t *testing.T) {
	var conexoes atomic.Int32
	srv := httptest.NewUnstartedServer(http.HandlerFunc(func(http.ResponseWriter, *http.Request) {}))
	srv.Config.ConnState = func(_ net.Conn, estado http.ConnState) {
		if estado == http.StateNew {
			conexoes.Add(1)
		}
	}
	srv.StartTLS()
	t.Cleanup(srv.Close)

	resp, err := novoCliente(false).Get(srv.URL + "/")
	if err == nil {
		resp.Body.Close()
	}
	if !errors.Is(err, errEnderecoRecusado) {
		t.Fatalf("erro = %v; queria o errEnderecoRecusado", err)
	}
	// Uma conexão de prova, que o servidor aceita. Ele aceita as conexões na ordem em que chegam: uma do cliente, se
	// tivesse havido, teria chegado antes desta.
	prova, err := srv.Client().Get(srv.URL + "/")
	if err != nil {
		t.Fatalf("a conexão de prova: %v", err)
	}
	prova.Body.Close()
	if n := conexoes.Load(); n != 1 {
		t.Fatalf("o servidor viu %d conexões; queria só a de prova", n)
	}
}
