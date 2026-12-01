package banco

import (
	"context"
	"errors"
	"reflect"
	"slices"
	"testing"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/expediente"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/segredo"
)

// celularTeste liga um celular novo da empresa.
func celularTeste(t *testing.T, b *Banco, empresaID int64, nome string) Computador {
	t.Helper()
	_, hash := segredo.NovaChave()
	c, err := b.LigarComputador(context.Background(), empresaID, nome, hash, "celular")
	if err != nil {
		t.Fatal(err)
	}
	return c
}

func TestLocalizacao_LigarGravaOPadrao(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	if e.Localizacao || e.Expediente != nil {
		t.Fatalf("empresa nova = %+v; queria a localização desligada e sem expediente", e)
	}
	if err := b.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	e, err := b.EmpresaPorID(ctx, e.ID)
	padrao := expediente.Padrao()
	if err != nil || !e.Localizacao || e.Expediente == nil || !reflect.DeepEqual(*e.Expediente, padrao) {
		t.Fatalf("depois de ligar = %+v, %v; queria o Padrao()", e, err)
	}
	porCodigo, err := b.EmpresaPorCodigo(ctx, e.Codigo)
	if err != nil || !porCodigo.Localizacao || porCodigo.Expediente == nil ||
		!reflect.DeepEqual(*porCodigo.Expediente, padrao) {
		t.Fatalf("EmpresaPorCodigo = %+v, %v", porCodigo, err)
	}

	// Desligar mantém o expediente, e ligar de novo não o troca por outro padrão.
	outro := padrao
	outro.Fuso = "America/Manaus"
	if err := b.GuardarExpediente(ctx, e.ID, outro); err != nil {
		t.Fatal(err)
	}
	if err := b.LigarLocalizacao(ctx, e.ID, false); err != nil {
		t.Fatal(err)
	}
	e, _ = b.EmpresaPorID(ctx, e.ID)
	if e.Localizacao || e.Expediente == nil || !reflect.DeepEqual(*e.Expediente, outro) {
		t.Fatalf("depois de desligar = %+v; queria o expediente mantido", e)
	}
	if err := b.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	e, _ = b.EmpresaPorID(ctx, e.ID)
	if !e.Localizacao || e.Expediente == nil || !reflect.DeepEqual(*e.Expediente, outro) {
		t.Fatalf("depois de ligar de novo = %+v; queria o expediente mantido", e)
	}
}

func TestLocalizacao_Expediente(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")

	novo := expediente.Padrao()
	novo.Fuso = "America/Rio_Branco"
	novo.Dias[6] = &expediente.Turno{Inicio: "09:00", Fim: "13:00"}
	if err := b.GuardarExpediente(ctx, e.ID, novo); err != nil {
		t.Fatal(err)
	}
	e, err := b.EmpresaPorID(ctx, e.ID)
	if err != nil || e.Expediente == nil || !reflect.DeepEqual(*e.Expediente, novo) {
		t.Fatalf("expediente = %+v, %v; queria %+v", e.Expediente, err, novo)
	}
	if e.Localizacao { // só guardar não liga
		t.Fatal("GuardarExpediente ligou a localização")
	}

	ruim := novo
	ruim.Fuso = "Europe/Paris"
	if err := b.GuardarExpediente(ctx, e.ID, ruim); err == nil || errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("expediente inválido: %v; queria um erro de validação", err)
	}
	if e2, _ := b.EmpresaPorID(ctx, e.ID); e2.Expediente == nil || !reflect.DeepEqual(*e2.Expediente, novo) {
		t.Fatalf("o expediente inválido mudou algo: %+v", e2.Expediente)
	}
}

func TestLocalizacao_MarcasEPausa(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	pc := computadorTeste(t, b, e.ID, "PC")
	ana, _ := entrar(t, b, pc, "2001", "Ana Souza")
	bia, _ := entrar(t, b, pc, "2002", "Bia")
	caio, _ := entrar(t, b, pc, "2003", "Caio")

	manda, em, por, err := b.MarcasDaPessoa(ctx, e.ID, ana.ID)
	if err != nil || manda || em != 0 || por != "" {
		t.Fatalf("marcas de quem nunca foi marcada = %v, %d, %q, %v", manda, em, por, err)
	}
	if err := b.Pausar(ctx, e.ID, ana.ID, "Bia", 5); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("Pausar sem a marca: %v; queria ErrNaoEncontrado", err)
	}
	if err := b.Retomar(ctx, e.ID, ana.ID); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("Retomar sem a marca: %v; queria ErrNaoEncontrado", err)
	}

	for _, id := range []int64{bia.ID, ana.ID} {
		if err := b.MarcarManda(ctx, e.ID, id, true); err != nil {
			t.Fatal(err)
		}
	}
	if err := b.Pausar(ctx, e.ID, ana.ID, "Ana Souza", 1000); err != nil {
		t.Fatal(err)
	}
	lista, err := b.Motoristas(ctx, e.ID)
	if err != nil || len(lista) != 2 {
		t.Fatalf("Motoristas = %+v, %v; queria Ana e Bia", lista, err)
	}
	if lista[0].ID != ana.ID || lista[0].Nome != "Ana Souza" || lista[0].Ramal != "2001" ||
		lista[0].EmpresaID != e.ID || lista[0].PausadaEm != 1000 || lista[0].PausadaPor != "Ana Souza" {
		t.Fatalf("a primeira = %+v", lista[0])
	}
	if lista[1].ID != bia.ID || lista[1].PausadaEm != 0 || lista[1].PausadaPor != "" {
		t.Fatalf("a segunda = %+v", lista[1])
	}
	manda, em, por, err = b.MarcasDaPessoa(ctx, e.ID, ana.ID)
	if err != nil || !manda || em != 1000 || por != "Ana Souza" {
		t.Fatalf("marcas = %v, %d, %q, %v", manda, em, por, err)
	}

	// Pausar de novo troca quem e quando; retomar duas vezes não dá erro.
	if err := b.Pausar(ctx, e.ID, ana.ID, "Bia", 2000); err != nil {
		t.Fatal(err)
	}
	if _, em, por, _ = b.MarcasDaPessoa(ctx, e.ID, ana.ID); em != 2000 || por != "Bia" {
		t.Fatalf("pausa trocada = %d, %q", em, por)
	}
	for range 2 {
		if err := b.Retomar(ctx, e.ID, ana.ID); err != nil {
			t.Fatal(err)
		}
	}
	if manda, em, por, _ = b.MarcasDaPessoa(ctx, e.ID, ana.ID); !manda || em != 0 || por != "" {
		t.Fatalf("depois de retomar = %v, %d, %q", manda, em, por)
	}

	// Tirar a marca tira a pausa.
	if err := b.Pausar(ctx, e.ID, bia.ID, "Ana Souza", 3000); err != nil {
		t.Fatal(err)
	}
	if err := b.MarcarManda(ctx, e.ID, bia.ID, false); err != nil {
		t.Fatal(err)
	}
	if manda, em, por, _ = b.MarcasDaPessoa(ctx, e.ID, bia.ID); manda || em != 0 || por != "" {
		t.Fatalf("depois de tirar a marca = %v, %d, %q", manda, em, por)
	}
	if lista, _ = b.Motoristas(ctx, e.ID); len(lista) != 1 || lista[0].ID != ana.ID {
		t.Fatalf("Motoristas = %+v; queria só a Ana", lista)
	}
	if err := b.Pausar(ctx, e.ID, bia.ID, "Ana Souza", 4000); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("Pausar sem a marca de novo: %v", err)
	}

	// Quem saiu: nada funciona, e não é motorista.
	exec(t, b, `UPDATE pessoas SET saiu_em = 1 WHERE id = ?`, ana.ID)
	if err := b.MarcarManda(ctx, e.ID, ana.ID, false); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("MarcarManda de quem saiu: %v", err)
	}
	if err := b.Retomar(ctx, e.ID, ana.ID); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("Retomar de quem saiu: %v", err)
	}
	if _, _, _, err := b.MarcasDaPessoa(ctx, e.ID, ana.ID); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("MarcasDaPessoa de quem saiu: %v", err)
	}
	if lista, _ = b.Motoristas(ctx, e.ID); len(lista) != 0 {
		t.Fatalf("Motoristas = %+v; queria vazia", lista)
	}
	if err := b.MarcarManda(ctx, e.ID, caio.ID, true); err != nil {
		t.Fatal(err)
	}
	exec(t, b, `UPDATE pessoas SET saiu_em = 1 WHERE id = ?`, caio.ID)
	if err := b.Pausar(ctx, e.ID, caio.ID, "x", 1); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("Pausar de quem saiu: %v", err)
	}
}

func TestLocalizacao_Motoristas_Ordem(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	pc := computadorTeste(t, b, e.ID, "PC")
	var ids []int64
	for _, p := range [][2]string{{"1", "Beatriz"}, {"2", "Álvaro"}, {"3", "alvaro"}, {"4", "Sem marca"}} {
		pessoa, _ := entrar(t, b, pc, p[0], p[1])
		ids = append(ids, pessoa.ID)
	}
	for _, id := range ids[:3] {
		if err := b.MarcarManda(ctx, e.ID, id, true); err != nil {
			t.Fatal(err)
		}
	}
	lista, err := b.Motoristas(ctx, e.ID)
	var got []int64
	for _, m := range lista {
		got = append(got, m.ID)
	}
	if err != nil || !slices.Equal(got, []int64{ids[1], ids[2], ids[0]}) {
		t.Fatalf("Motoristas = %v, %v; queria Álvaro, alvaro, Beatriz", got, err)
	}
	vazia, err := b.Motoristas(ctx, e.ID+99)
	if err != nil || vazia == nil || len(vazia) != 0 {
		t.Fatalf("sem motoristas = %#v, %v; queria uma lista vazia", vazia, err)
	}
}

func TestLocalizacao_Mapa(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	pc1 := computadorTeste(t, b, e.ID, "PC-1")
	pc2 := computadorTeste(t, b, e.ID, "PC-2")
	cel := celularTeste(t, b, e.ID, "CEL")

	if pc1.Tipo != "computador" || pc1.MostraMapa {
		t.Fatalf("computador novo = %+v; queria sem mapa", pc1)
	}
	if ids, err := b.ComputadoresDoMapa(ctx, e.ID); err != nil || ids == nil || len(ids) != 0 {
		t.Fatalf("mapa de quem não marcou = %#v, %v; queria vazia", ids, err)
	}
	if err := b.MarcarMapa(ctx, e.ID, pc2.ID, true); err != nil {
		t.Fatal(err)
	}
	if err := b.MarcarMapa(ctx, e.ID, pc1.ID, true); err != nil {
		t.Fatal(err)
	}
	if err := b.MarcarMapa(ctx, e.ID, cel.ID, true); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("MarcarMapa num celular: %v; queria ErrNaoEncontrado", err)
	}
	if ids, _ := b.ComputadoresDoMapa(ctx, e.ID); !slices.Equal(ids, []int64{pc1.ID, pc2.ID}) {
		t.Fatalf("mapa = %v", ids)
	}
	if c, err := b.ComputadorAtivo(ctx, pc1.ID); err != nil || !c.MostraMapa {
		t.Fatalf("ComputadorAtivo = %+v, %v", c, err)
	}
	if err := b.MarcarMapa(ctx, e.ID, pc1.ID, false); err != nil {
		t.Fatal(err)
	}
	if ids, _ := b.ComputadoresDoMapa(ctx, e.ID); !slices.Equal(ids, []int64{pc2.ID}) {
		t.Fatalf("mapa depois de tirar a marca = %v", ids)
	}
	if err := b.TirarComputador(ctx, e.ID, pc2.ID); err != nil {
		t.Fatal(err)
	}
	if ids, _ := b.ComputadoresDoMapa(ctx, e.ID); len(ids) != 0 {
		t.Fatalf("um computador tirado continua no mapa: %v", ids)
	}
	if err := b.MarcarMapa(ctx, e.ID, pc2.ID, true); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("MarcarMapa num computador tirado: %v", err)
	}
}

func TestLocalizacao_OutraEmpresa(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	acme, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	outra, _ := b.CriarEmpresa(ctx, "Outra Ltda")
	pc := computadorTeste(t, b, acme.ID, "PC")
	ana, _ := entrar(t, b, pc, "2001", "Ana")
	if err := b.MarcarManda(ctx, acme.ID, ana.ID, true); err != nil {
		t.Fatal(err)
	}
	if err := b.Pausar(ctx, acme.ID, ana.ID, "Ana", 7); err != nil {
		t.Fatal(err)
	}

	if err := b.MarcarManda(ctx, outra.ID, ana.ID, false); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("MarcarManda: %v", err)
	}
	if err := b.Pausar(ctx, outra.ID, ana.ID, "x", 9); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("Pausar: %v", err)
	}
	if err := b.Retomar(ctx, outra.ID, ana.ID); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("Retomar: %v", err)
	}
	if _, _, _, err := b.MarcasDaPessoa(ctx, outra.ID, ana.ID); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("MarcasDaPessoa: %v", err)
	}
	if err := b.MarcarMapa(ctx, outra.ID, pc.ID, true); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("MarcarMapa: %v", err)
	}
	if ids, _ := b.ComputadoresDoMapa(ctx, outra.ID); len(ids) != 0 {
		t.Fatalf("mapa da outra = %v", ids)
	}
	if lista, _ := b.Motoristas(ctx, outra.ID); len(lista) != 0 {
		t.Fatalf("motoristas da outra = %+v", lista)
	}
	if err := b.LigarLocalizacao(ctx, outra.ID+99, true); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("LigarLocalizacao de empresa que não existe: %v", err)
	}
	if err := b.GuardarExpediente(ctx, outra.ID+99, expediente.Padrao()); !errors.Is(err, ErrNaoEncontrado) {
		t.Fatalf("GuardarExpediente de empresa que não existe: %v", err)
	}
	// Nada mudou na empresa dona.
	manda, em, por, err := b.MarcasDaPessoa(ctx, acme.ID, ana.ID)
	if err != nil || !manda || em != 7 || por != "Ana" {
		t.Fatalf("marcas da Ana = %v, %d, %q, %v", manda, em, por, err)
	}
	if c, _ := b.ComputadorAtivo(ctx, pc.ID); c.MostraMapa {
		t.Fatal("o computador da ACME ganhou a marca do mapa")
	}
}

func TestLocalizacao_TipoDoComputador(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	cel := celularTeste(t, b, e.ID, "CEL")
	if cel.Tipo != "celular" {
		t.Fatalf("Tipo = %q; queria celular", cel.Tipo)
	}
	if c, err := b.ComputadorAtivo(ctx, cel.ID); err != nil || c.Tipo != "celular" {
		t.Fatalf("ComputadorAtivo = %+v, %v", c, err)
	}
	// O padrão das linhas que não dizem o tipo é computador.
	exec(t, b, `INSERT INTO computadores (id, empresa_id, chave_hash, nome, ligado_em, ultima_vez)
	            VALUES (900, ?, x'0A0B', 'Antigo', 1, 1)`, e.ID)
	if c, err := b.ComputadorAtivo(ctx, 900); err != nil || c.Tipo != "computador" || c.MostraMapa {
		t.Fatalf("linha antiga = %+v, %v", c, err)
	}
	// Um tipo que não existe o banco recusa.
	_, hash := segredo.NovaChave()
	if _, err := b.LigarComputador(ctx, e.ID, "X", hash, "tablet"); err == nil {
		t.Fatal("LigarComputador aceitou o tipo tablet")
	}
	// A chave devolve o tipo e a localização da empresa.
	chave, hash2 := segredo.NovaChave()
	_ = chave
	if _, err := b.LigarComputador(ctx, e.ID, "CEL-2", hash2, "celular"); err != nil {
		t.Fatal(err)
	}
	if err := b.LigarLocalizacao(ctx, e.ID, true); err != nil {
		t.Fatal(err)
	}
	c, emp, err := b.ComputadorPorChave(ctx, hash2)
	if err != nil || c.Tipo != "celular" || !emp.Localizacao || emp.Expediente == nil {
		t.Fatalf("ComputadorPorChave = %+v, %+v, %v", c, emp, err)
	}
	c, emp, err = b.ComputadorParaTrocar(ctx, hash2)
	if err != nil || c.Tipo != "celular" || !emp.Localizacao || emp.Expediente == nil {
		t.Fatalf("ComputadorParaTrocar = %+v, %+v, %v", c, emp, err)
	}
}

func TestLocalizacao_EmpresasComLocalizacao(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	a, _ := b.CriarEmpresa(ctx, "A Ltda")
	c, _ := b.CriarEmpresa(ctx, "C Ltda")
	_, _ = b.CriarEmpresa(ctx, "B Ltda")
	if l, err := b.EmpresasComLocalizacao(ctx); err != nil || l == nil || len(l) != 0 {
		t.Fatalf("sem nenhuma = %#v, %v; queria vazia", l, err)
	}
	for _, id := range []int64{c.ID, a.ID} {
		if err := b.LigarLocalizacao(ctx, id, true); err != nil {
			t.Fatal(err)
		}
	}
	l, err := b.EmpresasComLocalizacao(ctx)
	if err != nil || len(l) != 2 || l[0].ID != a.ID || l[1].ID != c.ID {
		t.Fatalf("empresas = %+v, %v; queria A e C", l, err)
	}
	if l[0].Expediente == nil || !reflect.DeepEqual(*l[0].Expediente, expediente.Padrao()) || !l[0].Localizacao {
		t.Fatalf("a empresa veio sem o expediente: %+v", l[0])
	}
	if err := b.LigarLocalizacao(ctx, a.ID, false); err != nil {
		t.Fatal(err)
	}
	if l, _ = b.EmpresasComLocalizacao(ctx); len(l) != 1 || l[0].ID != c.ID {
		t.Fatalf("depois de desligar = %+v", l)
	}
}

func TestLocalizacao_CelularesDaPessoa(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	pc := computadorTeste(t, b, e.ID, "PC")
	cel1 := celularTeste(t, b, e.ID, "CEL-1")
	cel2 := celularTeste(t, b, e.ID, "CEL-2")
	cel3 := celularTeste(t, b, e.ID, "CEL-3")
	ana, _ := entrar(t, b, pc, "2001", "Ana")
	entrar(t, b, cel1, "2001", "Ana")
	entrar(t, b, cel2, "2001", "Ana")
	entrar(t, b, cel3, "2002", "Bia")

	ids, err := b.CelularesDaPessoa(ctx, ana.ID)
	if err != nil || !slices.Equal(ids, []int64{cel1.ID, cel2.ID}) {
		t.Fatalf("celulares = %v, %v; queria %v", ids, err, []int64{cel1.ID, cel2.ID})
	}
	if err := b.TirarComputador(ctx, e.ID, cel1.ID); err != nil {
		t.Fatal(err)
	}
	if ids, _ = b.CelularesDaPessoa(ctx, ana.ID); !slices.Equal(ids, []int64{cel2.ID}) {
		t.Fatalf("depois de tirar um = %v", ids)
	}
	// Quem agora age como outra pessoa não conta.
	entrar(t, b, cel2, "2002", "Bia")
	if ids, _ = b.CelularesDaPessoa(ctx, ana.ID); len(ids) != 0 {
		t.Fatalf("celulares da Ana = %v; queria nenhum", ids)
	}
}

func TestPessoasDaEmpresa_LocalizacaoETipo(t *testing.T) {
	b := abrirTeste(t)
	ctx := context.Background()
	e, _ := b.CriarEmpresa(ctx, "ACME Comércio Ltda")
	pc := computadorTeste(t, b, e.ID, "PC")
	cel := celularTeste(t, b, e.ID, "CEL")
	ana, _ := entrar(t, b, pc, "2001", "Ana")
	entrar(t, b, cel, "2001", "Ana")
	if err := b.MarcarManda(ctx, e.ID, ana.ID, true); err != nil {
		t.Fatal(err)
	}
	if err := b.Pausar(ctx, e.ID, ana.ID, "Ana", 55); err != nil {
		t.Fatal(err)
	}
	if err := b.MarcarMapa(ctx, e.ID, pc.ID, true); err != nil {
		t.Fatal(err)
	}
	l, err := b.PessoasDaEmpresa(ctx, e.ID)
	if err != nil || len(l) != 1 {
		t.Fatalf("PessoasDaEmpresa = %+v, %v", l, err)
	}
	p := l[0]
	if !p.MandaLocalizacao || p.PausadaEm != 55 || p.PausadaPor != "Ana" || len(p.Computadores) != 2 {
		t.Fatalf("pessoa = %+v", p)
	}
	// Em ordem de nome: CEL, PC.
	if p.Computadores[0].Tipo != "celular" || p.Computadores[0].MostraMapa ||
		p.Computadores[1].Tipo != "computador" || !p.Computadores[1].MostraMapa {
		t.Fatalf("computadores = %+v", p.Computadores)
	}

	// A primeira página não lê esses campos: voltam zerados (o resto da pessoa vem igual). Só os computadores
	// entram: o celular fica de fora, e a última vez da pessoa é a dos computadores.
	todas, err := b.PessoasDeTodas(ctx)
	if err != nil || len(todas) != 1 || len(todas[0].Computadores) != 1 || todas[0].Computadores[0].Nome != "PC" ||
		todas[0].UltimaVez != todas[0].Computadores[0].UltimaVez {
		t.Fatalf("PessoasDeTodas = %+v, %v", todas, err)
	}
	q := todas[0]
	if q.MandaLocalizacao || q.PausadaEm != 0 || q.PausadaPor != "" {
		t.Fatalf("PessoasDeTodas leu a localização da pessoa: %+v", q)
	}
	for _, c := range q.Computadores {
		if c.Tipo != "" || c.MostraMapa {
			t.Fatalf("PessoasDeTodas leu o tipo ou o mapa do computador: %+v", c)
		}
	}
}
