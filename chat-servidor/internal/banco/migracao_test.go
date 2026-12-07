package banco

import (
	"context"
	"database/sql"
	"path/filepath"
	"slices"
	"testing"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

// TestMigrar_DaVersao1ComDados abre um chat.db da versão 1 (o esquema da 0001, com uma empresa, uma pessoa
// e um computador) e confere que o Abrir o leva à versão 5 sem perder nada e sem liberar as reuniões.
func TestMigrar_DaVersao1ComDados(t *testing.T) {
	caminho := filepath.Join(t.TempDir(), "chat.db")
	antigo, err := sql.Open("sqlite", "file:"+caminho+"?_pragma=foreign_keys(1)")
	if err != nil {
		t.Fatalf("abrir o banco antigo: %v", err)
	}
	inicio, err := migracoes.ReadFile("migracoes/0001_inicio.sql")
	if err != nil {
		t.Fatalf("ler a migração 1: %v", err)
	}
	for _, comando := range []string{
		string(inicio),
		`INSERT INTO empresas (id, nome, codigo, criada_em) VALUES (7, 'ACME Comércio Ltda', 'STAR-AAAA-BBBB', 1700000000000)`,
		`INSERT INTO pessoas (id, empresa_id, ramal, nome, nome_busca, entrou_em) VALUES (3, 7, '2001', 'Ana Souza', 'ana souza', 1700000001000)`,
		`INSERT INTO computadores (id, empresa_id, chave_hash, nome, pessoa_id, ligado_em, ultima_vez) VALUES (5, 7, x'0102030405', 'Mesa 1', 3, 1700000002000, 1700000003000)`,
		`PRAGMA user_version = 1`,
	} {
		if _, err := antigo.Exec(comando); err != nil {
			t.Fatalf("montar o banco da versão 1: %v", err)
		}
	}
	if err := antigo.Close(); err != nil {
		t.Fatalf("fechar o banco antigo: %v", err)
	}

	b, err := Abrir(caminho, tempo.NovoTeste(time.UnixMilli(1_700_000_010_000)))
	if err != nil {
		t.Fatalf("Abrir: %v", err)
	}
	defer b.Fechar()

	var v int
	if err := b.db.QueryRow("PRAGMA user_version").Scan(&v); err != nil || v != 5 {
		t.Fatalf("user_version = %d, %v; queria 5", v, err)
	}
	e, err := b.EmpresaPorCodigo(context.Background(), "STAR-AAAA-BBBB")
	if err != nil {
		t.Fatalf("EmpresaPorCodigo: %v", err)
	}
	if e.ID != 7 || e.Nome != "ACME Comércio Ltda" || e.CriadaEm != 1700000000000 {
		t.Fatalf("a empresa mudou: %+v", e)
	}
	if e.Reunioes {
		t.Fatal("Empresa.Reunioes = true; queria false depois da migração")
	}
	if e.Localizacao || e.Expediente != nil {
		t.Fatalf("a empresa velha veio com a localização: %+v", e)
	}
	c, err := b.ComputadorAtivo(context.Background(), 5)
	if err != nil || c.Tipo != "computador" || c.MostraMapa {
		t.Fatalf("o computador velho = %+v, %v; queria tipo computador e sem mapa", c, err)
	}
	manda, em, por, err := b.MarcasDaPessoa(context.Background(), 7, 3)
	if err != nil || manda || em != 0 || por != "" {
		t.Fatalf("as marcas da pessoa velha = %v, %d, %q, %v", manda, em, por, err)
	}
	p, err := b.PessoaPorID(context.Background(), 7, 3)
	if err != nil || p.Nome != "Ana Souza" || p.Ramal != "2001" || p.Saiu {
		t.Fatalf("a pessoa mudou: %+v, %v", p, err)
	}
	var computadores int
	var nome string
	if err := b.db.QueryRow(`SELECT COUNT(*), MIN(nome) FROM computadores WHERE id = 5 AND empresa_id = 7 AND pessoa_id = 3`).
		Scan(&computadores, &nome); err != nil || computadores != 1 || nome != "Mesa 1" {
		t.Fatalf("o computador mudou: %d, %q, %v", computadores, nome, err)
	}
}

// TestMigrar_DaVersao3GanhaChatEm abre um chat.db da versão 3, com computadores, e confere que o Abrir o leva
// à versão 5 com a coluna chat_em NULL em todas as linhas.
func TestMigrar_DaVersao3GanhaChatEm(t *testing.T) {
	caminho := filepath.Join(t.TempDir(), "chat.db")
	antigo, err := sql.Open("sqlite", "file:"+caminho+"?_pragma=foreign_keys(1)")
	if err != nil {
		t.Fatalf("abrir o banco antigo: %v", err)
	}
	comandos := []string{}
	for _, nome := range []string{"0001_inicio.sql", "0002_reunioes.sql", "0003_localizacao.sql"} {
		texto, err := migracoes.ReadFile("migracoes/" + nome)
		if err != nil {
			t.Fatalf("ler %s: %v", nome, err)
		}
		comandos = append(comandos, string(texto))
	}
	comandos = append(comandos,
		`INSERT INTO empresas (id, nome, codigo, criada_em) VALUES (7, 'ACME Comércio Ltda', 'STAR-AAAA-BBBB', 1700000000000)`,
		`INSERT INTO computadores (id, empresa_id, chave_hash, nome, ligado_em, ultima_vez, tipo)
		 VALUES (5, 7, x'0102030405', 'Mesa 1', 1700000002000, 1700000003000, 'computador'),
		        (6, 7, x'0607080910', 'Celular 1', 1700000002000, 1700000003000, 'celular')`,
		`PRAGMA user_version = 3`)
	for _, comando := range comandos {
		if _, err := antigo.Exec(comando); err != nil {
			t.Fatalf("montar o banco da versão 3: %v", err)
		}
	}
	if err := antigo.Close(); err != nil {
		t.Fatalf("fechar o banco antigo: %v", err)
	}

	b, err := Abrir(caminho, tempo.NovoTeste(time.UnixMilli(1_700_000_010_000)))
	if err != nil {
		t.Fatalf("Abrir: %v", err)
	}
	defer b.Fechar()

	var v int
	if err := b.db.QueryRow("PRAGMA user_version").Scan(&v); err != nil || v != 5 {
		t.Fatalf("user_version = %d, %v; queria 5", v, err)
	}
	var total, comMarca int
	if err := b.db.QueryRow(`SELECT COUNT(*), COUNT(chat_em) FROM computadores`).Scan(&total, &comMarca); err != nil ||
		total != 2 || comMarca != 0 {
		t.Fatalf("computadores = %d, com chat_em = %d, %v; queria 2 e 0", total, comMarca, err)
	}
}

// TestMigrar_DaVersao4GanhaListas abre um chat.db da versão 4, com empresas e mensagens, e confere que o Abrir o
// leva à versão 5 sem perder nada e com a tabela das listas de contatos vazia.
func TestMigrar_DaVersao4GanhaListas(t *testing.T) {
	caminho := filepath.Join(t.TempDir(), "chat.db")
	antigo, err := sql.Open("sqlite", "file:"+caminho+"?_pragma=foreign_keys(1)")
	if err != nil {
		t.Fatalf("abrir o banco antigo: %v", err)
	}
	comandos := []string{}
	for _, nome := range []string{"0001_inicio.sql", "0002_reunioes.sql", "0003_localizacao.sql",
		"0004_chat_no_celular.sql"} {
		texto, err := migracoes.ReadFile("migracoes/" + nome)
		if err != nil {
			t.Fatalf("ler %s: %v", nome, err)
		}
		comandos = append(comandos, string(texto))
	}
	comandos = append(comandos,
		`INSERT INTO empresas (id, nome, codigo, criada_em) VALUES
		   (7, 'ACME Comércio Ltda', 'STAR-AAAA-BBBB', 1700000000000),
		   (8, 'Beta Serviços Ltda', 'STAR-CCCC-DDDD', 1700000000500)`,
		`INSERT INTO pessoas (id, empresa_id, ramal, nome, nome_busca, entrou_em)
		 VALUES (3, 7, '2001', 'Ana Souza', 'ana souza', 1700000001000)`,
		`INSERT INTO conversas (id, empresa_id, tipo, nome, criada_em, atualizada_em)
		 VALUES (11, 7, 'grupo', 'Equipe', 1700000002000, 1700000002000)`,
		`INSERT INTO mensagens (id, conversa_id, autor_id, tipo, texto, criada_em)
		 VALUES (21, 11, 3, 'texto', 'Bom dia', 1700000003000)`,
		`PRAGMA user_version = 4`)
	for _, comando := range comandos {
		if _, err := antigo.Exec(comando); err != nil {
			t.Fatalf("montar o banco da versão 4: %v", err)
		}
	}
	if err := antigo.Close(); err != nil {
		t.Fatalf("fechar o banco antigo: %v", err)
	}

	b, err := Abrir(caminho, tempo.NovoTeste(time.UnixMilli(1_700_000_010_000)))
	if err != nil {
		t.Fatalf("Abrir: %v", err)
	}
	defer b.Fechar()

	ctx := context.Background()
	var v int
	if err := b.db.QueryRow("PRAGMA user_version").Scan(&v); err != nil || v != 5 {
		t.Fatalf("user_version = %d, %v; queria 5", v, err)
	}
	var empresas, mensagens, listas int
	if err := b.db.QueryRow(`SELECT (SELECT COUNT(*) FROM empresas), (SELECT COUNT(*) FROM mensagens),
		(SELECT COUNT(*) FROM listas_de_contatos)`).Scan(&empresas, &mensagens, &listas); err != nil ||
		empresas != 2 || mensagens != 1 || listas != 0 {
		t.Fatalf("empresas = %d, mensagens = %d, listas = %d, %v; queria 2, 1 e 0", empresas, mensagens, listas, err)
	}
	if _, ok, err := b.ListaDaEmpresa(ctx, 7); ok || err != nil {
		t.Fatalf("a empresa velha veio com lista: %v, %v", ok, err)
	}
	if err := b.GuardarLinkDaLista(ctx, 7, "https://exemplo.com.br/a.csv"); err != nil {
		t.Fatalf("GuardarLinkDaLista na empresa velha: %v", err)
	}
	if ids, err := b.EmpresasComLista(ctx); err != nil || !slices.Equal(ids, []int64{7}) {
		t.Fatalf("EmpresasComLista = %v, %v; queria [7]", ids, err)
	}
}
