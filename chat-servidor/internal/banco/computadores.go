package banco

import (
	"context"
	"database/sql"
	"errors"
)

// Os tipos de aparelho: o PC do chat e o celular do motorista.
const (
	TipoComputador = "computador"
	TipoCelular    = "celular"
)

// Computador é um computador ligado a uma empresa. PessoaID 0 quer dizer "sem pessoa".
type Computador struct {
	ID         int64
	EmpresaID  int64
	Nome       string
	PessoaID   int64
	Tipo       string // TipoComputador ou TipoCelular
	MostraMapa bool   // o computador mostra o mapa dos motoristas (MarcarMapa)
}

// LigarComputador guarda um computador novo da empresa; tipo é "computador" ou "celular" (outro valor
// o banco recusa). O banco guarda só o SHA-256 da chave.
func (b *Banco) LigarComputador(ctx context.Context, empresaID int64, nome string, chaveHash []byte,
	tipo string) (Computador, error) {
	agora := b.agoraMs()
	r, err := b.db.ExecContext(ctx,
		`INSERT INTO computadores (empresa_id, chave_hash, nome, tipo, ligado_em, ultima_vez) VALUES (?, ?, ?, ?, ?, ?)`,
		empresaID, chaveHash, nome, tipo, agora, agora)
	if err != nil {
		return Computador{}, err
	}
	id, err := r.LastInsertId()
	return Computador{ID: id, EmpresaID: empresaID, Nome: nome, Tipo: tipo}, err
}

// ComputadorPorChave acha o computador ativo e a empresa dele pelo hash da chave, e
// atualiza a ultima_vez dele, no máximo uma vez por minuto. Junto, no mesmo ritmo, atualiza a
// última vez da pessoa da vez nele (a do computador_pessoas), que a página de administração
// mostra.
func (b *Banco) ComputadorPorChave(ctx context.Context, chaveHash []byte) (Computador, Empresa, error) {
	return b.computadorPorChave(ctx, chaveHash, true)
}

// ComputadorParaTrocar é o ComputadorPorChave do pedido que troca a pessoa do computador (o
// POST /api/v1/pessoas/eu): atualiza a ultima_vez do computador, mas não a da pessoa de antes
// nele, porque quem pede já é a próxima. A da próxima vem no EntrarComoPessoa.
func (b *Banco) ComputadorParaTrocar(ctx context.Context, chaveHash []byte) (Computador, Empresa, error) {
	return b.computadorPorChave(ctx, chaveHash, false)
}

func (b *Banco) computadorPorChave(ctx context.Context, chaveHash []byte, daPessoa bool) (Computador, Empresa, error) {
	var c Computador
	var e Empresa
	var pessoa sql.NullInt64
	destinos, fim := destinosEmpresa(&e)
	err := b.db.QueryRowContext(ctx,
		`SELECT c.id, c.empresa_id, c.nome, c.pessoa_id, c.tipo, c.mostra_mapa, `+colunasEmpresa("e.")+`
		   FROM computadores c JOIN empresas e ON e.id = c.empresa_id
		  WHERE c.chave_hash = ? AND c.saiu_em IS NULL`, chaveHash).
		Scan(append([]any{&c.ID, &c.EmpresaID, &c.Nome, &pessoa, &c.Tipo, &c.MostraMapa}, destinos...)...)
	if errors.Is(err, sql.ErrNoRows) {
		return Computador{}, Empresa{}, ErrNaoEncontrado
	}
	if err != nil {
		return Computador{}, Empresa{}, err
	}
	if err := fim(); err != nil {
		return Computador{}, Empresa{}, err
	}
	c.PessoaID = pessoa.Int64
	agora := b.agoraMs()
	r, err := b.db.ExecContext(ctx,
		`UPDATE computadores SET ultima_vez = ? WHERE id = ? AND ultima_vez <= ?`,
		agora, c.ID, agora-60_000)
	if err != nil {
		return Computador{}, Empresa{}, err
	}
	if !daPessoa || c.PessoaID == 0 {
		return c, e, nil
	}
	// A última vez da pessoa da vez neste computador vai junto com a dele, no mesmo ritmo.
	if n, err := r.RowsAffected(); err != nil {
		return Computador{}, Empresa{}, err
	} else if n == 1 {
		if _, err := b.db.ExecContext(ctx,
			`UPDATE computador_pessoas SET ultima_vez = ? WHERE computador_id = ? AND pessoa_id = ?`,
			agora, c.ID, c.PessoaID); err != nil {
			return Computador{}, Empresa{}, err
		}
	}
	return c, e, nil
}

// ComputadorAtivo acha o computador pelo id, se ele não saiu. É para o WebSocket, que chega
// com o bilhete e não com a chave.
func (b *Banco) ComputadorAtivo(ctx context.Context, id int64) (Computador, error) {
	var c Computador
	var pessoa sql.NullInt64
	err := b.db.QueryRowContext(ctx,
		`SELECT id, empresa_id, nome, pessoa_id, tipo, mostra_mapa FROM computadores WHERE id = ? AND saiu_em IS NULL`, id).
		Scan(&c.ID, &c.EmpresaID, &c.Nome, &pessoa, &c.Tipo, &c.MostraMapa)
	if errors.Is(err, sql.ErrNoRows) {
		return Computador{}, ErrNaoEncontrado
	}
	if err != nil {
		return Computador{}, err
	}
	c.PessoaID = pessoa.Int64
	return c, nil
}

// CelularesDaEmpresa são os ids dos celulares ativos da empresa, em ordem de id; vazia (não nil) sem nenhum.
func (b *Banco) CelularesDaEmpresa(ctx context.Context, empresaID int64) ([]int64, error) {
	ids, err := lerIDs(ctx, b.db,
		`SELECT id FROM computadores WHERE empresa_id = ? AND tipo = 'celular' AND saiu_em IS NULL ORDER BY id`,
		empresaID)
	if ids == nil {
		ids = []int64{}
	}
	return ids, err
}

// DesligarComputador faz a chave do computador deixar de valer. O registro do aviso do iPhone sai junto.
func (b *Banco) DesligarComputador(ctx context.Context, id int64) error {
	return b.Tx(ctx, func(tx *sql.Tx) error {
		if _, err := tx.ExecContext(ctx,
			`UPDATE computadores SET saiu_em = ? WHERE id = ? AND saiu_em IS NULL`, b.agoraMs(), id); err != nil {
			return err
		}
		_, err := tx.ExecContext(ctx, `DELETE FROM avisos_do_iphone WHERE computador_id = ?`, id)
		return err
	})
}

// MarcarChat grava em chat_em o instante (ms desde 1970) em que o celular abriu o canal de eventos pela primeira
// vez. Só marca um celular ativo que ainda não tem a marca, e diz se marcou: um computador, um celular que saiu,
// um celular já marcado ou um id que não existe dão false, sem erro.
func (b *Banco) MarcarChat(ctx context.Context, computadorID int64, agoraMs int64) (bool, error) {
	r, err := b.db.ExecContext(ctx,
		`UPDATE computadores SET chat_em = ?
		  WHERE id = ? AND tipo = 'celular' AND saiu_em IS NULL AND chat_em IS NULL`, agoraMs, computadorID)
	if err != nil {
		return false, err
	}
	n, err := r.RowsAffected()
	return n > 0, err
}

// TirarComputador faz a chave do computador da empresa deixar de valer, pela página de
// administração. Tirar de novo não muda nada. Um computador de outra empresa, ou que não
// existe, dá ErrNaoEncontrado. O registro do aviso do iPhone sai junto.
func (b *Banco) TirarComputador(ctx context.Context, empresaID, computadorID int64) error {
	return b.Tx(ctx, func(tx *sql.Tx) error {
		var saiu sql.NullInt64
		err := tx.QueryRowContext(ctx, `SELECT saiu_em FROM computadores WHERE id = ? AND empresa_id = ?`,
			computadorID, empresaID).Scan(&saiu)
		if errors.Is(err, sql.ErrNoRows) {
			return ErrNaoEncontrado
		}
		if err != nil || saiu.Valid {
			return err
		}
		if _, err = tx.ExecContext(ctx, `UPDATE computadores SET saiu_em = ? WHERE id = ?`, b.agoraMs(), computadorID); err != nil {
			return err
		}
		_, err = tx.ExecContext(ctx, `DELETE FROM avisos_do_iphone WHERE computador_id = ?`, computadorID)
		return err
	})
}
