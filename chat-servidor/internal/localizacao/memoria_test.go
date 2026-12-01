package localizacao_test

import (
	"reflect"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/localizacao"
)

func TestMemoria_GuardaApagaECopia(t *testing.T) {
	m := localizacao.NovaMemoria()
	em := time.Date(2026, 11, 2, 12, 0, 0, 0, time.UTC)
	m.Guardar(1, 10, localizacao.Dado{Posicao: &localizacao.Posicao{Lat: -23.5, Lon: -46.6, Precisao: 12, Em: em},
		Chegou: em, Computador: 100})
	m.Guardar(1, 11, localizacao.Dado{SemLocalizacao: true, Chegou: em, Computador: 100})
	m.Guardar(1, 12, localizacao.Dado{Posicao: &localizacao.Posicao{Lat: 1, Lon: 2}, Computador: 101})
	m.Guardar(2, 10, localizacao.Dado{Posicao: &localizacao.Posicao{Lat: 3, Lon: 4}, Computador: 100})

	d, ok := m.Dado(1, 10)
	if !ok || d.Posicao == nil || d.Posicao.Lat != -23.5 || d.Computador != 100 {
		t.Fatalf("Dado(1, 10) = %+v, %v", d, ok)
	}
	if _, ok := m.Dado(1, 99); ok {
		t.Fatal("Dado de quem não tem deu verdadeiro")
	}
	if d, ok := m.Dado(2, 11); ok {
		t.Fatalf("a pessoa 11 da empresa 2 não existe, e veio %+v", d)
	}

	// Mudar a cópia não muda a memória.
	copia := m.DaEmpresa(1)
	if len(copia) != 3 {
		t.Fatalf("DaEmpresa(1) tem %d, queria 3", len(copia))
	}
	copia[10].Posicao.Lat = 99
	delete(copia, 11)
	d, _ = m.Dado(1, 10)
	if d.Posicao.Lat != -23.5 {
		t.Fatalf("a memória mudou pela cópia: lat %v", d.Posicao.Lat)
	}
	if _, ok := m.Dado(1, 11); !ok {
		t.Fatal("apagar da cópia apagou da memória")
	}
	d.Posicao.Lat = 77
	if d2, _ := m.Dado(1, 10); d2.Posicao.Lat != -23.5 {
		t.Fatal("mudar o Dado devolvido mudou a memória")
	}

	if !m.Apagar(1, 11) || m.Apagar(1, 11) {
		t.Fatal("Apagar deveria dizer verdadeiro só na primeira vez")
	}
	if got := m.ApagarDoComputador(1, 100); !reflect.DeepEqual(got, []int64{10}) {
		t.Fatalf("ApagarDoComputador = %v, queria [10]", got)
	}
	if got := m.ApagarDoComputador(1, 100); len(got) != 0 {
		t.Fatalf("segunda vez = %v, queria vazio", got)
	}
	if _, ok := m.Dado(2, 10); !ok {
		t.Fatal("apagar da empresa 1 apagou da empresa 2")
	}
	if got := m.ApagarEmpresa(1); !reflect.DeepEqual(got, []int64{12}) {
		t.Fatalf("ApagarEmpresa(1) = %v, queria [12]", got)
	}
	if len(m.DaEmpresa(1)) != 0 || len(m.DaEmpresa(2)) != 1 {
		t.Fatal("depois de apagar a empresa 1, só a 2 devia ter dado")
	}
	if got := m.Empresas(); !reflect.DeepEqual(got, []int64{2}) {
		t.Fatalf("Empresas = %v, queria [2]", got)
	}
}

func TestMemoria_ApagarSe(t *testing.T) {
	m := localizacao.NovaMemoria()
	m.Guardar(1, 10, localizacao.Dado{SemLocalizacao: true, Computador: 100})
	if m.ApagarSe(1, 10, 101) {
		t.Fatal("apagou o dado de outro celular")
	}
	if _, ok := m.Dado(1, 10); !ok {
		t.Fatal("o dado de outro celular sumiu")
	}
	if m.ApagarSe(2, 10, 100) {
		t.Fatal("apagou o dado de outra empresa")
	}
	if !m.ApagarSe(1, 10, 100) {
		t.Fatal("não apagou o dado do próprio celular")
	}
	if _, ok := m.Dado(1, 10); ok {
		t.Fatal("o dado ficou")
	}
	if len(m.Empresas()) != 0 || m.ApagarSe(1, 10, 100) {
		t.Fatal("a empresa vazia ficou, ou apagou de novo")
	}
}
