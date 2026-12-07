// Package agenda lê a lista de contatos da empresa ("a agenda") da planilha cujo link o técnico cola na página da
// empresa, na administração do chat. Este arquivo porta as regras do link do app do PC
// (starsonic/desktop/ListaEmpresa.cpp): o que a pessoa colou vira o endereço que o servidor baixa, e a resposta HTTP
// já lida vira o resultado da busca.
//
// Nenhum link, endereço ou id daqui vai a um log ou a uma mensagem de erro: o link pode levar o resourcekey do Google.
package agenda

import (
	"strings"
)

// Tipo é o serviço de onde vem a planilha, pelo host do link.
type Tipo int

const (
	TipoGoogle          Tipo = iota // Google Planilhas
	TipoGooglePublicado             // Google Planilhas publicada na web
	TipoGoogleDrive
	TipoOneDrive
	TipoSharePoint
	TipoDropbox
	TipoOutro // outro https:// e, no modo de teste, o http://127.0.0.1
)

// Fonte é o que o servidor busca: o tipo do link e o endereço a baixar.
type Fonte struct {
	Tipo     Tipo
	Endereco string // o endereço a baixar
}

// tamanhoMaximoDoLink é o maior link aceito, em bytes, contados depois do LimparBrancos.
const tamanhoMaximoDoLink = 2048

// ---------------------------------------------------------------- Texto (só ASCII: o resto passa como veio)

func minusculaASCII(texto string) string {
	trocar := false
	for i := 0; i < len(texto); i++ {
		if texto[i] >= 'A' && texto[i] <= 'Z' {
			trocar = true
			break
		}
	}
	if !trocar {
		return texto
	}
	octetos := []byte(texto)
	for i, c := range octetos {
		if c >= 'A' && c <= 'Z' {
			octetos[i] = c - 'A' + 'a'
		}
	}
	return string(octetos)
}

// comecaSemCaixa diz se o texto tem o prefixo (escrito em minúsculas) a partir de pos, sem diferenciar a caixa.
func comecaSemCaixa(texto, prefixoMinusculo string, pos int) bool {
	if pos < 0 || pos+len(prefixoMinusculo) > len(texto) {
		return false
	}
	return minusculaASCII(texto[pos:pos+len(prefixoMinusculo)]) == prefixoMinusculo
}

func ehControle(c byte) bool { return c < 0x20 || c == 0x7F }

// temEspacoOuControle: num link, o espaço também não pode estar no meio.
func temEspacoOuControle(texto string) bool {
	for i := 0; i < len(texto); i++ {
		if texto[i] == ' ' || ehControle(texto[i]) {
			return true
		}
	}
	return false
}

func soDigitos(texto string) bool {
	if texto == "" {
		return false
	}
	for i := 0; i < len(texto); i++ {
		if texto[i] < '0' || texto[i] > '9' {
			return false
		}
	}
	return true
}

// ehIDGoogle: o id de uma planilha ou arquivo do Google tem letras, dígitos, '_' e '-'.
func ehIDGoogle(texto string) bool {
	if texto == "" {
		return false
	}
	for i := 0; i < len(texto); i++ {
		c := texto[i]
		if !(c >= '0' && c <= '9' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_' || c == '-') {
			return false
		}
	}
	return true
}

// ---------------------------------------------------------------- O link colado

// brancosDoLink são os brancos que saem das pontas do link colado, em UTF-8: os do ASCII e os invisíveis que o texto
// copiado traz junto (o Outlook clássico e o Word põem o U+00A0 no texto copiado).
var brancosDoLink = []string{
	" ", "\t", "\r", "\n",
	"\u00a0", // o espaço que não quebra
	// U+2000 a U+200A, os espaços de largura fixa, e U+200B, o de largura zero
	"\u2000", "\u2001", "\u2002", "\u2003", "\u2004", "\u2005", "\u2006", "\u2007", "\u2008", "\u2009", "\u200a",
	"\u200b",
	"\u202f", // o espaço estreito que não quebra
	"\u205f", // o espaço médio da matemática
	"\u3000", // o espaço ideográfico
	"\ufeff", // o BOM
}

// LimparBrancos devolve o texto colado sem os brancos das pontas (UTF-8): o espaço, o tab, o CR e o LF, e os
// invisíveis que o texto copiado traz junto, U+00A0, U+2000 a U+200B, U+202F, U+205F, U+3000 e U+FEFF. O meio fica como
// está. Porta o TrimLinkBlanks do PC.
func LimparBrancos(texto string) string {
	for {
		achou := false
		for _, branco := range brancosDoLink {
			if strings.HasPrefix(texto, branco) {
				texto = texto[len(branco):]
				achou = true
			}
		}
		if !achou {
			break
		}
	}
	for {
		achou := false
		for _, branco := range brancosDoLink {
			if strings.HasSuffix(texto, branco) {
				texto = texto[:len(texto)-len(branco)]
				achou = true
			}
		}
		if !achou {
			break
		}
	}
	return texto
}

// Colado é o link como a pessoa colou: sem os brancos das pontas e sem as aspas em volta (o "Copiar como caminho" do
// Explorer), nem os brancos de dentro delas. Porta o Pasted do PC. A página da empresa guarda o link assim.
func Colado(link string) string {
	texto := LimparBrancos(link)
	if len(texto) >= 2 && texto[0] == '"' && texto[len(texto)-1] == '"' {
		texto = LimparBrancos(texto[1 : len(texto)-1])
	}
	return texto
}

// ---------------------------------------------------------------- A consulta ("a=1&b=2")

func nomeDoParametro(parametro string) string {
	if i := strings.IndexByte(parametro, '='); i >= 0 {
		return parametro[:i]
	}
	return parametro
}

// valorDoParametro é o valor do primeiro parâmetro com esse nome; vazio se não tem (ou se não tem valor).
func valorDoParametro(consulta, nome string) string {
	for _, parametro := range strings.Split(consulta, "&") {
		if nomeDoParametro(parametro) != nome {
			continue
		}
		if i := strings.IndexByte(parametro, '='); i >= 0 {
			return parametro[i+1:]
		}
		return ""
	}
	return ""
}

// comParametro é a consulta com nome=valor: o parâmetro que já tem esse nome passa a valer o valor, no mesmo lugar;
// sem ele, nome=valor entra no fim. O resto fica como estava (a consulta vazia, ou terminada em '&', não ganha um '&'
// a mais).
func comParametro(consulta, nome, valor string) string {
	desejado := nome + "=" + valor
	parametros := strings.Split(consulta, "&")
	achou := false
	for i, parametro := range parametros {
		if nomeDoParametro(parametro) == nome {
			parametros[i] = desejado
			achou = true
		}
	}
	if !achou {
		if ultimo := len(parametros) - 1; parametros[ultimo] == "" {
			parametros[ultimo] = desejado
		} else {
			parametros = append(parametros, desejado)
		}
	}
	return strings.Join(parametros, "&")
}

// ---------------------------------------------------------------- O link https

type endereco struct {
	esquema     string // "https" ou "http"
	autoridade  string // o usuário@, o host em minúsculas e a :porta, como foram colados
	host        string // só o host, em minúsculas
	caminho     string // da primeira '/' até o '?' ou o '#'; vazio se não tem
	consulta    string // o que vem depois do '?'
	temConsulta bool
	fragmento   string // o que vem depois do '#'
}

// abrirLink abre o link em partes. Nada se não começa com o esquema (https ou http), se tem espaço ou caractere de
// controle, ou se não tem host. Porta o ParseHttps do PC.
func abrirLink(link, esquema string) (endereco, bool) {
	prefixo := esquema + "://"
	if !comecaSemCaixa(link, prefixo, 0) || temEspacoOuControle(link) {
		return endereco{}, false
	}
	resto := link[len(prefixo):]
	url := endereco{esquema: esquema}
	if i := strings.IndexByte(resto, '#'); i >= 0 {
		url.fragmento = resto[i+1:]
		resto = resto[:i]
	}
	if i := strings.IndexByte(resto, '?'); i >= 0 {
		url.temConsulta = true
		url.consulta = resto[i+1:]
		resto = resto[:i]
	}
	if i := strings.IndexByte(resto, '/'); i >= 0 {
		url.caminho = resto[i:]
		resto = resto[:i]
	}
	// O que sobra é o usuário, o host e a porta. O host é o que vem depois do último '@' e antes do primeiro ':'.
	usuario := ""
	if i := strings.LastIndexByte(resto, '@'); i >= 0 {
		usuario = resto[:i+1]
	}
	hostEPorta := resto[len(usuario):]
	porta := ""
	host := hostEPorta
	if i := strings.IndexByte(hostEPorta, ':'); i >= 0 {
		host = hostEPorta[:i]
		porta = hostEPorta[i:]
	}
	url.host = minusculaASCII(host)
	if url.host == "" {
		return endereco{}, false
	}
	url.autoridade = usuario + url.host + porta
	return url, true
}

// compor devolve o endereço de volta: o esquema, o usuário, o host em minúsculas e a porta, o caminho e a consulta
// dada. Sem o fragmento.
func (e endereco) compor(consulta string, temConsulta bool) string {
	texto := e.esquema + "://" + e.autoridade + e.caminho
	if temConsulta {
		texto += "?" + consulta
	}
	return texto
}

// noDominio diz se o host é o domínio, ou está num subdomínio dele: só na fronteira de um nome (a.sharepoint.com é do
// sharepoint.com; sharepoint.com.example.org e notsharepoint.com não).
func noDominio(host, dominio string) bool {
	if host == dominio {
		return true
	}
	return len(host) > len(dominio) && strings.HasSuffix(host, dominio) && host[len(host)-len(dominio)-1] == '.'
}

// comDownload é o mesmo link com o parâmetro valendo 1 (download=1, dl=1).
func comDownload(tipo Tipo, url endereco, nome string) Fonte {
	return Fonte{tipo, url.compor(comParametro(url.consulta, nome, "1"), true)}
}

// gidDe é o gid da aba do link: o do fragmento (que o Google atualiza ao trocar de aba) ou, sem ele, o da consulta.
// Só dígitos.
func gidDe(url endereco) string {
	for _, texto := range []string{url.fragmento, url.consulta} {
		if gid := valorDoParametro(texto, "gid"); soDigitos(gid) {
			return gid
		}
	}
	return ""
}

// downloadDoDrive é o arquivo <id> do Drive pelo endereço de baixar, com o resourcekey do link quando tem.
func downloadDoDrive(id string, url endereco) Fonte {
	local := "https://drive.google.com/uc?export=download&id=" + id
	if chave := valorDoParametro(url.consulta, "resourcekey"); chave != "" {
		local += "&resourcekey=" + chave
	}
	return Fonte{TipoGoogleDrive, local}
}

// fonteGoogle trata docs.google.com/spreadsheets/d/<id>/..., com o /u/<n>/ de quem tem mais de uma conta antes do /d/
// (planilha) ou /d/e/<id>/pubhtml e /pub (publicada na web). Nada se o caminho é de outra coisa (um documento, uma
// pasta...). Com o rtpof=true na consulta, a planilha é um arquivo do Office no Drive, aberto no Planilhas: o download
// dele, sem o gid. Porta o GoogleSource do PC.
func fonteGoogle(url endereco) (Fonte, bool) {
	partes := strings.Split(url.caminho, "/") // a primeira é vazia: o caminho começa com '/'
	i := 1
	if i >= len(partes) || partes[i] != "spreadsheets" {
		return Fonte{}, false
	}
	i++
	if i+1 < len(partes) && partes[i] == "u" && soDigitos(partes[i+1]) {
		i += 2
	}
	if i >= len(partes) || partes[i] != "d" {
		return Fonte{}, false
	}
	i++
	if i >= len(partes) {
		return Fonte{}, false
	}
	gid := gidDe(url)
	if partes[i] == "e" {
		if i+2 >= len(partes) || !ehIDGoogle(partes[i+1]) || (partes[i+2] != "pub" && partes[i+2] != "pubhtml") {
			return Fonte{}, false
		}
		local := "https://docs.google.com/spreadsheets/d/e/" + partes[i+1] + "/pub?output=csv"
		if gid != "" {
			local += "&gid=" + gid
		}
		if valorDoParametro(url.consulta, "single") == "true" {
			local += "&single=true"
		}
		return Fonte{TipoGooglePublicado, local}, true
	}
	if !ehIDGoogle(partes[i]) {
		return Fonte{}, false
	}
	if valorDoParametro(url.consulta, "rtpof") == "true" {
		return downloadDoDrive(partes[i], url), true
	}
	local := "https://docs.google.com/spreadsheets/d/" + partes[i] + "/export?format=csv"
	if gid != "" {
		local += "&gid=" + gid
	}
	return Fonte{TipoGoogle, local}, true
}

// fonteDrive trata drive.google.com: o arquivo do /file/d/<id>/..., do /open?id=<id> ou do /uc?id=<id>, com ou sem o
// /u/<n>/ de quem tem mais de uma conta antes, pelo endereço de baixar (downloadDoDrive). Nada se o caminho é de
// outra coisa (uma pasta...) ou se o id não é um id do Google. Porta o DriveSource do PC.
func fonteDrive(url endereco) (Fonte, bool) {
	partes := strings.Split(url.caminho, "/") // a primeira é vazia: o caminho começa com '/'
	i := 1
	if i+1 < len(partes) && partes[i] == "u" && soDigitos(partes[i+1]) {
		i += 2
	}
	id := ""
	if i+2 < len(partes) && partes[i] == "file" && partes[i+1] == "d" {
		id = partes[i+2]
	} else if i+1 == len(partes) && (partes[i] == "open" || partes[i] == "uc") {
		id = valorDoParametro(url.consulta, "id")
	}
	if !ehIDGoogle(id) {
		return Fonte{}, false
	}
	return downloadDoDrive(id, url), true
}

// fonteDoEndereco porta o HttpsSource do PC: o tipo vem do HOST do link, não de um pedaço dele.
func fonteDoEndereco(url endereco) Fonte {
	switch {
	case url.host == "docs.google.com":
		if fonte, ok := fonteGoogle(url); ok {
			return fonte
		}
	case url.host == "drive.google.com":
		if fonte, ok := fonteDrive(url); ok {
			return fonte
		}
	case noDominio(url.host, "1drv.ms") || noDominio(url.host, "onedrive.live.com"):
		return comDownload(TipoOneDrive, url, "download")
	case noDominio(url.host, "sharepoint.com"):
		return comDownload(TipoSharePoint, url, "download")
	case noDominio(url.host, "dropbox.com"):
		return comDownload(TipoDropbox, url, "dl")
	}
	return Fonte{TipoOutro, url.compor(url.consulta, url.temConsulta)}
}

// FonteDe porta o CompanySourceFor do PC, sem os caminhos de arquivo (o servidor não lê disco): o link colado, sem os
// brancos das pontas (LimparBrancos) e sem as aspas em volta, vira a fonte. Nada se não é um link https:// (um caminho
// de arquivo e um file:// não valem), se tem espaço ou caractere de controle no meio, ou se passa de 2048 bytes
// (contados depois do LimparBrancos). O esquema e o host se comparam sem caixa (e saem em minúsculas); o resto do
// endereço sai como foi colado. O #fragmento nunca vai ao servidor e sai (menos o gid do Google).
//
// No modo de teste, vale também o http:// quando o host é exatamente 127.0.0.1 (qualquer porta e caminho): sai como
// TipoOutro, com o link como está, sem o #fragmento.
func FonteDe(link string, teste bool) (Fonte, bool) {
	trecho := LimparBrancos(link)
	if len(trecho) > tamanhoMaximoDoLink {
		return Fonte{}, false
	}
	texto := Colado(trecho)
	if url, ok := abrirLink(texto, "https"); ok {
		return fonteDoEndereco(url), true
	}
	if teste {
		if url, ok := abrirLink(texto, "http"); ok && url.host == "127.0.0.1" {
			return Fonte{TipoOutro, url.compor(url.consulta, url.temConsulta)}, true
		}
	}
	return Fonte{}, false
}

// NomeDoTipo é o nome do tipo para os logs (que nunca levam o link). Porta o CompanySourceName do PC.
func NomeDoTipo(t Tipo) string {
	switch t {
	case TipoGoogle:
		return "Google Planilhas"
	case TipoGooglePublicado:
		return "Google Planilhas (publicada)"
	case TipoGoogleDrive:
		return "Google Drive"
	case TipoOneDrive:
		return "OneDrive"
	case TipoSharePoint:
		return "SharePoint"
	case TipoDropbox:
		return "Dropbox"
	}
	return "outro site"
}

// ---------------------------------------------------------------- A resposta HTTP

// ErroDaBusca é por que a busca não deu os bytes. BuscaFechada: o link fechado (401, 403, 404 ou uma página de entrar
// no lugar da planilha). BuscaSemConexao: sem rede, servidor fora do ar ou tempo esgotado. BuscaGrande: mais bytes que
// o limite da planilha.
type ErroDaBusca int

const (
	BuscaBoa ErroDaBusca = iota
	BuscaFechada
	BuscaSemConexao
	BuscaGrande
)

// pareceHTML diz se o corpo é uma página HTML no lugar da planilha (o Google ou a Microsoft pedindo login): ele
// começa, depois do BOM, dos espaços e dos comentários <!-- -->, com <!doctype html ou <html. A página de entrar da
// Microsoft começa com um comentário.
func pareceHTML(corpo []byte) bool {
	texto := string(corpo)
	pos := 0
	if comecaSemCaixa(texto, "\xef\xbb\xbf", 0) {
		pos = 3
	}
	for {
		for pos < len(texto) && strings.IndexByte(" \t\r\n", texto[pos]) >= 0 {
			pos++
		}
		if pos >= len(texto) {
			return false
		}
		if !comecaSemCaixa(texto, "<!--", pos) {
			break
		}
		fim := strings.Index(texto[pos+4:], "-->")
		if fim < 0 {
			return false
		}
		pos += 4 + fim + 3
	}
	return comecaSemCaixa(texto, "<!doctype html", pos) || comecaSemCaixa(texto, "<html", pos)
}

// ResultadoHTTP porta o FromHttp do PC: a resposta HTTP já lida (o status, se a rede falhou e se o corpo passou do
// limite) vira o resultado da busca.
//   - semRede: BuscaSemConexao (sem resposta não há status).
//   - 401, 403 e 404: BuscaFechada.
//   - 5xx e qualquer outro status que não seja o 200 (o redirecionamento não seguido, o 429...): BuscaSemConexao.
//   - grande, com um status que não falhou: BuscaGrande (o corpo cortado no limite não se julga).
//   - 200 com uma página HTML no lugar da planilha: BuscaFechada.
//   - 200 com o resto: BuscaBoa (quem lê a planilha decide se é planilha).
func ResultadoHTTP(status int, semRede, grande bool, corpo []byte) ErroDaBusca {
	switch {
	case semRede:
		return BuscaSemConexao
	case status == 401 || status == 403 || status == 404:
		return BuscaFechada
	case status >= 500 && status < 600:
		return BuscaSemConexao
	case grande:
		// Depois do status: a página de erro grande de um link fechado ou de um servidor fora do ar diz o que o
		// status diz.
		return BuscaGrande
	case status != 200:
		return BuscaSemConexao
	case pareceHTML(corpo):
		return BuscaFechada
	}
	return BuscaBoa
}
