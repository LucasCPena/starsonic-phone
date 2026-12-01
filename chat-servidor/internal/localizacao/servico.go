package localizacao

import (
	"context"
	"errors"
	"log/slog"
	"slices"
	"sync"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/eventos"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

// intervaloDaVarredura é de quanto em quanto tempo o Rodar olha o expediente das empresas.
const intervaloDaVarredura = 15 * time.Second

// PessoaJSON é a pessoa na forma da API: {"id","ramal","nome","saiu"}.
type PessoaJSON struct {
	ID    int64  `json:"id"`
	Ramal string `json:"ramal"`
	Nome  string `json:"nome"`
	Saiu  bool   `json:"saiu"`
}

// PosicaoJSON é a posição no fio. Em é em milissegundos desde 1970 (UTC).
type PosicaoJSON struct {
	Lat      float64 `json:"lat"`
	Lon      float64 `json:"lon"`
	Precisao float64 `json:"precisao"`
	Em       int64   `json:"em"`
}

// PausaJSON diz quem pausou o motorista e quando (ms desde 1970, UTC).
type PausaJSON struct {
	Por string `json:"por"`
	Em  int64  `json:"em"`
}

// Motorista é o objeto dos eventos e da lista de motoristas. A posição é null quando não há, e também fora do
// expediente; a pausa é null quando o motorista não está pausado.
type Motorista struct {
	Pessoa         PessoaJSON   `json:"pessoa"`
	Posicao        *PosicaoJSON `json:"posicao"`
	SemLocalizacao bool         `json:"semLocalizacao"`
	Pausa          *PausaJSON   `json:"pausa"`
}

// Dentro diz se agora cai dentro do expediente da empresa e quando isso muda (zero: nunca muda). Uma empresa com a
// localização desligada, ou sem expediente gravado, está sempre fora e não muda.
func Dentro(e banco.Empresa, agora time.Time) (dentro bool, muda time.Time) {
	if !e.Localizacao || e.Expediente == nil {
		return false, time.Time{}
	}
	return e.Expediente.Agora(agora)
}

// Servico é o que a API e a página de administração dividem: a memória das posições e os avisos aos mapas.
//
// Os avisos de uma empresa saem na ordem em que o estado foi lido: quem avisa os mapas segura a trava da empresa da
// leitura do estado até a entrega ao hub. Assim, o último aviso na fila de cada mapa leva sempre o estado mais novo.
type Servico struct {
	b   *banco.Banco
	hub *eventos.Hub
	rel tempo.Relogio
	mem *Memoria
	// depoisDeLer, quando não é nil, roda no AvisarMotorista entre a leitura do estado e a entrega do aviso: é a
	// costura do teste da ordem dos avisos (export_test.go).
	depoisDeLer func()

	mu     sync.Mutex
	dentro map[int64]bool // o "dentro do expediente" de cada empresa, na última varredura
	// travas são as travas dos avisos, uma por empresa. Uma trava nunca sai daqui: trocada no meio de um aviso, ela
	// deixaria dois avisos da mesma empresa correrem juntos.
	travas map[int64]*sync.Mutex
}

// Novo cria o serviço, com a memória vazia.
func Novo(b *banco.Banco, hub *eventos.Hub, rel tempo.Relogio) *Servico {
	return &Servico{b: b, hub: hub, rel: rel, mem: NovaMemoria(), dentro: map[int64]bool{},
		travas: map[int64]*sync.Mutex{}}
}

// Memoria devolve a memória das posições.
func (s *Servico) Memoria() *Memoria { return s.mem }

// trava devolve a trava dos avisos da empresa.
func (s *Servico) trava(empresaID int64) *sync.Mutex {
	s.mu.Lock()
	defer s.mu.Unlock()
	t := s.travas[empresaID]
	if t == nil {
		t = &sync.Mutex{}
		s.travas[empresaID] = t
	}
	return t
}

// AvisarMapas manda o evento aos computadores da empresa que mostram o mapa.
func (s *Servico) AvisarMapas(ctx context.Context, empresaID int64, ev any) {
	s.avisar(ctx, empresaID, nil, ev)
}

// avisar entrega o evento, com a trava da empresa.
func (s *Servico) avisar(ctx context.Context, empresaID int64, tambem []int64, ev any) {
	t := s.trava(empresaID)
	t.Lock()
	defer t.Unlock()
	s.entregar(ctx, empresaID, tambem, ev)
}

// entregar lê os computadores do mapa da empresa (mais os de tambem) e entrega o evento ao hub. O ParaComputadores
// só põe o evento na fila de cada conexão, sem esperar (com a fila cheia, aquela conexão fecha com 4002): ele nunca
// espera um WebSocket lento, e por isso pode rodar com a trava da empresa, que quem chama segura.
func (s *Servico) entregar(ctx context.Context, empresaID int64, tambem []int64, ev any) {
	// Quando o aviso sai, a memória já mudou: um cliente que foi embora não pode deixar os mapas sem saber.
	ctx = context.WithoutCancel(ctx)
	ids, err := s.b.ComputadoresDoMapa(ctx, empresaID)
	if err != nil {
		slog.Warn("localizacao: ler os computadores do mapa", "erro", err)
		ids = nil
	}
	for _, id := range tambem {
		if !slices.Contains(ids, id) {
			ids = append(ids, id)
		}
	}
	if len(ids) > 0 {
		s.hub.ParaComputadores(ids, ev)
	}
}

// Motoristas são os motoristas da empresa, na ordem do banco, com a posição da memória. Fora do expediente,
// toda posição sai null, mesmo que a varredura ainda não tenha apagado.
func (s *Servico) Motoristas(ctx context.Context, empresaID int64, agora time.Time) ([]Motorista, error) {
	lista, err := s.b.Motoristas(ctx, empresaID)
	if err != nil {
		return nil, err
	}
	emp, err := s.b.EmpresaPorID(ctx, empresaID)
	if err != nil {
		return nil, err
	}
	dentro, _ := Dentro(emp, agora)
	dados := s.mem.DaEmpresa(empresaID)
	saida := make([]Motorista, 0, len(lista))
	for _, m := range lista {
		mot := Motorista{Pessoa: PessoaJSON{ID: m.ID, Ramal: m.Ramal, Nome: m.Nome, Saiu: m.Saiu}}
		// Uma motorista pausada não mostra posição nem "sem localização", mesmo que a memória ainda tenha.
		if d, ok := dados[m.ID]; ok && m.PausadaEm == 0 {
			mot.SemLocalizacao = d.SemLocalizacao
			if dentro && d.Posicao != nil {
				mot.Posicao = &PosicaoJSON{Lat: d.Posicao.Lat, Lon: d.Posicao.Lon, Precisao: d.Posicao.Precisao,
					Em: d.Posicao.Em.UnixMilli()}
			}
		}
		if m.PausadaEm != 0 {
			mot.Pausa = &PausaJSON{Por: m.PausadaPor, Em: m.PausadaEm}
		}
		saida = append(saida, mot)
	}
	return saida, nil
}

// AvisarMotorista monta o motorista e manda {"tipo":"motorista","motorista":...} aos mapas. Uma pessoa que não
// é motorista da empresa não gera aviso. A trava da empresa vai da leitura do banco e da memória até a entrega.
func (s *Servico) AvisarMotorista(ctx context.Context, empresaID, pessoaID int64) {
	ctx = context.WithoutCancel(ctx) // veja o entregar
	t := s.trava(empresaID)
	t.Lock()
	defer t.Unlock()
	lista, err := s.Motoristas(ctx, empresaID, s.rel.Agora())
	if err != nil {
		slog.Warn("localizacao: montar o motorista", "erro", err)
		return
	}
	if s.depoisDeLer != nil {
		s.depoisDeLer()
	}
	for _, m := range lista {
		if m.Pessoa.ID == pessoaID {
			s.entregar(ctx, empresaID, nil, map[string]any{"tipo": "motorista", "motorista": m})
			return
		}
	}
}

// Conferir roda depois de um celular guardar a posição de pessoaID: confere de novo, no banco, se o celular
// ainda age como essa pessoa e se ela ainda é uma motorista não pausada, apaga o que não vale mais e avisa os mapas.
//
// Se o celular já é de outra pessoa (ou saiu), tira o dado de pessoaID só se foi ele que mandou: o de outro celular da
// mesma pessoa fica. Se pessoaID saiu, perdeu a marca ou está pausada, tira o dado dela. Depois avisa os mapas uma vez,
// com o que a memória e o banco dizem agora. Um erro do banco só vai para o log (sem nenhum valor de posição): o
// pedido já foi aceito, e a varredura do fim do expediente e a próxima mudança limpam o resto.
func (s *Servico) Conferir(ctx context.Context, empresaID, computadorID, pessoaID int64) {
	ctx = context.WithoutCancel(ctx)
	c, err := s.b.ComputadorAtivo(ctx, computadorID)
	switch {
	case errors.Is(err, banco.ErrNaoEncontrado):
		s.mem.ApagarSe(empresaID, pessoaID, computadorID)
	case err != nil:
		slog.Warn("localizacao: reler o celular", "erro", err)
	case c.PessoaID != pessoaID:
		s.mem.ApagarSe(empresaID, pessoaID, computadorID)
	}
	manda, pausadaEm, _, err := s.b.MarcasDaPessoa(ctx, empresaID, pessoaID)
	switch {
	case errors.Is(err, banco.ErrNaoEncontrado):
		s.mem.Apagar(empresaID, pessoaID)
	case err != nil:
		slog.Warn("localizacao: reler as marcas", "erro", err)
	case !manda || pausadaEm != 0:
		s.mem.Apagar(empresaID, pessoaID)
	}
	s.AvisarMotorista(ctx, empresaID, pessoaID)
}

// ApagarPessoa apaga a posição da pessoa e avisa os mapas, com a posição null.
func (s *Servico) ApagarPessoa(ctx context.Context, empresaID, pessoaID int64) {
	s.mem.Apagar(empresaID, pessoaID)
	s.AvisarMotorista(ctx, empresaID, pessoaID)
}

// PessoaSaiu apaga a posição da pessoa e manda {"tipo":"motoristaSaiu","pessoa":id} aos mapas da empresa.
func (s *Servico) PessoaSaiu(ctx context.Context, empresaID, pessoaID int64) {
	s.mem.Apagar(empresaID, pessoaID)
	s.AvisarMapas(ctx, empresaID, map[string]any{"tipo": "motoristaSaiu", "pessoa": pessoaID})
}

// MudouEmpresa manda {"tipo":"localizacao"} aos mapas da empresa e também aos computadores de tambem, os que
// acabaram de perder a marca.
func (s *Servico) MudouEmpresa(ctx context.Context, empresaID int64, tambem []int64) {
	s.avisar(ctx, empresaID, tambem, map[string]any{"tipo": "localizacao"})
}

// Varrer olha o expediente de cada empresa com a localização ligada. Quando o "dentro" troca desde a última
// varredura, avisa. Toda varredura fora do expediente apaga as posições da empresa e avisa se apagou algo. A
// primeira varredura de uma empresa só anota, sem aviso se não havia nada a apagar. Uma empresa
// desligada que ainda tem posições na memória é apagada, com o aviso.
func (s *Servico) Varrer(ctx context.Context, agora time.Time) {
	empresas, err := s.b.EmpresasComLocalizacao(ctx)
	if err != nil {
		slog.Warn("localizacao: varrer", "erro", err)
		return
	}
	ligadas := make(map[int64]bool, len(empresas))
	for _, e := range empresas {
		ligadas[e.ID] = true
		dentro, _ := Dentro(e, agora)
		s.mu.Lock()
		antes, vista := s.dentro[e.ID]
		s.dentro[e.ID] = dentro
		s.mu.Unlock()
		// Fora do expediente nada fica na memória, em toda varredura: uma posição que chegou depois da
		// anterior (ou depois de um reinício) também sai. O aviso vai na troca ou quando algo foi apagado.
		trocou := vista && antes != dentro
		apagou := !dentro && len(s.mem.ApagarEmpresa(e.ID)) > 0
		if trocou || apagou {
			s.MudouEmpresa(ctx, e.ID, nil)
		}
	}
	s.mu.Lock()
	for id := range s.dentro {
		if !ligadas[id] {
			delete(s.dentro, id)
		}
	}
	s.mu.Unlock()
	for _, id := range s.mem.Empresas() {
		if !ligadas[id] {
			s.mem.ApagarEmpresa(id)
			s.MudouEmpresa(ctx, id, nil)
		}
	}
}

// Rodar chama o Varrer a cada 15 s até o contexto acabar.
func (s *Servico) Rodar(ctx context.Context) {
	t := time.NewTicker(intervaloDaVarredura)
	defer t.Stop()
	s.Varrer(ctx, s.rel.Agora()) // anota o estado já na partida, sem esperar 15 s
	for {
		select {
		case <-ctx.Done():
			return
		case <-t.C:
			s.Varrer(ctx, s.rel.Agora())
		}
	}
}
