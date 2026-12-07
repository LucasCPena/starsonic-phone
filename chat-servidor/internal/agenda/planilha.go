package agenda

import (
	"archive/zip"
	"bytes"
	"cmp"
	"encoding/xml"
	"errors"
	"io"
	"math"
	"slices"
	"strings"
	"unicode/utf8"
)

// Contato é um contato da lista da empresa: uma linha da planilha. Porta o SheetContact do PC.
type Contato struct {
	Nome   string `json:"nome"`
	Numero string `json:"numero"` // como foi escrito na planilha
	Obs    string `json:"obs,omitempty"`
}

// ErroDaPlanilha é por que a planilha não foi lida. Porta o SheetError do PC.
type ErroDaPlanilha int

const (
	// PlanilhaBoa: lida. A planilha só com o cabeçalho é uma lista vazia válida.
	PlanilhaBoa ErroDaPlanilha = iota
	// PlanilhaIlegivel: sem as colunas, ou o arquivo não é planilha (um zip que não abre ou sem o xl/workbook.xml, um
	// XML estragado, uma página HTML, um arquivo sem linhas).
	PlanilhaIlegivel
	// PlanilhaGrande (spec 6.3): mais de MaxBytes bytes, mais de MaxContatos contatos, ou uma parte do .xlsx com mais
	// de 50 MB descompactada (o tamanho é conferido antes de descompactar); e, no .xlsx, o texto das células da aba,
	// somado, com mais de 50 MB (um texto compartilhado grande, usado em muitas células).
	PlanilhaGrande
)

// Os limites da planilha (spec 6.3).
const (
	MaxBytes    = 10485760 // 10 MB
	MaxContatos = 10000
)

const (
	// maxParte é o maior tamanho de uma parte do .xlsx descompactada, e do texto das células da aba somado (50 MB):
	// protege de um .xlsx feito para encher a memória.
	maxParte = 52428800
	// Os limites que a spec não dá, contra um arquivo feito para travar a leitura: as colunas vão até a do Excel
	// (XFD; as células depois dela ficam de fora, como no Excel), e o XML não passa de 256 níveis nem de 256 atributos
	// num elemento (o .xlsx usa uns 10 e uns 20).
	maxColunas         = 16384
	maxProfundidadeXML = 256
	maxAtributosXML    = 256
)

// LerPlanilha porta o ReadContactSheet do PC: os contatos da planilha (os bytes do arquivo), na ordem dela; com erro,
// nenhum. O que falha na leitura vira o erro.
//
// O formato sai do conteúdo, não da extensão: os bytes que começam com "PK" são um .xlsx; o resto é CSV.
//   - .xlsx: a primeira aba na ordem do xl/workbook.xml (mesmo escondida), achada pelo r:id dela no
//     xl/_rels/workbook.xml.rels. As células: o texto compartilhado (sharedStrings, também o texto com formatação, em
//     pedaços), o texto na própria célula (inlineStr) e o número; da fórmula vale o valor guardado (<v>). Um número
//     inteiro sai sem a notação científica e sem ".0" (1.1999998888E10 vira "11999998888"); o número que não é
//     inteiro, a data e os outros tipos saem como estão no <v>. Cada célula fica na coluna da referência dela
//     (r="C5"): as que faltam ficam vazias.
//   - CSV: UTF-8, com ou sem o BOM; o que não é UTF-8 válido é lido como Windows-1252 (textoDoCSV). O separador é a
//     vírgula, o ponto e vírgula ou o tab: o que mais aparece fora das aspas na primeira linha não vazia (no empate,
//     ';', depois ',', depois o tab; sem nenhum, uma coluna só). Aspas duplas, com "" dentro e com quebras de linha.
//     A linha termina em CRLF, LF ou CR. Uma página HTML (o Google ou a Microsoft pedindo login) não é planilha.
//
// As colunas (spec 6.2). O cabeçalho é a primeira linha não vazia; os nomes das colunas são comparados sem acento, sem
// caixa e sem espaços nas pontas:
//   - nome: "nome", "name", "contato"; na linha sem o nome, "First Name" e "Last Name" juntos (o CSV do MicroSIP);
//   - número: "numero", "number", "telefone", "fone", "ramal", "celular", "phone", "phone number", "primary phone",
//     "mobile", "mobile number"; com várias, vale a primeira, da esquerda para a direita, que tem um número na linha;
//   - observação: "observacao", "obs", "comment", "notes", "setor", "departamento", "empresa".
//
// Um nome repetido no cabeçalho: vale a coluna mais à esquerda. Sem o nome e o número no cabeçalho: se a coluna B da
// primeira linha é um número (2 dígitos ou mais depois do NormalizarNumero, e nenhuma letra), a planilha não tem
// cabeçalho, e desde a primeira linha A é o nome, B o número e C a observação; senão, PlanilhaIlegivel.
//
// Em cada linha, o nome, o número e a observação saem sem espaços nas pontas. O número fica como foi escrito, e só
// vale se o NormalizarNumero dele não fica vazio. A linha sem nome ou sem número fica de fora, sem erro.
func LerPlanilha(dados []byte) ([]Contato, ErroDaPlanilha) {
	if len(dados) > MaxBytes {
		return nil, PlanilhaGrande
	}
	linhas := novosContatosDasLinhas()
	var erro ErroDaPlanilha
	if bytes.HasPrefix(dados, []byte("PK")) {
		erro = lerXLSX(dados, linhas)
	} else {
		erro = lerCSV(dados, linhas)
	}
	if erro != PlanilhaBoa {
		return nil, erro
	}
	return linhas.lidos()
}

// NormalizarNumero é o número como ele se disca: sem o espaço, o tab, o CR, o LF e o U+00A0 das pontas e, como no
// NormalizeDialString do PC, sem o espaço, o tab, o '-', o '.', o '(' e o ')' do meio, e com o '+' só quando ele é o
// primeiro caractere que sobra. O número da planilha que fica vazio aqui não vale.
func NormalizarNumero(numero string) string {
	return normalizarDiscagem(semEspacosNasPontas(numero))
}

// ---------------------------------------------------------------- Texto

func ehDigito(c byte) bool { return c >= '0' && c <= '9' }

// semEspacosNasPontas porta o TrimSpaces do PC: o texto sem o espaço, o tab, as quebras de linha e o espaço que não
// quebra (U+00A0) das pontas.
func semEspacosNasPontas(texto string) string { return strings.Trim(texto, " \t\r\n\u00a0") }

// normalizarDiscagem porta o NormalizeDialString do PC: sem o espaço, o tab, o '-', o '.', o '(' e o ')', e com o '+'
// só quando ele é o primeiro caractere que sobra. Os bytes que não são ASCII passam como vieram.
func normalizarDiscagem(numero string) string {
	saida := make([]byte, 0, len(numero))
	for i := 0; i < len(numero); i++ {
		switch c := numero[i]; c {
		case ' ', '\t', '-', '.', '(', ')':
		case '+':
			if len(saida) == 0 {
				saida = append(saida, c)
			}
		default:
			saida = append(saida, c)
		}
	}
	return string(saida)
}

// tabelaSemAcento são as letras latinas de U+00C0 a U+017F sem acento e sem caixa; '.' é sem troca (os sinais de
// multiplicar e de dividir).
const tabelaSemAcento = "aaaaaaaceeeeiiiidnooooo.ouuuuyts" +
	"aaaaaaaceeeeiiiidnooooo.ouuuuyty" +
	"aaaaaaccccccccddddeeeeeeeeeegggg" +
	"gggghhhhiiiiiiiiiiiijjkkklllllll" +
	"lllnnnnnnnnnoooooooorrrrrrssssss" +
	"ssttttttuuuuuuuuuuuuwwyyyzzzzzzs"

// semAcentoNemCaixa porta o FoldForSearch do PC: as letras latinas sem acento e em minúsculas; o resto como está.
func semAcentoNemCaixa(texto string) string {
	var saida strings.Builder
	saida.Grow(len(texto))
	for _, r := range texto {
		switch {
		case r >= 0xC0 && r <= 0x17F && tabelaSemAcento[r-0xC0] != '.':
			saida.WriteByte(tabelaSemAcento[r-0xC0])
		case r >= 'A' && r <= 'Z':
			saida.WriteRune(r - 'A' + 'a')
		default:
			saida.WriteRune(r)
		}
	}
	return saida.String()
}

// ---------------------------------------------------------------- As colunas (spec 6.2)

// celula é uma célula com texto (UTF-8) de uma linha da planilha, na coluna dela (0 = A). As vazias não entram, e as
// de uma linha vêm em ordem de coluna. Porta o Cell do PC.
type celula struct {
	coluna int
	texto  string
}

// semColuna é a coluna que a planilha não tem: maior que todas, como o kNoColumn do PC.
const semColuna = math.MaxInt

func porColuna(a, b celula) int { return cmp.Compare(a.coluna, b.coluna) }

// textoDaCelula porta o CellText do PC: o texto da coluna na linha, sem espaços nas pontas; vazio se a linha não tem
// a célula. Com a coluna repetida (um .xlsx estragado), vale a primeira.
func textoDaCelula(linha []celula, coluna int) string {
	i, achou := slices.BinarySearchFunc(linha, coluna, func(c celula, coluna int) int {
		return cmp.Compare(c.coluna, coluna)
	})
	if !achou {
		return ""
	}
	return semEspacosNasPontas(linha[i].texto)
}

// campo é o que uma coluna é. Porta o Field do PC.
type campo int

const (
	campoNenhum campo = iota
	campoNome
	campoPrimeiroNome
	campoSobrenome
	campoNumero
	campoObs
)

// titulos são os nomes das colunas, sem acento e sem caixa (semAcentoNemCaixa), e o que cada uma é. Porta o kTitles do
// PC.
var titulos = map[string]campo{
	"nome": campoNome, "name": campoNome, "contato": campoNome,
	"first name": campoPrimeiroNome, "last name": campoSobrenome,
	"numero": campoNumero, "number": campoNumero, "telefone": campoNumero, "fone": campoNumero, "ramal": campoNumero,
	"celular": campoNumero, "phone": campoNumero, "phone number": campoNumero, "primary phone": campoNumero,
	"mobile": campoNumero, "mobile number": campoNumero,
	"observacao": campoObs, "obs": campoObs, "comment": campoObs, "notes": campoObs, "setor": campoObs,
	"departamento": campoObs, "empresa": campoObs,
}

// campoDoTitulo porta o FieldFor do PC: o que é a coluna, pelo nome dela no cabeçalho.
func campoDoTitulo(titulo string) campo {
	return titulos[semAcentoNemCaixa(semEspacosNasPontas(titulo))]
}

// pareceNumero porta o LooksLikeNumber do PC: a coluna B da primeira linha de uma planilha sem cabeçalho tem 2 dígitos
// ou mais depois do normalizarDiscagem, e nenhuma letra (as latinas, com ou sem acento).
func pareceNumero(texto string) bool {
	digitos := 0
	for _, r := range semAcentoNemCaixa(normalizarDiscagem(texto)) {
		if r >= 'a' && r <= 'z' {
			return false
		}
		if r >= '0' && r <= '9' {
			digitos++
		}
	}
	return digitos >= 2
}

// contatosDasLinhas porta o ContactRows do PC: as linhas (com as células em ordem de coluna) viram contatos, uma por
// vez. A primeira não vazia decide as colunas (o cabeçalho, ou A, B e C quando não há cabeçalho), e cada linha depois
// dela vira um contato ou fica de fora.
type contatosDasLinhas struct {
	comecou      bool // a primeira linha não vazia já chegou
	cabecalho    bool // e ela era o cabeçalho
	nome         int
	primeiroNome int
	sobrenome    int
	obs          int
	numeros      []int // em ordem (as células chegam em ordem de coluna), para a busca do adicionarContato
	contatos     []Contato
}

func novosContatosDasLinhas() *contatosDasLinhas {
	return &contatosDasLinhas{
		nome:         semColuna,
		primeiroNome: semColuna,
		sobrenome:    semColuna,
		obs:          semColuna,
		contatos:     []Contato{},
	}
}

// adicionar porta o Add do PC: a primeira linha não vazia decide as colunas; as outras viram contatos.
func (l *contatosDasLinhas) adicionar(linha []celula) ErroDaPlanilha {
	if !l.comecou {
		if emBranco(linha) {
			return PlanilhaBoa
		}
		if erro := l.comecar(linha); erro != PlanilhaBoa {
			return erro
		}
		if l.cabecalho {
			return PlanilhaBoa
		}
	}
	return l.adicionarContato(linha)
}

// lidos porta o Take do PC: os contatos lidos; PlanilhaIlegivel se a planilha não tinha nenhuma linha.
func (l *contatosDasLinhas) lidos() ([]Contato, ErroDaPlanilha) {
	if !l.comecou {
		return nil, PlanilhaIlegivel
	}
	return l.contatos, PlanilhaBoa
}

// emBranco diz se a linha não tem nada além de espaços.
func emBranco(linha []celula) bool {
	for _, c := range linha {
		if semEspacosNasPontas(c.texto) != "" {
			return false
		}
	}
	return true
}

// comecar porta o Start do PC: as colunas, pela primeira linha não vazia. Com uma coluna de nome e uma de número, ela é
// o cabeçalho; sem elas, e com um número na coluna B, a planilha não tem cabeçalho (A, B e C, desde esta linha); senão,
// PlanilhaIlegivel.
func (l *contatosDasLinhas) comecar(linha []celula) ErroDaPlanilha {
	l.comecou = true
	for _, c := range linha {
		switch campoDoTitulo(c.texto) {
		case campoNome:
			l.nome = min(l.nome, c.coluna)
		case campoPrimeiroNome:
			l.primeiroNome = min(l.primeiroNome, c.coluna)
		case campoSobrenome:
			l.sobrenome = min(l.sobrenome, c.coluna)
		case campoNumero:
			l.numeros = append(l.numeros, c.coluna)
		case campoObs:
			l.obs = min(l.obs, c.coluna)
		}
	}
	nomeada := l.nome != semColuna || l.primeiroNome != semColuna || l.sobrenome != semColuna
	if nomeada && len(l.numeros) > 0 {
		l.cabecalho = true
		return PlanilhaBoa
	}
	if !pareceNumero(textoDaCelula(linha, 1)) {
		return PlanilhaIlegivel
	}
	// Sem cabeçalho: A, B e C, desde esta linha.
	l.nome, l.primeiroNome, l.sobrenome = 0, semColuna, semColuna
	l.numeros = []int{1}
	l.obs = 2
	return PlanilhaBoa
}

// adicionarContato porta o AddContact do PC: a linha vira um contato, ou fica de fora sem o nome ou sem o número.
// PlanilhaGrande no contato depois do MaxContatos.
func (l *contatosDasLinhas) adicionarContato(linha []celula) ErroDaPlanilha {
	nome := textoDaCelula(linha, l.nome)
	if nome == "" {
		primeiro := textoDaCelula(linha, l.primeiroNome)
		sobrenome := textoDaCelula(linha, l.sobrenome)
		if primeiro == "" || sobrenome == "" {
			nome = primeiro + sobrenome
		} else {
			nome = primeiro + " " + sobrenome
		}
	}
	if nome == "" {
		return PlanilhaBoa
	}
	// O número: a célula mais à esquerda numa coluna de número cujo normalizarDiscagem não fica vazio. A linha é
	// percorrida pelas células que ela tem, cada uma com uma busca nas colunas de número, e não pelas colunas de
	// número: um cabeçalho com milhares delas não multiplica o trabalho pelas linhas.
	numero := ""
	anterior := semColuna
	for _, c := range linha {
		if c.coluna == anterior {
			continue // a mesma coluna de novo (um .xlsx estragado): vale a primeira
		}
		anterior = c.coluna
		if _, achou := slices.BinarySearch(l.numeros, c.coluna); !achou {
			continue
		}
		numero = semEspacosNasPontas(c.texto)
		if normalizarDiscagem(numero) != "" {
			break
		}
		numero = ""
	}
	if numero == "" {
		return PlanilhaBoa
	}
	if len(l.contatos) == MaxContatos {
		return PlanilhaGrande
	}
	l.contatos = append(l.contatos, Contato{Nome: nome, Numero: numero, Obs: textoDaCelula(linha, l.obs)})
	return PlanilhaBoa
}

// ---------------------------------------------------------------- CSV (spec 6.1)

// tamanhoDaSequenciaUTF8 porta o Utf8SequenceSize do PC: quantos bytes tem a sequência UTF-8 bem formada que começa em
// pos (um byte de 0x80 em diante); 0 se ali não começa uma. Bem formada é a que o utf8.DecodeRune aceita: sem a forma
// longa, sem os substitutos (U+D800 a U+DFFF) e sem passar de U+10FFFF.
func tamanhoDaSequenciaUTF8(dados []byte, pos int) int {
	if r, tamanho := utf8.DecodeRune(dados[pos:]); r != utf8.RuneError || tamanho > 1 {
		return tamanho
	}
	return 0
}

// windows1252 é o Windows-1252 de 0x80 a 0x9F (o euro, as aspas curvas, os travessões...); o resto é o Latin-1. Os
// cinco códigos que ele não define ficam com o caractere de controle do mesmo número, como no Windows.
var windows1252 = [32]rune{
	0x20AC, 0x0081, 0x201A, 0x0192, 0x201E, 0x2026, 0x2020, 0x2021, 0x02C6, 0x2030, 0x0160,
	0x2039, 0x0152, 0x008D, 0x017D, 0x008F, 0x0090, 0x2018, 0x2019, 0x201C, 0x201D, 0x2022,
	0x2013, 0x2014, 0x02DC, 0x2122, 0x0161, 0x203A, 0x0153, 0x009D, 0x017E, 0x0178,
}

// caractereWindows1252 porta o Windows1252 do PC: o caractere do Windows-1252 de um byte de 0x80 em diante.
func caractereWindows1252(b byte) rune {
	if b < 0xA0 {
		return windows1252[b-0x80]
	}
	return rune(b)
}

// textoDoCSV porta o CsvText do PC: o texto do CSV em UTF-8 (spec 6.1), já sem o BOM (bom: o arquivo tinha o BOM do
// UTF-8). Uma passada conta as sequências UTF-8 bem formadas de mais de um byte e os bytes soltos, os de 0x80 em
// diante que não começam uma:
//   - sem nenhum solto, o texto já é UTF-8 e fica como está;
//   - com o BOM, que declara o UTF-8, ou com mais sequências do que soltos, uma sequência por vez: a bem formada fica
//     como está, e cada solto é lido como Windows-1252. Um byte perdido num CSV em UTF-8 (uma linha colada de um
//     arquivo em Windows-1252, o 0xE9 de "José") não leva o arquivo inteiro para o Windows-1252;
//   - senão, o arquivo inteiro é Windows-1252, cada byte de 0x80 em diante. É o CSV que o Excel grava (sem o BOM),
//     onde a maiúscula com acento colada num espaço que não quebra (o "JOSÉ" com o É, C9 A0) pareceria UTF-8.
func textoDoCSV(dados []byte, bom bool) string {
	sequencias, soltos := 0, 0
	for pos := 0; pos < len(dados); {
		if dados[pos] < 0x80 {
			pos++
			continue
		}
		if tamanho := tamanhoDaSequenciaUTF8(dados, pos); tamanho == 0 {
			soltos++
			pos++
		} else {
			sequencias++
			pos += tamanho
		}
	}
	if soltos == 0 {
		return string(dados)
	}
	porSequencia := bom || sequencias > soltos
	var texto strings.Builder
	texto.Grow(len(dados))
	for pos := 0; pos < len(dados); {
		b := dados[pos]
		if b < 0x80 {
			texto.WriteByte(b)
			pos++
			continue
		}
		tamanho := 0
		if porSequencia {
			tamanho = tamanhoDaSequenciaUTF8(dados, pos)
		}
		if tamanho == 0 {
			texto.WriteRune(caractereWindows1252(b))
			pos++
			continue
		}
		texto.Write(dados[pos : pos+tamanho])
		pos += tamanho
	}
	return texto.String()
}

// comecaComHTML porta o LooksLikeHtml do PC: uma página HTML no lugar da planilha (o Google ou a Microsoft pedindo
// login).
func comecaComHTML(texto string) bool {
	inicio := strings.TrimLeft(texto, " \t\r\n")
	cabeca := minusculaASCII(inicio[:min(len(inicio), 14)])
	return cabeca == "<!doctype html" || strings.HasPrefix(cabeca, "<html")
}

// separadorDoCSV porta o DetectSeparator do PC: o separador é o que mais aparece fora das aspas na primeira linha com
// algo além de espaços e tabs; no empate, ';', ',' e o tab, nessa ordem. 0 sem nenhum: uma coluna só.
func separadorDoCSV(texto string) byte {
	separadores := [3]byte{';', ',', '\t'}
	pos := 0
	for pos < len(texto) {
		var contagem [3]int
		conteudo := false
		entreAspas := false
		comecoDoCampo := true // as aspas só abrem no começo do campo, como na leitura
		for ; pos < len(texto); pos++ {
			c := texto[pos]
			if entreAspas {
				if c == '"' {
					if pos+1 < len(texto) && texto[pos+1] == '"' {
						pos++
					} else {
						entreAspas = false
					}
				}
				continue
			}
			if c == '\r' || c == '\n' {
				break
			}
			if c == '"' && comecoDoCampo {
				entreAspas = true
				conteudo = true
				continue
			}
			comecoDoCampo = false
			for k, separador := range separadores {
				if c == separador {
					contagem[k]++
					comecoDoCampo = true
				}
			}
			if c != ' ' && c != '\t' {
				conteudo = true
			}
		}
		pos++ // a quebra de linha
		if !conteudo {
			continue
		}
		melhor := 0
		for k := 1; k < len(separadores); k++ {
			if contagem[k] > contagem[melhor] {
				melhor = k
			}
		}
		if contagem[melhor] == 0 {
			return 0
		}
		return separadores[melhor]
	}
	return 0
}

// lerLinhasDoCSV porta o ReadCsvRows do PC: as linhas do CSV (já em UTF-8). As aspas só abrem no começo do campo;
// dentro delas, "" é uma aspa e a quebra de linha fica no texto; o que vier depois da aspa do fim, até o separador,
// entra no campo; sem a aspa do fim, o campo vai até o fim do arquivo. A última linha pode não ter a quebra.
func lerLinhasDoCSV(texto string, separador byte, linhas *contatosDasLinhas) ErroDaPlanilha {
	var linha []celula
	var campo []byte
	coluna := 0
	comecoDoCampo := true
	naLinha := false // a linha tem algum caractere
	fimDoCampo := func() {
		if len(campo) > 0 && coluna < maxColunas {
			linha = append(linha, celula{coluna, string(campo)})
		}
		campo = campo[:0]
		coluna++
		comecoDoCampo = true
	}
	fimDaLinha := func() ErroDaPlanilha {
		fimDoCampo()
		erro := linhas.adicionar(linha)
		linha = linha[:0]
		coluna = 0
		naLinha = false
		return erro
	}
	for pos := 0; pos < len(texto); {
		c := texto[pos]
		pos++
		if c == '\r' || c == '\n' {
			if c == '\r' && pos < len(texto) && texto[pos] == '\n' {
				pos++
			}
			if erro := fimDaLinha(); erro != PlanilhaBoa {
				return erro
			}
			continue
		}
		naLinha = true
		if c == '"' && comecoDoCampo {
			comecoDoCampo = false
			for pos < len(texto) {
				dentro := texto[pos]
				pos++
				if dentro == '"' {
					if pos >= len(texto) || texto[pos] != '"' {
						break // a aspa do fim
					}
					pos++ // "" é uma aspa
				}
				campo = append(campo, dentro)
			}
		} else if separador != 0 && c == separador {
			fimDoCampo()
		} else {
			comecoDoCampo = false
			campo = append(campo, c)
		}
	}
	if naLinha {
		return fimDaLinha()
	}
	return PlanilhaBoa
}

// lerCSV porta o ReadCsv do PC.
func lerCSV(dados []byte, linhas *contatosDasLinhas) ErroDaPlanilha {
	semBOM := bytes.TrimPrefix(dados, []byte("\xef\xbb\xbf"))
	texto := textoDoCSV(semBOM, len(semBOM) != len(dados))
	if comecaComHTML(texto) {
		return PlanilhaIlegivel
	}
	return lerLinhasDoCSV(texto, separadorDoCSV(texto), linhas)
}

// ---------------------------------------------------------------- XML

// eventoXML é o que o leitorXML achou: o começo ou o fim de um elemento, o texto entre eles, ou o fim do XML.
type eventoXML int

const (
	xmlComeco eventoXML = iota
	xmlFim
	xmlTexto
	xmlAcabou
)

// leitorXML porta o XmlReader do PC sobre o encoding/xml: um evento por vez, o começo e o fim de cada elemento (pelo
// nome local, sem o prefixo; um elemento vazio dá os dois), com os atributos no começo, e o texto entre eles. Os
// comentários, o <?xml ...?> e o <!DOCTYPE> ficam de fora; o CDATA é texto; o texto fora do elemento raiz fica de
// fora. As entidades &amp; &lt; &gt; &quot; &apos; e as referências &#N; e &#xH; viram o caractere; uma entidade
// desconhecida e um & solto ficam como estão, como no PC, e por isso o decodificador não é estrito.
//
// Sem o modo estrito, o Decoder.Token inventaria os fins que faltam em vez de recusar o XML. Por isso a leitura é pelo
// RawToken, e é o leitorXML que confere que cada fim fecha o elemento aberto (pelo nome com o prefixo, como no PC) e
// que nenhum fica aberto no fim, e que conta os níveis. Os atributos são contados pelo contadorDeAtributos, enquanto
// o decodificador lê a marca, como no PC. O XML estragado (uma marca sem fim, um fim que não fecha o elemento aberto,
// o arquivo que acaba com um elemento aberto, mais de maxProfundidadeXML níveis ou mais de maxAtributosXML atributos
// num elemento) faz o proximo dar ok falso.
type leitorXML struct {
	contador      *contadorDeAtributos
	decodificador *xml.Decoder
	abertos       []xml.Name // os elementos abertos, com o prefixo
	nome          string     // o nome local do elemento (xmlComeco e xmlFim)
	texto         []byte     // o texto (xmlTexto); vale até o próximo evento
	atributos     []xml.Attr // os atributos do elemento que começou (xmlComeco)
}

func novoLeitorXML(dados []byte) *leitorXML {
	contador := &contadorDeAtributos{dados: dados}
	decodificador := xml.NewDecoder(contador)
	decodificador.Strict = false
	return &leitorXML{contador: contador, decodificador: decodificador}
}

// pedaco é o próximo pedaço do decodificador, com o contador avisado de que um pedaço começa.
func (l *leitorXML) pedaco() (xml.Token, error) {
	l.contador.novoPedaco()
	return l.decodificador.RawToken()
}

// proximo é o próximo evento; ok é falso se o XML está estragado. Porta o Next do PC.
func (l *leitorXML) proximo() (evento eventoXML, ok bool) {
	for {
		pedaco, err := l.pedaco()
		if err == io.EOF {
			return xmlAcabou, len(l.abertos) == 0
		}
		if err != nil {
			return xmlAcabou, false
		}
		switch p := pedaco.(type) {
		case xml.StartElement:
			// O contador já para o decodificador no 257º atributo; aqui é a mesma regra, conferida na marca pronta.
			if len(p.Attr) > maxAtributosXML || len(l.abertos) == maxProfundidadeXML {
				return xmlAcabou, false
			}
			l.abertos = append(l.abertos, p.Name)
			l.nome = p.Name.Local
			l.atributos = p.Attr
			return xmlComeco, true
		case xml.EndElement:
			if len(l.abertos) == 0 || l.abertos[len(l.abertos)-1] != p.Name {
				return xmlAcabou, false
			}
			l.abertos = l.abertos[:len(l.abertos)-1]
			l.nome = p.Name.Local
			return xmlFim, true
		case xml.CharData:
			if len(l.abertos) > 0 {
				l.texto = p
				return xmlTexto, true
			}
		}
	}
}

// atributo porta o Attribute do PC: o valor do atributo do elemento que começou, pelo nome local; vazio se não há.
func (l *leitorXML) atributo(nome string) string {
	for _, a := range l.atributos {
		if a.Name.Local == nome {
			return a.Value
		}
	}
	return ""
}

// errMarcaRecusada é o erro que o contadorDeAtributos dá ao decodificador para pará-lo. Ele não sai daqui: a leitura
// vira PlanilhaIlegivel.
var errMarcaRecusada = errors.New("agenda: marca do XML recusada")

// passoDoContador é onde o contadorDeAtributos está, no pedaço que o decodificador lê.
type passoDoContador int

const (
	comecoDoPedaco         passoDoContador = iota // o primeiro byte do pedaço
	depoisDoMenor                                 // o byte depois do '<'
	foraDaMarca                                   // o resto de um pedaço que não é uma marca de começo
	noNomeDoElemento                              // o nome da marca de começo
	entreAtributos                                // espaços, o '/', o '>' ou o nome de um atributo
	depoisDaBarra                                 // só o '>' pode vir
	noNomeDoAtributo                              // o nome de um atributo
	depoisDoNomeDoAtributo                        // espaços: o '=' ou o que vem depois de um atributo sem valor
	antesDoValor                                  // depois do '=': espaços, a aspa ou o valor sem aspas
	noValorSemAspas                               // o valor sem aspas
	noValorEntreAspas                             // o valor entre aspas, até a mesma aspa
	recusando                                     // o decodificador já falha no byte que levou
)

// contadorDeAtributos fica entre os bytes de uma parte do .xlsx e o xml.Decoder, e conta os atributos de cada marca
// de começo enquanto o decodificador lê, como o XmlReader do PC, que recusa o 257º atributo ainda lendo a marca. O
// encoding/xml monta todos os atributos de uma marca (um xml.Attr de 48 bytes cada) antes de entregá-la, e uma marca
// com milhões de atributos sem valor (" a", 2 bytes cada) encheria a memória antes de qualquer conta. O contador
// recusa o primeiro byte do 257º atributo, e o decodificador para sem montá-lo.
//
// Cada RawToken lê um pedaço só (uma marca, um texto, um comentário...), e o contador recomeça a cada um
// (novoPedaco). O único byte lido antes da hora é o '<' que termina um texto: ele é do pedaço seguinte, que então
// começa depois dele. Numa marca de começo, o contador segue o laço dos atributos do decodificador no modo não
// estrito: o nome, os espaços, e o '=' com o valor entre aspas ou sem aspas, ou nenhum valor. Os outros pedaços (o
// fim de um elemento, o texto, o comentário, o <?...?>, o CDATA, o <!DOCTYPE>) passam sem conta. Depois de um byte
// em que o decodificador falha, o contador recusa o que vier: se o decodificador pedir mais, a conta perdeu o passo,
// e a leitura para.
type contadorDeAtributos struct {
	dados     []byte
	pos       int
	passo     passoDoContador
	atributos int  // os atributos da marca de começo deste pedaço
	aspa      byte // a aspa do valor (noValorEntreAspas)
	ultimo    byte // o último byte que o decodificador levou
}

// novoPedaco avisa que o decodificador vai ler um pedaço novo.
func (c *contadorDeAtributos) novoPedaco() {
	switch {
	case c.passo == recusando:
	case c.ultimo == '<':
		c.passo = depoisDoMenor // o '<' que terminou o texto é deste pedaço
	default:
		c.passo = comecoDoPedaco
	}
}

// ReadByte entrega o próximo byte ao decodificador, ou o errMarcaRecusada no lugar dele.
func (c *contadorDeAtributos) ReadByte() (byte, error) {
	if c.pos >= len(c.dados) {
		return 0, io.EOF
	}
	b := c.dados[c.pos]
	if !c.aceita(b) {
		return 0, errMarcaRecusada
	}
	c.pos++
	c.ultimo = b
	return b, nil
}

// Read existe porque o xml.NewDecoder pede um io.Reader; o decodificador lê pelo ReadByte.
func (c *contadorDeAtributos) Read(p []byte) (int, error) {
	for i := range p {
		b, err := c.ReadByte()
		if err != nil {
			return i, err
		}
		p[i] = b
	}
	return len(p), nil
}

// aceita olha o byte que o decodificador pede: falso no primeiro byte do 257º atributo da marca, e em todo byte
// depois de um em que o decodificador falha.
func (c *contadorDeAtributos) aceita(b byte) bool {
	for {
		switch c.passo {
		case comecoDoPedaco:
			if b == '<' {
				c.passo = depoisDoMenor
			} else {
				c.passo = foraDaMarca // um texto, até o '<' do pedaço seguinte
			}
			return true
		case depoisDoMenor:
			switch {
			case b == '/' || b == '?' || b == '!':
				c.passo = foraDaMarca // o fim de um elemento, o <?...?>, o comentário, o CDATA ou o <!DOCTYPE>
			case ehByteDeNomeXML(b):
				c.passo, c.atributos = noNomeDoElemento, 0
			default:
				c.passo = recusando
			}
			return true
		case foraDaMarca:
			return true
		case noNomeDoElemento:
			if ehByteDeNomeXML(b) {
				return true
			}
			c.passo = entreAtributos // o byte já é o que vem depois do nome
		case entreAtributos:
			switch {
			case ehEspacoXML(b):
			case b == '/':
				c.passo = depoisDaBarra
			case b == '>':
				c.passo = foraDaMarca
			case ehByteDeNomeXML(b):
				if c.atributos == maxAtributosXML {
					c.passo = recusando
					return false
				}
				c.atributos++
				c.passo = noNomeDoAtributo
			default:
				c.passo = recusando
			}
			return true
		case depoisDaBarra:
			if b == '>' {
				c.passo = foraDaMarca
			} else {
				c.passo = recusando
			}
			return true
		case noNomeDoAtributo:
			switch {
			case ehByteDeNomeXML(b):
				return true
			case ehEspacoXML(b):
				c.passo = depoisDoNomeDoAtributo
				return true
			case b == '=':
				c.passo = antesDoValor
				return true
			}
			c.passo = entreAtributos // um atributo sem valor: o byte já é o que vem depois dele
		case depoisDoNomeDoAtributo:
			switch {
			case ehEspacoXML(b):
				return true
			case b == '=':
				c.passo = antesDoValor
				return true
			}
			c.passo = entreAtributos // um atributo sem valor
		case antesDoValor:
			switch {
			case ehEspacoXML(b):
				return true
			case b == '"' || b == '\'':
				c.passo, c.aspa = noValorEntreAspas, b
				return true
			}
			c.passo = noValorSemAspas
		case noValorSemAspas:
			if ehByteDeValorSemAspas(b) {
				return true
			}
			c.passo = entreAtributos // o byte já é o que vem depois do valor
		case noValorEntreAspas:
			switch b {
			case c.aspa:
				c.passo = entreAtributos
			case '<':
				c.passo = recusando
			}
			return true
		default: // recusando
			return false
		}
	}
}

// ehEspacoXML: os espaços que o decodificador pula numa marca.
func ehEspacoXML(b byte) bool { return b == ' ' || b == '\t' || b == '\r' || b == '\n' }

// ehByteDeNomeXML: os bytes que o decodificador lê como nome (os do ASCII de um nome, e todo byte de 0x80 em diante;
// ele confere o nome depois).
func ehByteDeNomeXML(b byte) bool {
	return b >= 0x80 || b >= 'a' && b <= 'z' || b >= 'A' && b <= 'Z' || ehDigito(b) || b == '_' || b == ':' ||
		b == '.' || b == '-'
}

// ehByteDeValorSemAspas: os bytes do valor sem aspas, que o modo não estrito aceita.
func ehByteDeValorSemAspas(b byte) bool {
	return b >= 'a' && b <= 'z' || b >= 'A' && b <= 'Z' || ehDigito(b) || b == '_' || b == ':' || b == '-'
}

// ---------------------------------------------------------------- XLSX (spec 6.1)

// textoDoNumero porta o NumberText do PC: o número de uma célula como texto. O inteiro sai sem a notação científica e
// sem ".0" ("1.1999998888E10" vira "11999998888", "2002.0" vira "2002"); o que não é inteiro, ou não é número, sai
// como está no <v>.
func textoDoNumero(valor string) string {
	i := 0
	negativo := len(valor) > 0 && valor[0] == '-'
	if len(valor) > 0 && (valor[0] == '-' || valor[0] == '+') {
		i++
	}
	var digitos []byte // os dígitos, sem o ponto
	inteiros := 0      // quantos vêm antes do ponto
	for ; i < len(valor) && ehDigito(valor[i]); i++ {
		digitos = append(digitos, valor[i])
		inteiros++
	}
	if i < len(valor) && valor[i] == '.' {
		for i++; i < len(valor) && ehDigito(valor[i]); i++ {
			digitos = append(digitos, valor[i])
		}
	}
	if len(digitos) == 0 {
		return valor
	}
	expoente := 0
	if i < len(valor) && (valor[i] == 'e' || valor[i] == 'E') {
		expoenteNegativo := i+1 < len(valor) && valor[i+1] == '-'
		if i+1 < len(valor) && (valor[i+1] == '-' || valor[i+1] == '+') {
			i++
		}
		i++
		if i == len(valor) {
			return valor
		}
		for ; i < len(valor) && ehDigito(valor[i]); i++ {
			expoente = expoente*10 + int(valor[i]-'0')
			if expoente > 1000 {
				return valor // longe demais para ser um telefone
			}
		}
		if expoenteNegativo {
			expoente = -expoente
		}
	}
	if i != len(valor) {
		return valor
	}
	// O ponto fica depois de 'ponto' dígitos: é inteiro se depois dele só há zeros.
	ponto := max(inteiros+expoente, 0)
	if ponto < len(digitos) && len(bytes.TrimLeft(digitos[ponto:], "0")) > 0 {
		return valor
	}
	inteiro := string(digitos[:min(ponto, len(digitos))]) + strings.Repeat("0", max(ponto-len(digitos), 0))
	inteiro = strings.TrimLeft(inteiro, "0")
	if inteiro == "" {
		return "0"
	}
	if negativo {
		return "-" + inteiro
	}
	return inteiro
}

// colunaDaReferencia porta o ColumnOf do PC: a coluna da referência da célula (r="C5" dá 2). Sem a referência, ou com
// mais de 3 letras, a coluna seguinte à da célula anterior.
func colunaDaReferencia(referencia string, seguinte int) int {
	coluna, letras := 0, 0
	for i := 0; i < len(referencia); i++ {
		c := referencia[i]
		if c >= 'a' && c <= 'z' {
			c = c - 'a' + 'A'
		}
		if c < 'A' || c > 'Z' {
			break
		}
		letras++
		if letras > 3 {
			return seguinte
		}
		coluna = coluna*26 + int(c-'A'+1)
	}
	if letras == 0 {
		return seguinte
	}
	return coluna - 1
}

// textosCompartilhados porta o SharedStrings do PC: o texto compartilhado, todo num texto só (um .xlsx pode ter
// milhões de <si>). O item i termina em fins[i] e começa onde o anterior termina.
type textosCompartilhados struct {
	texto string
	fins  []int
}

// lerTextosCompartilhados porta o ReadSharedStrings do PC: cada <si>, com os <t> dele juntos (o texto com formatação
// vem em pedaços, um <r> por pedaço). O texto fonético (<rPh>) não é parte do texto, como no Excel.
func lerTextosCompartilhados(dados []byte) (textosCompartilhados, ErroDaPlanilha) {
	var texto strings.Builder
	var fins []int
	noItem, noTexto := false, false
	fonetico := 0
	leitor := novoLeitorXML(dados)
	for {
		evento, ok := leitor.proximo()
		if !ok {
			return textosCompartilhados{}, PlanilhaIlegivel
		}
		if evento == xmlAcabou {
			return textosCompartilhados{texto.String(), fins}, PlanilhaBoa
		}
		if evento == xmlTexto {
			if noItem && noTexto && fonetico == 0 {
				texto.Write(leitor.texto)
			}
			continue
		}
		comeco := evento == xmlComeco
		switch {
		case leitor.nome == "si":
			if !comeco {
				fins = append(fins, texto.Len())
			}
			noItem = comeco
		case noItem && leitor.nome == "rPh":
			if comeco {
				fonetico++
			} else {
				fonetico--
			}
		case noItem && leitor.nome == "t":
			noTexto = comeco
		}
	}
}

// valorDaCelula porta o CellValue do PC: o texto da célula pelo tipo (t). O texto compartilhado (s, o índice no <v>;
// fora da lista, vazio), o texto na célula (inlineStr), o número (sem t, ou n); dos outros (str, o texto de uma
// fórmula; b; e; d) o <v> como está.
func valorDaCelula(tipo, valor, textoNaCelula string, compartilhados *textosCompartilhados) string {
	switch {
	case tipo == "inlineStr":
		return textoNaCelula
	case tipo == "" || tipo == "n":
		return textoDoNumero(valor)
	case tipo != "s":
		return valor
	case valor == "" || len(valor) > 9:
		return ""
	}
	indice := 0
	for i := 0; i < len(valor); i++ {
		if !ehDigito(valor[i]) {
			return ""
		}
		indice = indice*10 + int(valor[i]-'0')
	}
	if indice >= len(compartilhados.fins) {
		return ""
	}
	comeco := 0
	if indice > 0 {
		comeco = compartilhados.fins[indice-1]
	}
	return compartilhados.texto[comeco:compartilhados.fins[indice]]
}

// lerLinhasDaAba porta o ReadSheetRows do PC: cada <row> é uma linha, e cada <c> fica na coluna da referência dela. Da
// fórmula vale o valor guardado (<v>): o <f> não é lido. O texto na célula (<is>) são os <t> dele juntos, sem o texto
// fonético. O texto das células da aba, somado (cada uso de um texto compartilhado conta de novo), vai até maxParte:
// um texto compartilhado grande, usado em muitas células, faria de um .xlsx pequeno um que enche a memória
// (PlanilhaGrande).
func lerLinhasDaAba(dados []byte, compartilhados *textosCompartilhados, linhas *contatosDasLinhas) ErroDaPlanilha {
	var linha []celula
	naLinha, naCelula, noValor, noInline, noTexto := false, false, false, false, false
	fonetico := 0
	coluna := 0
	seguinte := 0 // a coluna da célula sem referência
	orcamento := maxParte
	var tipo string
	var valor, textoNaCelula []byte
	leitor := novoLeitorXML(dados)
	for {
		evento, ok := leitor.proximo()
		if !ok {
			return PlanilhaIlegivel
		}
		if evento == xmlAcabou {
			return PlanilhaBoa
		}
		if evento == xmlTexto {
			if noValor {
				valor = append(valor, leitor.texto...)
			}
			if noTexto && fonetico == 0 {
				textoNaCelula = append(textoNaCelula, leitor.texto...)
			}
			continue
		}
		comeco := evento == xmlComeco
		switch nome := leitor.nome; {
		case nome == "row":
			if !comeco {
				// As células fora de ordem (um .xlsx que não veio do Excel) vão para a ordem das colunas.
				if !slices.IsSortedFunc(linha, porColuna) {
					slices.SortStableFunc(linha, porColuna)
				}
				if erro := linhas.adicionar(linha); erro != PlanilhaBoa {
					return erro
				}
			}
			linha = linha[:0]
			seguinte = 0
			naLinha = comeco
		case naLinha && nome == "c":
			if comeco {
				coluna = colunaDaReferencia(leitor.atributo("r"), seguinte)
				tipo = leitor.atributo("t")
				valor = valor[:0]
				textoNaCelula = textoNaCelula[:0]
			} else if coluna < maxColunas {
				texto := valorDaCelula(tipo, string(valor), string(textoNaCelula), compartilhados)
				if len(texto) > orcamento {
					return PlanilhaGrande
				}
				orcamento -= len(texto)
				if texto != "" {
					linha = append(linha, celula{coluna, texto})
				}
			}
			if !comeco {
				seguinte = coluna + 1
			}
			naCelula = comeco
		case naCelula && nome == "v":
			noValor = comeco
		case naCelula && nome == "is":
			noInline = comeco
		case noInline && nome == "rPh":
			if comeco {
				fonetico++
			} else {
				fonetico--
			}
		case noInline && nome == "t":
			noTexto = comeco
		}
	}
}

// caminhoDaParte porta o PartPath do PC: o caminho da parte no zip, pelo Target do xl/_rels/workbook.xml.rels:
// relativo a xl/, ou desde a raiz com '/' na frente.
func caminhoDaParte(alvo string) string {
	if strings.HasPrefix(alvo, "/") {
		return alvo[1:]
	}
	return "xl/" + alvo
}

// idDaPrimeiraAba porta o FirstSheetId do PC: o r:id da primeira aba, na ordem do xl/workbook.xml (mesmo escondida).
func idDaPrimeiraAba(dados []byte) (string, ErroDaPlanilha) {
	nasAbas := false
	leitor := novoLeitorXML(dados)
	for {
		evento, ok := leitor.proximo()
		if !ok || evento == xmlAcabou {
			return "", PlanilhaIlegivel
		}
		if evento == xmlTexto {
			continue
		}
		if leitor.nome == "sheets" {
			nasAbas = evento == xmlComeco
		} else if nasAbas && evento == xmlComeco && leitor.nome == "sheet" {
			id := leitor.atributo("id")
			if id == "" {
				return "", PlanilhaIlegivel
			}
			return id, PlanilhaBoa
		}
	}
}

// partesDaPasta porta o WorkbookParts do PC: onde estão a aba e o texto compartilhado no zip.
type partesDaPasta struct {
	aba            string
	compartilhados string
}

// lerRelacoesDaPasta porta o ReadWorkbookRels do PC: a aba (pelo r:id dela) e o texto compartilhado (pelo tipo), no
// xl/_rels/workbook.xml.rels. Sem o texto compartilhado nele, o lugar de sempre.
func lerRelacoesDaPasta(dados []byte, idDaAba string) (partesDaPasta, ErroDaPlanilha) {
	partes := partesDaPasta{compartilhados: "xl/sharedStrings.xml"}
	leitor := novoLeitorXML(dados)
	for {
		evento, ok := leitor.proximo()
		if !ok {
			return partesDaPasta{}, PlanilhaIlegivel
		}
		if evento == xmlAcabou {
			return partes, PlanilhaBoa
		}
		if evento != xmlComeco || leitor.nome != "Relationship" || leitor.atributo("TargetMode") == "External" {
			continue
		}
		if leitor.atributo("Id") == idDaAba {
			partes.aba = caminhoDaParte(leitor.atributo("Target"))
		} else if strings.HasSuffix(leitor.atributo("Type"), "/sharedStrings") {
			partes.compartilhados = caminhoDaParte(leitor.atributo("Target"))
		}
	}
}

// parteDoZip porta o Part do ZipReader do PC: a parte descompactada; achou é falso se o zip não a tem. O nome se
// compara sem a caixa (só a do ASCII), como no miniz. O tamanho descompactado é conferido antes: acima de maxParte,
// PlanilhaGrande. PlanilhaIlegivel se é uma pasta ou se não descompacta: a leitura vai até o tamanho que o zip
// declara, e o CRC é conferido.
func parteDoZip(pacote *zip.Reader, nome string) (dados []byte, achou bool, erro ErroDaPlanilha) {
	procurado := minusculaASCII(nome)
	i := slices.IndexFunc(pacote.File, func(arquivo *zip.File) bool {
		return minusculaASCII(arquivo.Name) == procurado
	})
	if i < 0 {
		return nil, false, PlanilhaBoa
	}
	arquivo := pacote.File[i]
	if arquivo.Mode().IsDir() {
		return nil, true, PlanilhaIlegivel
	}
	if arquivo.UncompressedSize64 > maxParte {
		return nil, true, PlanilhaGrande
	}
	leitor, err := arquivo.Open()
	if err != nil {
		return nil, true, PlanilhaIlegivel
	}
	defer leitor.Close()
	dados = make([]byte, arquivo.UncompressedSize64)
	if _, err := io.ReadFull(leitor, dados); err != nil {
		return nil, true, PlanilhaIlegivel
	}
	// Depois do tamanho declarado, só o fim: é nele que o archive/zip confere o CRC.
	if resto, err := io.Copy(io.Discard, leitor); resto != 0 || err != nil {
		return nil, true, PlanilhaIlegivel
	}
	return dados, true, PlanilhaBoa
}

// lerXLSX porta o ReadXlsx do PC.
func lerXLSX(dados []byte, linhas *contatosDasLinhas) ErroDaPlanilha {
	pacote, err := zip.NewReader(bytes.NewReader(dados), int64(len(dados)))
	if err != nil {
		return PlanilhaIlegivel
	}
	pasta, temPasta, erro := parteDoZip(pacote, "xl/workbook.xml")
	if erro != PlanilhaBoa {
		return erro
	}
	relacoes, temRelacoes, erro := parteDoZip(pacote, "xl/_rels/workbook.xml.rels")
	if erro != PlanilhaBoa {
		return erro
	}
	if !temPasta || !temRelacoes {
		return PlanilhaIlegivel
	}
	idDaAba, erro := idDaPrimeiraAba(pasta)
	if erro != PlanilhaBoa {
		return erro
	}
	partes, erro := lerRelacoesDaPasta(relacoes, idDaAba)
	if erro != PlanilhaBoa {
		return erro
	}
	if partes.aba == "" {
		return PlanilhaIlegivel
	}
	var compartilhados textosCompartilhados
	xmlDosCompartilhados, temCompartilhados, erro := parteDoZip(pacote, partes.compartilhados)
	if erro != PlanilhaBoa {
		return erro
	}
	if temCompartilhados {
		if compartilhados, erro = lerTextosCompartilhados(xmlDosCompartilhados); erro != PlanilhaBoa {
			return erro
		}
	}
	aba, temAba, erro := parteDoZip(pacote, partes.aba)
	if erro != PlanilhaBoa {
		return erro
	}
	if !temAba {
		return PlanilhaIlegivel
	}
	return lerLinhasDaAba(aba, &compartilhados, linhas)
}
