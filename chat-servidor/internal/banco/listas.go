package banco

import (
	"context"
	"database/sql"
	"errors"
)

// ListaDeContatos é a lista de contatos de uma empresa: o link da planilha e o que a última leitura boa
// dela deixou.
type ListaDeContatos struct {
	Link     string
	Contatos string // o JSON da última leitura boa (um array); "[]" antes dela
	Versao   string // "" antes da primeira leitura boa
	Quantos  int
	LidaEm   int64  // ms da última leitura boa; 0 antes dela
	Erro     string // o tipo do erro da última leitura; "" se ela foi boa, ou se ainda não houve
}

// GuardarLinkDaLista grava o link da planilha da empresa. Com um link novo, a última lista fica como
// estava (até a primeira leitura boa do link novo) e o erro some. Uma empresa que não existe dá
// ErrNaoEncontrado.
func (b *Banco) GuardarLinkDaLista(ctx context.Context, empresaID int64, link string) error {
	return b.Tx(ctx, func(tx *sql.Tx) error {
		var existe int
		err := tx.QueryRowContext(ctx, `SELECT 1 FROM empresas WHERE id = ?`, empresaID).Scan(&existe)
		if errors.Is(err, sql.ErrNoRows) {
			return ErrNaoEncontrado
		}
		if err != nil {
			return err
		}
		_, err = tx.ExecContext(ctx,
			`INSERT INTO listas_de_contatos (empresa_id, link) VALUES (?1, ?2)
			 ON CONFLICT (empresa_id) DO UPDATE SET link = ?2, erro = ''`, empresaID, link)
		return err
	})
}

// ListaDaEmpresa devolve a lista da empresa; false quando ela não tem link.
func (b *Banco) ListaDaEmpresa(ctx context.Context, empresaID int64) (ListaDeContatos, bool, error) {
	var l ListaDeContatos
	err := b.db.QueryRowContext(ctx,
		`SELECT link, contatos, versao, quantos, lida_em, erro FROM listas_de_contatos WHERE empresa_id = ?`,
		empresaID).Scan(&l.Link, &l.Contatos, &l.Versao, &l.Quantos, &l.LidaEm, &l.Erro)
	if errors.Is(err, sql.ErrNoRows) {
		return ListaDeContatos{}, false, nil
	}
	if err != nil {
		return ListaDeContatos{}, false, err
	}
	return l, true, nil
}

// GuardarLeituraDaLista grava uma leitura boa e apaga o erro, mas só se o link guardado ainda é o link
// lido; senão nada muda e gravou é false (o link trocou durante a leitura). mudou diz que gravou e que a
// versão guardada antes era outra (lida na mesma transação).
func (b *Banco) GuardarLeituraDaLista(ctx context.Context, empresaID int64, link, contatos, versao string,
	quantos int, lidaEm int64) (gravou, mudou bool, err error) {
	err = b.Tx(ctx, func(tx *sql.Tx) error {
		var antes string
		err := tx.QueryRowContext(ctx,
			`SELECT versao FROM listas_de_contatos WHERE empresa_id = ? AND link = ?`, empresaID, link).Scan(&antes)
		if errors.Is(err, sql.ErrNoRows) {
			return nil
		}
		if err != nil {
			return err
		}
		r, err := tx.ExecContext(ctx,
			`UPDATE listas_de_contatos SET contatos = ?, versao = ?, quantos = ?, lida_em = ?, erro = ''
			  WHERE empresa_id = ? AND link = ?`, contatos, versao, quantos, lidaEm, empresaID, link)
		if gravou, err = mudouAlgo(r, err); err != nil {
			return err
		}
		mudou = gravou && antes != versao
		return nil
	})
	if err != nil {
		return false, false, err
	}
	return gravou, mudou, nil
}

// GuardarErroDaLista grava o tipo do erro da última leitura e deixa a última lista como está, mas só
// se o link guardado ainda é o link lido; senão nada muda e o resultado é false.
func (b *Banco) GuardarErroDaLista(ctx context.Context, empresaID int64, link, erro string) (bool, error) {
	r, err := b.db.ExecContext(ctx,
		`UPDATE listas_de_contatos SET erro = ? WHERE empresa_id = ? AND link = ?`, erro, empresaID, link)
	return mudouAlgo(r, err)
}

// mudouAlgo diz se o comando mudou alguma linha.
func mudouAlgo(r sql.Result, err error) (bool, error) {
	if err != nil {
		return false, err
	}
	n, err := r.RowsAffected()
	return n > 0, err
}

// TirarListaDaEmpresa tira o link e a lista da empresa; tirar de uma empresa sem lista não é erro. tinha diz que
// havia uma lista lida (com a versão não vazia). Uma empresa que não existe dá ErrNaoEncontrado.
func (b *Banco) TirarListaDaEmpresa(ctx context.Context, empresaID int64) (tinha bool, err error) {
	err = b.Tx(ctx, func(tx *sql.Tx) error {
		var existe int
		err := tx.QueryRowContext(ctx, `SELECT 1 FROM empresas WHERE id = ?`, empresaID).Scan(&existe)
		if errors.Is(err, sql.ErrNoRows) {
			return ErrNaoEncontrado
		}
		if err != nil {
			return err
		}
		var versao string
		err = tx.QueryRowContext(ctx, `SELECT versao FROM listas_de_contatos WHERE empresa_id = ?`,
			empresaID).Scan(&versao)
		if err != nil && !errors.Is(err, sql.ErrNoRows) {
			return err
		}
		tinha = versao != ""
		_, err = tx.ExecContext(ctx, `DELETE FROM listas_de_contatos WHERE empresa_id = ?`, empresaID)
		return err
	})
	if err != nil {
		return false, err
	}
	return tinha, nil
}

// EmpresasComLista são os ids das empresas com link de lista, em ordem de id. Sem nenhuma, a lista vem
// vazia.
func (b *Banco) EmpresasComLista(ctx context.Context) ([]int64, error) {
	ids, err := lerIDs(ctx, b.db, `SELECT empresa_id FROM listas_de_contatos ORDER BY empresa_id`)
	if ids == nil {
		ids = []int64{}
	}
	return ids, err
}
