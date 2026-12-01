package localizacao

import (
	"context"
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
type Servico struct {
	b   *banco.Banco
	hub *eventos.Hub
	rel tempo.Relogio
	mem *Memoria

	mu     sync.Mutex
	dentro map[int64]bool // o "dentro do expediente" de cada empresa, na última varredura
}

// Novo cria o serviço, com a memória vazia.
func Novo(b *banco.Banco, hub *eventos.Hub, rel tempo.Relogio) *Servico {
	return &Servico{b: b, hub: hub, rel: rel, mem: NovaMemoria(), dentro: map[int64]bool{}}
}

// Memoria devolve a memória das posições.
func (s *Servico) Memoria() *Memoria { return s.mem }

// AvisarMapas manda o evento aos computadores da empresa que mostram o mapa.
func (s *Servico) AvisarMapas(ctx context.Context, empresaID int64, ev any) {
	s.avisar(ctx, empresaID, nil, ev)
}

func (s *Servico) avisar(ctx context.Context, empresaID int64, tambem []int64, ev any) {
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
		if d, ok := dados[m.ID]; ok {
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
// é motorista da empresa não gera aviso.
func (s *Servico) AvisarMotorista(ctx context.Context, empresaID, pessoaID int64) {
	lista, err := s.Motoristas(ctx, empresaID, s.rel.Agora())
	if err != nil {
		slog.Warn("localizacao: montar o motorista", "erro", err)
		return
	}
	for _, m := range lista {
		if m.Pessoa.ID == pessoaID {
			s.AvisarMapas(ctx, empresaID, map[string]any{"tipo": "motorista", "motorista": m})
			return
		}
	}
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
