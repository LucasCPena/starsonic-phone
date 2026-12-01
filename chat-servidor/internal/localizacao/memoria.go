// Package localizacao guarda a última posição de cada motorista, só na memória do servidor, e avisa os mapas.
// A posição nunca vai para o banco, para a cópia de segurança, para o log nem para uma mensagem de erro.
package localizacao

import (
	"sort"
	"sync"
	"time"
)

// Posicao é onde o motorista estava. Em é o instante em que a posição foi tirada (a chegada menos a idade
// que o celular disse), e não depende do relógio do celular.
type Posicao struct {
	Lat, Lon, Precisao float64
	Em                 time.Time
}

// Dado é o que o servidor guarda de uma pessoa: a posição, ou o aviso de que o celular está sem localização.
type Dado struct {
	Posicao        *Posicao
	SemLocalizacao bool
	Chegou         time.Time // quando o servidor recebeu
	Computador     int64     // o celular que mandou
}

// Memoria guarda um Dado por pessoa, separado por empresa. É segura entre goroutines.
type Memoria struct {
	mu       sync.Mutex
	empresas map[int64]map[int64]Dado
}

// NovaMemoria cria a memória vazia.
func NovaMemoria() *Memoria { return &Memoria{empresas: map[int64]map[int64]Dado{}} }

// Guardar põe o dado da pessoa, no lugar do que havia. A posição é copiada.
func (m *Memoria) Guardar(empresaID, pessoaID int64, d Dado) {
	d = copiar(d)
	m.mu.Lock()
	defer m.mu.Unlock()
	if m.empresas[empresaID] == nil {
		m.empresas[empresaID] = map[int64]Dado{}
	}
	m.empresas[empresaID][pessoaID] = d
}

// Dado devolve o dado da pessoa (uma cópia), ou falso se não há.
func (m *Memoria) Dado(empresaID, pessoaID int64) (Dado, bool) {
	m.mu.Lock()
	defer m.mu.Unlock()
	d, ok := m.empresas[empresaID][pessoaID]
	return copiar(d), ok
}

// DaEmpresa devolve uma cópia dos dados da empresa, por pessoa: mudá-la não muda a memória.
func (m *Memoria) DaEmpresa(empresaID int64) map[int64]Dado {
	m.mu.Lock()
	defer m.mu.Unlock()
	copia := make(map[int64]Dado, len(m.empresas[empresaID]))
	for id, d := range m.empresas[empresaID] {
		copia[id] = copiar(d)
	}
	return copia
}

// Apagar tira o dado da pessoa e diz se havia.
func (m *Memoria) Apagar(empresaID, pessoaID int64) bool {
	m.mu.Lock()
	defer m.mu.Unlock()
	_, ok := m.empresas[empresaID][pessoaID]
	delete(m.empresas[empresaID], pessoaID)
	m.limpar(empresaID)
	return ok
}

// ApagarSe tira o dado da pessoa só se foi esse celular que o mandou, e diz se tirou. Um dado de outro celular da
// mesma pessoa fica.
func (m *Memoria) ApagarSe(empresaID, pessoaID, computadorID int64) bool {
	m.mu.Lock()
	defer m.mu.Unlock()
	d, ok := m.empresas[empresaID][pessoaID]
	if !ok || d.Computador != computadorID {
		return false
	}
	delete(m.empresas[empresaID], pessoaID)
	m.limpar(empresaID)
	return true
}

// ApagarDoComputador tira os dados que esse celular mandou e devolve as pessoas, em ordem de id.
func (m *Memoria) ApagarDoComputador(empresaID, computadorID int64) []int64 {
	m.mu.Lock()
	defer m.mu.Unlock()
	apagadas := []int64{}
	for id, d := range m.empresas[empresaID] {
		if d.Computador == computadorID {
			apagadas = append(apagadas, id)
			delete(m.empresas[empresaID], id)
		}
	}
	m.limpar(empresaID)
	sort.Slice(apagadas, func(i, j int) bool { return apagadas[i] < apagadas[j] })
	return apagadas
}

// ApagarEmpresa tira todos os dados da empresa e devolve as pessoas, em ordem de id.
func (m *Memoria) ApagarEmpresa(empresaID int64) []int64 {
	m.mu.Lock()
	defer m.mu.Unlock()
	apagadas := make([]int64, 0, len(m.empresas[empresaID]))
	for id := range m.empresas[empresaID] {
		apagadas = append(apagadas, id)
	}
	delete(m.empresas, empresaID)
	sort.Slice(apagadas, func(i, j int) bool { return apagadas[i] < apagadas[j] })
	return apagadas
}

// Empresas são as empresas que têm algum dado na memória, em ordem de id.
func (m *Memoria) Empresas() []int64 {
	m.mu.Lock()
	defer m.mu.Unlock()
	ids := make([]int64, 0, len(m.empresas))
	for id := range m.empresas {
		ids = append(ids, id)
	}
	sort.Slice(ids, func(i, j int) bool { return ids[i] < ids[j] })
	return ids
}

// limpar tira a empresa que ficou sem dados. Quem chama segura o mu.
func (m *Memoria) limpar(empresaID int64) {
	if len(m.empresas[empresaID]) == 0 {
		delete(m.empresas, empresaID)
	}
}

func copiar(d Dado) Dado {
	if d.Posicao != nil {
		p := *d.Posicao
		d.Posicao = &p
	}
	return d
}
