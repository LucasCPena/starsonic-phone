package banco

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/expediente"
)

// semLinha traduz "nenhuma linha mudou" em ErrNaoEncontrado, que é como o banco responde a um
// id de outra empresa, que não existe ou que saiu.
func semLinha(r sql.Result, err error) error {
	if err != nil {
		return err
	}
	if n, err := r.RowsAffected(); err != nil {
		return err
	} else if n == 0 {
		return ErrNaoEncontrado
	}
	return nil
}

// LigarLocalizacao liga ou desliga a localização dos motoristas da empresa. Na primeira vez que
// liga, sem expediente, grava o Padrao(); desligar mantém o expediente, e ligar de novo também.
// Uma empresa que não existe dá ErrNaoEncontrado.
func (b *Banco) LigarLocalizacao(ctx context.Context, empresaID int64, ligar bool) error {
	return b.Tx(ctx, func(tx *sql.Tx) error {
		var texto sql.NullString
		err := tx.QueryRowContext(ctx, `SELECT expediente FROM empresas WHERE id = ?`, empresaID).Scan(&texto)
		if errors.Is(err, sql.ErrNoRows) {
			return ErrNaoEncontrado
		}
		if err != nil {
			return err
		}
		if ligar && !texto.Valid {
			j, err := json.Marshal(expediente.Padrao())
			if err != nil {
				return err
			}
			texto = sql.NullString{String: string(j), Valid: true}
		}
		return semLinha(tx.ExecContext(ctx,
			`UPDATE empresas SET localizacao = ?, expediente = ? WHERE id = ?`, ligar, texto, empresaID))
	})
}

// GuardarExpediente grava o expediente da empresa, depois de validá-lo (um inválido dá o erro
// da validação e não muda nada). Não liga a localização. Uma empresa que não existe dá
// ErrNaoEncontrado.
func (b *Banco) GuardarExpediente(ctx context.Context, empresaID int64, e expediente.Expediente) error {
	if err := e.Validar(); err != nil {
		return fmt.Errorf("banco: expediente: %w", err)
	}
	j, err := json.Marshal(e)
	if err != nil {
		return err
	}
	return semLinha(b.db.ExecContext(ctx, `UPDATE empresas SET expediente = ? WHERE id = ?`, string(j), empresaID))
}

// EmpresasComLocalizacao são as empresas com a localização ligada, em ordem de id. Sem
// nenhuma, a lista vem vazia.
func (b *Banco) EmpresasComLocalizacao(ctx context.Context) ([]Empresa, error) {
	linhas, err := b.db.QueryContext(ctx,
		`SELECT `+colunasEmpresa("")+` FROM empresas WHERE localizacao = 1 ORDER BY id`)
	if err != nil {
		return nil, err
	}
	defer linhas.Close()
	lista := []Empresa{}
	for linhas.Next() {
		var e Empresa
		destinos, fim := destinosEmpresa(&e)
		if err := linhas.Scan(destinos...); err != nil {
			return nil, err
		}
		if err := fim(); err != nil {
			return nil, err
		}
		lista = append(lista, e)
	}
	return lista, linhas.Err()
}

// MarcarManda marca a pessoa ativa da empresa como motorista (manda a localização), ou tira a
// marca; tirar também tira a pausa. Uma pessoa de outra empresa, que não existe ou que saiu dá
// ErrNaoEncontrado.
func (b *Banco) MarcarManda(ctx context.Context, empresaID, pessoaID int64, manda bool) error {
	return semLinha(b.db.ExecContext(ctx,
		`UPDATE pessoas SET manda_localizacao = ?1,
		        pausada_em = CASE WHEN ?1 THEN pausada_em END,
		        pausada_por = CASE WHEN ?1 THEN pausada_por END
		  WHERE id = ?2 AND empresa_id = ?3 AND saiu_em IS NULL`, manda, pessoaID, empresaID))
}

// Pausar pausa a localização do motorista: por é quem pausou e em, o ms UTC da pausa. Pausar
// quem já está pausada troca os dois. Quem não tem a marca, ou é de outra empresa, ou saiu, dá
// ErrNaoEncontrado.
func (b *Banco) Pausar(ctx context.Context, empresaID, pessoaID int64, por string, em int64) error {
	return semLinha(b.db.ExecContext(ctx,
		`UPDATE pessoas SET pausada_em = ?, pausada_por = ?
		  WHERE id = ? AND empresa_id = ? AND saiu_em IS NULL AND manda_localizacao = 1`,
		em, por, pessoaID, empresaID))
}

// Retomar tira a pausa do motorista. Quem não está pausada não muda nada e não dá erro. Quem não
// tem a marca, ou é de outra empresa, ou saiu, dá ErrNaoEncontrado.
func (b *Banco) Retomar(ctx context.Context, empresaID, pessoaID int64) error {
	return semLinha(b.db.ExecContext(ctx,
		`UPDATE pessoas SET pausada_em = NULL, pausada_por = NULL
		  WHERE id = ? AND empresa_id = ? AND saiu_em IS NULL AND manda_localizacao = 1`,
		pessoaID, empresaID))
}

// MarcasDaPessoa dá a marca da pessoa ativa da empresa e a pausa dela (pausadaEm 0 e pausadaPor
// vazio quando não está pausada). Uma pessoa de outra empresa, que não existe ou que saiu dá
// ErrNaoEncontrado.
func (b *Banco) MarcasDaPessoa(ctx context.Context, empresaID, pessoaID int64) (
	manda bool, pausadaEm int64, pausadaPor string, err error) {
	err = b.db.QueryRowContext(ctx,
		`SELECT manda_localizacao, COALESCE(pausada_em, 0), COALESCE(pausada_por, '') FROM pessoas
		  WHERE id = ? AND empresa_id = ? AND saiu_em IS NULL`, pessoaID, empresaID).
		Scan(&manda, &pausadaEm, &pausadaPor)
	if errors.Is(err, sql.ErrNoRows) {
		return false, 0, "", ErrNaoEncontrado
	}
	return manda, pausadaEm, pausadaPor, err
}

// MarcarMapa marca o computador ativo da empresa para mostrar o mapa, ou tira a marca. Um celular,
// um computador de outra empresa, que não existe ou que saiu dá ErrNaoEncontrado.
func (b *Banco) MarcarMapa(ctx context.Context, empresaID, computadorID int64, mostra bool) error {
	return semLinha(b.db.ExecContext(ctx,
		`UPDATE computadores SET mostra_mapa = ?
		  WHERE id = ? AND empresa_id = ? AND saiu_em IS NULL AND tipo = 'computador'`,
		mostra, computadorID, empresaID))
}

// ComputadoresDoMapa são os computadores ativos da empresa, do tipo computador, com a marca do
// mapa, em ordem de id. Sem nenhum, a lista vem vazia.
func (b *Banco) ComputadoresDoMapa(ctx context.Context, empresaID int64) ([]int64, error) {
	ids, err := lerIDs(ctx, b.db,
		`SELECT id FROM computadores
		  WHERE empresa_id = ? AND saiu_em IS NULL AND tipo = 'computador' AND mostra_mapa = 1 ORDER BY id`,
		empresaID)
	if ids == nil {
		ids = []int64{}
	}
	return ids, err
}

// Motorista é uma pessoa com a marca de mandar a localização, com a pausa dela (PausadaEm 0
// quando não está pausada).
type Motorista struct {
	Pessoa
	PausadaEm  int64  // ms UTC
	PausadaPor string // quem pausou
}

// Motoristas são as pessoas ativas da empresa com a marca, em ordem do nome sem acento e sem
// caixa (no empate, do id). Sem nenhuma, a lista vem vazia.
func (b *Banco) Motoristas(ctx context.Context, empresaID int64) ([]Motorista, error) {
	linhas, err := b.db.QueryContext(ctx,
		`SELECT id, ramal, nome, COALESCE(pausada_em, 0), COALESCE(pausada_por, '') FROM pessoas
		  WHERE empresa_id = ? AND saiu_em IS NULL AND manda_localizacao = 1 ORDER BY nome_busca, id`,
		empresaID)
	if err != nil {
		return nil, err
	}
	defer linhas.Close()
	lista := []Motorista{}
	for linhas.Next() {
		m := Motorista{Pessoa: Pessoa{EmpresaID: empresaID}}
		if err := linhas.Scan(&m.ID, &m.Ramal, &m.Nome, &m.PausadaEm, &m.PausadaPor); err != nil {
			return nil, err
		}
		lista = append(lista, m)
	}
	return lista, linhas.Err()
}

// CelularesDaPessoa são os celulares ativos que agem como a pessoa agora, em ordem de id.
func (b *Banco) CelularesDaPessoa(ctx context.Context, pessoaID int64) ([]int64, error) {
	return lerIDs(ctx, b.db,
		`SELECT id FROM computadores WHERE pessoa_id = ? AND saiu_em IS NULL AND tipo = 'celular' ORDER BY id`,
		pessoaID)
}
