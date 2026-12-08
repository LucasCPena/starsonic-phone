package admin

import (
	"fmt"
	"log/slog"
	"net/http"
	"net/url"
	"time"

	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/agenda"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/banco"
	"github.com/LucasCPena/starsonic-phone/chat-servidor/internal/tempo"
)

// A lista de contatos da empresa na página dela: o cartão onde se cola o link da planilha, a leitura na hora e a linha
// que diz como está a lista. Os textos são os do app do PC. Sem o leitor (Deps.Agenda nil), nada disto existe.
//
// Nada daqui vai a um log ou a uma mensagem de erro com o link: ele pode levar o resourcekey do Google. Os logs levam
// só o usuário, a empresa e o tipo do link.

// Os textos da página de erro de um link que não vale.
const (
	tituloLinkInvalido = "Link inválido"
	textoLinkInvalido  = "Use um link https://."
)

// cartaoLista é o cartão "Lista de contatos" da página da empresa.
type cartaoLista struct {
	Link     string   // o link guardado; vazio sem lista
	TemLink  bool     // com link, o cartão tem o "Atualizar agora" e o "Tirar a lista"
	Situacao []string // as linhas da situação; nenhuma sem link, ou com link e sem nenhuma leitura ainda
}

// contatosEscritos é "1 contato" ou "230 contatos".
func contatosEscritos(n int) string { return fmt.Sprintf("%d %s", n, plural(n, "contato", "contatos")) }

// horaDaLeitura é o <quando> da situação: "às 14:32" no mesmo dia, e "em 03/12 às 14:32" em outro, no horário de
// Brasília.
func horaDaLeitura(ms int64, agora time.Time) string {
	fuso := tempo.Fuso()
	t := time.UnixMilli(ms).In(fuso)
	if mesmoDia(t, agora.In(fuso)) {
		return "às " + t.Format("15:04")
	}
	return "em " + t.Format("02/01") + " às " + t.Format("15:04")
}

// situacaoDaLista são as linhas que dizem como está a lista: lendo; o erro da última leitura (com a última lista, se
// houve uma leitura boa); ou a hora da última leitura boa. Sem link, ou com link e sem nenhuma leitura ainda, nenhuma.
func situacaoDaLista(l banco.ListaDeContatos, temLink, lendo bool, agora time.Time) []string {
	if !temLink {
		return nil
	}
	if lendo {
		return []string{"Lendo a planilha…"}
	}
	ultima := ""
	if l.LidaEm > 0 {
		ultima = horaDaLeitura(l.LidaEm, agora) + " · " + contatosEscritos(l.Quantos)
	}
	if texto := agenda.TextoDoErro(l.Erro); texto != "" {
		linhas := []string{texto}
		if ultima != "" {
			linhas = append(linhas, "Última lista: "+ultima)
		}
		return linhas
	}
	if ultima != "" {
		return []string{"Atualizada " + ultima}
	}
	return nil
}

// cartaoDaLista monta o cartão da empresa.
func (p *painel) cartaoDaLista(r *http.Request, empresaID int64, agora time.Time) (*cartaoLista, error) {
	l, tem, err := p.banco.ListaDaEmpresa(r.Context(), empresaID)
	if err != nil {
		return nil, err
	}
	lendo := p.agenda.Lendo(empresaID)
	return &cartaoLista{Link: l.Link, TemLink: tem, Situacao: situacaoDaLista(l, tem, lendo, agora)}, nil
}

// POST /admin/empresas/{id}/planilha: guarda o link da planilha e pede a leitura. O campo vazio faz o mesmo que o
// "Tirar a lista". Um link que o leitor não abriria (que não é https://, que passa de 2048 bytes, ou cujo endereço o
// Go recusa) mostra a página de erro e não muda nada. O link vale como foi colado, e é guardado limpo, sem os brancos e
// as aspas das pontas (o agenda.Colado): o FonteDe dá o mesmo endereço para os dois.
func (p *painel) salvarPlanilha(w http.ResponseWriter, r *http.Request, s sessao) {
	e, ok := p.empresaDoCaminho(w, r, s)
	if !ok {
		return
	}
	link := agenda.LimparBrancos(r.PostForm.Get("link"))
	if link == "" {
		p.tirarListaDe(w, r, s, e.ID)
		return
	}
	fonte, ok := agenda.FonteDe(link, p.teste)
	if ok {
		_, err := url.Parse(fonte.Endereco)
		ok = err == nil
	}
	if !ok {
		p.erro(w, s, http.StatusBadRequest, tituloLinkInvalido, textoLinkInvalido)
		return
	}
	if err := p.banco.GuardarLinkDaLista(r.Context(), e.ID, agenda.Colado(link)); err != nil {
		p.erroDoBanco(w, r, s, err)
		return
	}
	p.agenda.Pedir(e.ID)
	slog.Info("admin: planilha da empresa", "usuario", s.Usuario, "empresa", e.ID, "tipo", agenda.NomeDoTipo(fonte.Tipo))
	http.Redirect(w, r, enderecoEmpresa(e.ID), http.StatusSeeOther)
}

// POST /admin/empresas/{id}/planilha/atualizar: pede a leitura agora, se a empresa tem link.
func (p *painel) atualizarPlanilha(w http.ResponseWriter, r *http.Request, s sessao) {
	e, ok := p.empresaDoCaminho(w, r, s)
	if !ok {
		return
	}
	_, tem, err := p.banco.ListaDaEmpresa(r.Context(), e.ID)
	if err != nil {
		p.erroServidor(w, s, err)
		return
	}
	if tem {
		p.agenda.Pedir(e.ID)
	}
	http.Redirect(w, r, enderecoEmpresa(e.ID), http.StatusSeeOther)
}

// POST /admin/empresas/{id}/planilha/tirar: tira o link e a lista da empresa.
func (p *painel) tirarPlanilha(w http.ResponseWriter, r *http.Request, s sessao) {
	e, ok := p.empresaDoCaminho(w, r, s)
	if !ok {
		return
	}
	p.tirarListaDe(w, r, s, e.ID)
}

func (p *painel) tirarListaDe(w http.ResponseWriter, r *http.Request, s sessao, empresaID int64) {
	tinha, err := p.banco.TirarListaDaEmpresa(r.Context(), empresaID)
	if err != nil {
		p.erroDoBanco(w, r, s, err)
		return
	}
	if tinha && p.agenda != nil {
		p.agenda.ListaTirada(r.Context(), empresaID)
	}
	slog.Info("admin: lista da empresa tirada", "usuario", s.Usuario, "empresa", empresaID)
	http.Redirect(w, r, enderecoEmpresa(empresaID), http.StatusSeeOther)
}
