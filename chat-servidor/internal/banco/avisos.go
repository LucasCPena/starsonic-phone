package banco

import (
	"context"
	"database/sql"
	"errors"
	"strings"
)

// RegistroDoAviso é o registro de um iPhone para o aviso pela Apple, com a pessoa da vez do aparelho.
type RegistroDoAviso struct {
	ComputadorID, PessoaID int64
	Token, Ambiente        string
	Chave                  []byte
	NaoPerturbe            bool
}

// GuardarAviso troca o registro do aparelho. No mesmo commit, apaga o registro de outro aparelho com o mesmo token:
// o app reinstalado e ligado de novo ao chat é um aparelho novo com o token de antes, e o antigo não pode continuar
// recebendo.
func (b *Banco) GuardarAviso(ctx context.Context, computadorID int64, token, ambiente string, chave []byte,
	naoPerturbe bool) error {
	return b.Tx(ctx, func(tx *sql.Tx) error {
		if _, err := tx.ExecContext(ctx,
			`DELETE FROM avisos_do_iphone WHERE token = ? AND computador_id <> ?`, token, computadorID); err != nil {
			return err
		}
		_, err := tx.ExecContext(ctx,
			`INSERT INTO avisos_do_iphone (computador_id, token, ambiente, chave, nao_perturbe, atualizado_em)
			 VALUES (?, ?, ?, ?, ?, ?)
			 ON CONFLICT (computador_id) DO UPDATE SET token = excluded.token, ambiente = excluded.ambiente,
			   chave = excluded.chave, nao_perturbe = excluded.nao_perturbe, atualizado_em = excluded.atualizado_em`,
			computadorID, token, ambiente, chave, naoPerturbe, b.agoraMs())
		return err
	})
}

// ApagarAviso apaga o registro do aparelho. Sem registro, não faz nada.
func (b *Banco) ApagarAviso(ctx context.Context, computadorID int64) error {
	_, err := b.db.ExecContext(ctx, `DELETE FROM avisos_do_iphone WHERE computador_id = ?`, computadorID)
	return err
}

// ApagarAvisoDoToken apaga o registro só se o token ainda é este: a Apple recusou o token, e o aparelho pode ter
// registrado outro no meio-tempo.
func (b *Banco) ApagarAvisoDoToken(ctx context.Context, computadorID int64, token string) error {
	_, err := b.db.ExecContext(ctx,
		`DELETE FROM avisos_do_iphone WHERE computador_id = ? AND token = ?`, computadorID, token)
	return err
}

// AvisosDasPessoas são os registros dos celulares ativos (sem saiu_em) cuja pessoa da vez é uma das pessoas, em
// ordem de computador_id.
func (b *Banco) AvisosDasPessoas(ctx context.Context, pessoas []int64) ([]RegistroDoAviso, error) {
	if len(pessoas) == 0 {
		return nil, nil
	}
	args := make([]any, len(pessoas))
	for i, p := range pessoas {
		args[i] = p
	}
	linhas, err := b.db.QueryContext(ctx,
		`SELECT a.computador_id, c.pessoa_id, a.token, a.ambiente, a.chave, a.nao_perturbe
		   FROM avisos_do_iphone a
		   JOIN computadores c ON c.id = a.computador_id
		  WHERE c.tipo = 'celular' AND c.saiu_em IS NULL
		    AND c.pessoa_id IN (`+strings.TrimSuffix(strings.Repeat("?,", len(pessoas)), ",")+`)
		  ORDER BY a.computador_id`, args...)
	if err != nil {
		return nil, err
	}
	defer linhas.Close()
	var regs []RegistroDoAviso
	for linhas.Next() {
		var r RegistroDoAviso
		if err := linhas.Scan(&r.ComputadorID, &r.PessoaID, &r.Token, &r.Ambiente, &r.Chave, &r.NaoPerturbe); err != nil {
			return nil, err
		}
		regs = append(regs, r)
	}
	return regs, linhas.Err()
}

// sqlNaoLidasDaPessoa conta as não lidas da pessoa ?1. A ordem das junções é forçada (o CROSS JOIN): primeiro a
// pessoa, as conversas da empresa dela e o lugar dela no grupo, e só então as mensagens de cada conversa, pelo índice
// mensagens_conversa a partir da leitura. Sem isso, o SQLite varre a tabela mensagens inteira, de todas as empresas,
// segurando a única conexão do banco.
const sqlNaoLidasDaPessoa = `SELECT COUNT(*)
	   FROM pessoas p
	  CROSS JOIN conversas c ON c.empresa_id = p.empresa_id
	   LEFT JOIN membros m ON m.conversa_id = c.id AND m.pessoa_id = p.id
	  CROSS JOIN mensagens x ON x.conversa_id = c.id
	    AND x.id > COALESCE((SELECT ate FROM leituras WHERE pessoa_id = p.id AND conversa_id = c.id), 0)
	  WHERE p.id = ?1
	    AND ((c.tipo = 'dupla' AND p.id IN (c.dupla_a, c.dupla_b))
	      OR (c.tipo = 'grupo' AND m.pessoa_id IS NOT NULL AND m.saiu_em IS NULL))
	    AND x.tipo <> 'aviso' AND (x.autor_id IS NULL OR x.autor_id <> ?1)
	    AND x.criada_em >= CASE WHEN c.tipo = 'grupo' THEN m.entrou_em ELSE 0 END`

// NaoLidasDaPessoa soma o naoLidas de todas as conversas da pessoa, pela mesma regra do Conversas: as conversas em
// que ela está (a dupla dela e os grupos de que não saiu), sem os avisos e as mensagens dela, no grupo só as de
// depois de ela entrar, e só as depois da leitura dela.
func (b *Banco) NaoLidasDaPessoa(ctx context.Context, pessoaID int64) (int, error) {
	var n int
	err := b.db.QueryRowContext(ctx, sqlNaoLidasDaPessoa, pessoaID).Scan(&n)
	return n, err
}

// PessoasParaAvisar são as pessoas que recebem o aviso de uma mensagem escrita no instante criadaEm (ms): na dupla,
// as duas; no grupo, quem estava nele naquele instante e não saiu (a mesma regra do naoLidas: o grupo conta para a
// pessoa só as mensagens de depois de ela entrar). Assim, quem entra no grupo depois de uma mensagem não recebe o
// aviso dela, mesmo com a fila dos avisos atrasada.
func (b *Banco) PessoasParaAvisar(ctx context.Context, conversaID, criadaEm int64) ([]int64, error) {
	var tipo string
	var a, c sql.NullInt64
	err := b.db.QueryRowContext(ctx, `SELECT tipo, dupla_a, dupla_b FROM conversas WHERE id = ?`, conversaID).
		Scan(&tipo, &a, &c)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, ErrNaoEncontrado
	}
	if err != nil {
		return nil, err
	}
	if tipo == "dupla" {
		return []int64{a.Int64, c.Int64}, nil
	}
	return lerIDs(ctx, b.db,
		`SELECT pessoa_id FROM membros WHERE conversa_id = ? AND saiu_em IS NULL AND entrou_em <= ? ORDER BY pessoa_id`,
		conversaID, criadaEm)
}
