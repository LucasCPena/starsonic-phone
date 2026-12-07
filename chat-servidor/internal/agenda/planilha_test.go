package agenda

import (
	"archive/zip"
	"bytes"
	"compress/flate"
	"encoding/xml"
	"io"
	"reflect"
	"runtime"
	"slices"
	"strconv"
	"strings"
	"testing"
	"time"
)

// Testes da leitura da planilha de contatos, portados de tests/desktop/test_planilha.cpp (os casos da leitura; os do
// exportar ficam no PC), com os mesmos bytes e as mesmas expectativas. Os textos que lá eram std::wstring aqui são
// UTF-8. Os .xlsx são montados aqui, na memória, com o archive/zip, só com as partes que a leitura usa
// ([Content_Types].xml, xl/workbook.xml, xl/_rels/workbook.xml.rels, as abas e o sharedStrings); o "gravado pelo
// Excel" tem também as partes e os atributos que o Excel em português grava.

// textosDosContatos porta o Contacts do PC: os contatos, um por texto, "nome|numero|obs".
func textosDosContatos(contatos []Contato) []string {
	textos := []string{}
	for _, contato := range contatos {
		textos = append(textos, contato.Nome+"|"+contato.Numero+"|"+contato.Obs)
	}
	return textos
}

// resumo é o começo dos bytes da planilha, para a mensagem do teste que falha.
func resumo(dados string) string {
	if len(dados) > 100 {
		return strconv.Quote(dados[:100]) + "..."
	}
	return strconv.Quote(dados)
}

// conferirContatos confere que a planilha é lida sem erro, com estes contatos, nesta ordem.
func conferirContatos(t *testing.T, dados string, queria ...string) {
	t.Helper()
	contatos, erro := LerPlanilha([]byte(dados))
	if lidos := textosDosContatos(contatos); erro != PlanilhaBoa || !slices.Equal(lidos, queria) {
		t.Errorf("LerPlanilha(%s) = %q, erro %d; queria %q, sem erro", resumo(dados), lidos, erro, queria)
	}
}

// conferirErro confere que a planilha dá o erro, sem nenhum contato.
func conferirErro(t *testing.T, dados string, queria ErroDaPlanilha) {
	t.Helper()
	contatos, erro := LerPlanilha([]byte(dados))
	if erro != queria || len(contatos) != 0 {
		t.Errorf("LerPlanilha(%s) = %q, erro %d; queria o erro %d, sem contatos", resumo(dados),
			textosDosContatos(contatos), erro, queria)
	}
}

// parte é uma parte do .xlsx: o nome no zip e o conteúdo.
type parte struct {
	nome     string
	conteudo string
}

// zipar porta o Zip do PC: o zip na memória, com as partes na ordem dada, no nível de compressão padrão.
func zipar(t *testing.T, partes []parte) string {
	t.Helper()
	return ziparNoNivel(t, partes, flate.DefaultCompression)
}

// ziparNoNivel é o zipar num nível de compressão do compress/flate (o level do Zip do PC).
func ziparNoNivel(t *testing.T, partes []parte, nivel int) string {
	t.Helper()
	var saida bytes.Buffer
	escritor := zip.NewWriter(&saida)
	escritor.RegisterCompressor(zip.Deflate, func(destino io.Writer) (io.WriteCloser, error) {
		return flate.NewWriter(destino, nivel)
	})
	for _, p := range partes {
		arquivo, err := escritor.Create(p.nome)
		if err != nil {
			t.Fatal(err)
		}
		if _, err := io.WriteString(arquivo, p.conteudo); err != nil {
			t.Fatal(err)
		}
	}
	if err := escritor.Close(); err != nil {
		t.Fatal(err)
	}
	return saida.String()
}

const (
	declaracaoXML     = `<?xml version="1.0" encoding="UTF-8" standalone="yes"?>` + "\r\n"
	espacoPrincipal   = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
	espacoDasRelacoes = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
	relacoesDoPacote  = "http://schemas.openxmlformats.org/package/2006/relationships"
	tiposDeRelacao    = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/"
	tiposDeConteudo   = "application/vnd.openxmlformats-officedocument.spreadsheetml."
)

// abaDeTeste é uma aba do .xlsx de teste: o nome na pasta, o arquivo em xl/worksheets/ e o conteúdo do <sheetData>.
type abaDeTeste struct {
	nome      string
	arquivo   string
	linhas    string
	escondida bool
}

// partesDoXLSX porta o XlsxParts do PC: as partes do .xlsx mínimo, com as abas na ordem da pasta (rId1, rId2... na
// mesma ordem) e, com itens, o xl/sharedStrings.xml com esses <si>.
func partesDoXLSX(abas []abaDeTeste, itens string) []parte {
	tipos := declaracaoXML + `<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">` +
		`<Default Extension="xml" ContentType="application/xml"/>` +
		`<Override PartName="/xl/workbook.xml" ContentType="` + tiposDeConteudo + `sheet.main+xml"/>`
	pasta := declaracaoXML + `<workbook xmlns="` + espacoPrincipal + `" xmlns:r="` + espacoDasRelacoes +
		`"><sheets>`
	relacoes := declaracaoXML + `<Relationships xmlns="` + relacoesDoPacote + `">`
	var partesDasAbas []parte
	for i, aba := range abas {
		id := "rId" + strconv.Itoa(i+1)
		tipos += `<Override PartName="/xl/worksheets/` + aba.arquivo + `" ContentType="` + tiposDeConteudo +
			`worksheet+xml"/>`
		escondida := ""
		if aba.escondida {
			escondida = ` state="hidden"`
		}
		pasta += `<sheet name="` + aba.nome + `" sheetId="` + strconv.Itoa(i+1) + `"` + escondida + ` r:id="` + id +
			`"/>`
		relacoes += `<Relationship Id="` + id + `" Type="` + tiposDeRelacao + `worksheet" Target="worksheets/` +
			aba.arquivo + `"/>`
		partesDasAbas = append(partesDasAbas, parte{"xl/worksheets/" + aba.arquivo, declaracaoXML +
			`<worksheet xmlns="` + espacoPrincipal + `"><sheetData>` + aba.linhas + `</sheetData></worksheet>`})
	}
	if itens != "" {
		tipos += `<Override PartName="/xl/sharedStrings.xml" ContentType="` + tiposDeConteudo +
			`sharedStrings+xml"/>`
		relacoes += `<Relationship Id="rId` + strconv.Itoa(len(abas)+1) + `" Type="` + tiposDeRelacao +
			`sharedStrings" Target="sharedStrings.xml"/>`
	}
	partes := []parte{
		{"[Content_Types].xml", tipos + "</Types>"},
		{"xl/workbook.xml", pasta + "</sheets></workbook>"},
		{"xl/_rels/workbook.xml.rels", relacoes + "</Relationships>"},
	}
	partes = append(partes, partesDasAbas...)
	if itens != "" {
		partes = append(partes, parte{"xl/sharedStrings.xml",
			declaracaoXML + `<sst xmlns="` + espacoPrincipal + `">` + itens + `</sst>`})
	}
	return partes
}

// xlsx porta o Xlsx do PC: o .xlsx de uma aba só, "Contatos" (xl/worksheets/sheet1.xml), com os <si> dos itens.
func xlsx(t *testing.T, linhas, itens string) string {
	t.Helper()
	return zipar(t, partesDoXLSX([]abaDeTeste{{"Contatos", "sheet1.xml", linhas, false}}, itens))
}

// comParte porta o WithPart do PC: as partes com o conteúdo de uma trocado (as partes dadas não mudam).
func comParte(partes []parte, nome, conteudo string) []parte {
	novas := slices.Clone(partes)
	for i := range novas {
		if novas[i].nome == nome {
			novas[i].conteudo = conteudo
			break
		}
	}
	return novas
}

// semParte porta o WithPart do PC com nullptr: as partes sem uma (as partes dadas não mudam).
func semParte(partes []parte, nome string) []parte {
	novas := slices.Clone(partes)
	if i := slices.IndexFunc(novas, func(p parte) bool { return p.nome == nome }); i >= 0 {
		novas = slices.Delete(novas, i, i+1)
	}
	return novas
}

// O cabeçalho do CSV que o MicroSIP exporta (microsip/Service/ContactsService.cpp:91-107, ExportContactsCSV). Ele
// grava em UTF-8 com o BOM, separado por vírgula, com CRLF (lib/CSVFile.cpp e lib/StdioFileEx.cpp).
const cabecalhoDoMicroSIP = "Name,Number,First Name,Last Name,Phone Number,Mobile Number,E-mail Address,Address," +
	"City,State,Postal Code,Comment,Id,Info,Presence,Directory,Starred\r\n"

// O começo de cada aba do Excel 365 (os prefixos x14ac, xr, xr2 e xr3 aparecem nas linhas).
const abaDoExcel = `<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" ` +
	`xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" ` +
	`xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006" mc:Ignorable="x14ac xr xr2 xr3" ` +
	`xmlns:x14ac="http://schemas.microsoft.com/office/spreadsheetml/2009/9/ac" ` +
	`xmlns:xr="http://schemas.microsoft.com/office/spreadsheetml/2014/revision" ` +
	`xmlns:xr2="http://schemas.microsoft.com/office/spreadsheetml/2015/revision2" ` +
	`xmlns:xr3="http://schemas.microsoft.com/office/spreadsheetml/2016/revision3" ` +
	`xr:uid="{00000000-0001-0000-0000-000000000000}">`

const margensDoExcel = `<pageMargins left="0.511811024" right="0.511811024" top="0.78740157499999996" ` +
	`bottom="0.78740157499999996" header="0.31496062000000002" footer="0.31496062000000002"/>`

// pastaDoExcel porta o ExcelWorkbook do PC: um .xlsx como o Excel em português grava. A primeira aba ("Contatos")
// escondida e no sheet2.xml, a segunda ("Planilha1") à vista; estilos (s="..."), texto com formatação em pedaços,
// número com zero na frente guardado como texto, fórmulas com o valor guardado, uma célula só com estilo, e as partes
// que a leitura não usa.
func pastaDoExcel(t *testing.T) string {
	t.Helper()
	trecho := `<rPr><sz val="11"/><color theme="1"/><rFont val="Calibri"/><family val="2"/>` +
		`<scheme val="minor"/></rPr>`
	return zipar(t, []parte{
		{"[Content_Types].xml", declaracaoXML +
			`<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">` +
			`<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>` +
			`<Default Extension="xml" ContentType="application/xml"/>` +
			`<Override PartName="/xl/workbook.xml" ContentType="` + tiposDeConteudo + `sheet.main+xml"/>` +
			`<Override PartName="/xl/worksheets/sheet1.xml" ContentType="` + tiposDeConteudo + `worksheet+xml"/>` +
			`<Override PartName="/xl/worksheets/sheet2.xml" ContentType="` + tiposDeConteudo + `worksheet+xml"/>` +
			`<Override PartName="/xl/styles.xml" ContentType="` + tiposDeConteudo + `styles+xml"/>` +
			`<Override PartName="/xl/sharedStrings.xml" ContentType="` + tiposDeConteudo +
			`sharedStrings+xml"/>` +
			`</Types>`},
		{"_rels/.rels", declaracaoXML + `<Relationships xmlns="` + relacoesDoPacote + `">` +
			`<Relationship Id="rId1" Type="` + tiposDeRelacao +
			`officeDocument" Target="xl/workbook.xml"/></Relationships>`},
		{"xl/workbook.xml", declaracaoXML +
			`<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" ` +
			`xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" ` +
			`xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006" ` +
			`mc:Ignorable="x15 xr xr6 xr10 xr2" ` +
			`xmlns:x15="http://schemas.microsoft.com/office/spreadsheetml/2010/11/main" ` +
			`xmlns:xr="http://schemas.microsoft.com/office/spreadsheetml/2014/revision" ` +
			`xmlns:xr6="http://schemas.microsoft.com/office/spreadsheetml/2016/revision6" ` +
			`xmlns:xr10="http://schemas.microsoft.com/office/spreadsheetml/2016/revision10" ` +
			`xmlns:xr2="http://schemas.microsoft.com/office/spreadsheetml/2015/revision2">` +
			`<fileVersion appName="xl" lastEdited="7" lowestEdited="7" rupBuild="28526"/>` +
			`<workbookPr defaultThemeVersion="166925"/>` +
			`<xr:revisionPtr revIDLastSave="0" documentId="8_{00000000-0000-0000-0000-000000000000}" ` +
			`xr6:coauthVersionLast="47" xr6:coauthVersionMax="47" ` +
			`xr10:uidLastSave="{00000000-0000-0000-0000-000000000000}"/>` +
			`<bookViews><workbookView xWindow="-120" yWindow="-120" windowWidth="29040" windowHeight="15840" ` +
			`activeTab="1" xr2:uid="{00000000-000D-0000-FFFF-FFFF00000000}"/></bookViews>` +
			`<sheets><sheet name="Contatos" sheetId="2" state="hidden" r:id="rId2"/>` +
			`<sheet name="Planilha1" sheetId="1" r:id="rId1"/></sheets>` +
			`<calcPr calcId="191029"/>` +
			`<extLst><ext uri="{140A7094-0E35-4892-8432-C4D2E57EDEB5}" ` +
			`xmlns:x15="http://schemas.microsoft.com/office/spreadsheetml/2010/11/main">` +
			`<x15:workbookPr chartTrackingRefBase="1"/></ext></extLst></workbook>`},
		{"xl/_rels/workbook.xml.rels", declaracaoXML + `<Relationships xmlns="` + relacoesDoPacote + `">` +
			`<Relationship Id="rId3" Type="` + tiposDeRelacao + `styles" Target="styles.xml"/>` +
			`<Relationship Id="rId1" Type="` + tiposDeRelacao + `worksheet" Target="worksheets/sheet1.xml"/>` +
			`<Relationship Id="rId2" Type="` + tiposDeRelacao + `worksheet" Target="worksheets/sheet2.xml"/>` +
			`<Relationship Id="rId4" Type="` + tiposDeRelacao +
			`sharedStrings" Target="sharedStrings.xml"/></Relationships>`},
		// A aba à vista: não é a primeira da pasta, fica de fora.
		{"xl/worksheets/sheet1.xml", declaracaoXML + abaDoExcel +
			`<dimension ref="A1:B2"/><sheetViews><sheetView tabSelected="1" workbookViewId="0"/></sheetViews>` +
			`<sheetFormatPr defaultRowHeight="15" x14ac:dyDescent="0.25"/><sheetData>` +
			`<row r="1" spans="1:2" x14ac:dyDescent="0.25"><c r="A1" t="s"><v>0</v></c>` +
			`<c r="B1" t="s"><v>1</v></c></row>` +
			`<row r="2" spans="1:2" x14ac:dyDescent="0.25"><c r="A2" t="s"><v>10</v></c>` +
			`<c r="B2"><v>3001</v></c></row>` +
			`</sheetData>` + margensDoExcel + `</worksheet>`},
		// A aba "Contatos", escondida.
		{"xl/worksheets/sheet2.xml", declaracaoXML + abaDoExcel +
			`<dimension ref="A1:C6"/><sheetViews><sheetView workbookViewId="0">` +
			`<selection activeCell="B3" sqref="B3"/></sheetView></sheetViews>` +
			`<sheetFormatPr defaultRowHeight="15" x14ac:dyDescent="0.25"/>` +
			`<cols><col min="1" max="1" width="22.7109375" customWidth="1"/>` +
			`<col min="2" max="2" width="16.140625" bestFit="1" customWidth="1"/></cols><sheetData>` +
			`<row r="1" spans="1:3" x14ac:dyDescent="0.25"><c r="A1" s="1" t="s"><v>0</v></c>` +
			`<c r="B1" s="1" t="s"><v>1</v></c><c r="C1" s="1" t="s"><v>2</v></c></row>` +
			`<row r="2" spans="1:3" x14ac:dyDescent="0.25"><c r="A2" t="s"><v>3</v></c>` +
			`<c r="B2" s="2" t="s"><v>4</v></c><c r="C2" t="s"><v>5</v></c></row>` +
			`<row r="3" spans="1:3" x14ac:dyDescent="0.25"><c r="A3" t="s"><v>6</v></c>` +
			`<c r="B3" t="str"><f>CONCATENATE("11","988887777")</f><v>11988887777</v></c>` +
			`<c r="C3" s="1"/></row>` +
			`<row r="4" spans="1:3" x14ac:dyDescent="0.25"><c r="A4" t="s"><v>7</v></c>` +
			`<c r="B4" s="3"><f>2000+4</f><v>2004</v></c></row>` +
			`<row r="5" spans="1:3" x14ac:dyDescent="0.25"><c r="A5" t="s"><v>8</v></c>` +
			`<c r="B5" s="3"><v>5511999998888</v></c><c r="C5" t="s"><v>9</v></c></row>` +
			`<row r="6" spans="1:3" s="1" customFormat="1" x14ac:dyDescent="0.25"><c r="A6" s="1"/></row>` +
			`</sheetData>` + margensDoExcel + `</worksheet>`},
		{"xl/styles.xml", declaracaoXML + `<styleSheet xmlns="` + espacoPrincipal + `">` +
			`<fonts count="2"><font><sz val="11"/><name val="Calibri"/></font>` +
			`<font><b/><sz val="11"/><name val="Calibri"/></font></fonts>` +
			`<fills count="1"><fill><patternFill patternType="none"/></fill></fills>` +
			`<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>` +
			`<cellXfs count="4"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>` +
			`<xf numFmtId="0" fontId="1" fillId="0" borderId="0" applyFont="1"/>` +
			`<xf numFmtId="49" fontId="0" fillId="0" borderId="0" applyNumberFormat="1"/>` +
			`<xf numFmtId="1" fontId="0" fillId="0" borderId="0" applyNumberFormat="1"/></cellXfs>` +
			`</styleSheet>`},
		{"xl/sharedStrings.xml", declaracaoXML +
			`<sst xmlns="` + espacoPrincipal + `" count="13" uniqueCount="11">` +
			`<si><t>Nome</t></si><si><t>Telefone</t></si><si><t>Observação</t></si>` +
			`<si><r><rPr><b/><sz val="11"/><color theme="1"/><rFont val="Calibri"/><family val="2"/>` +
			`<scheme val="minor"/></rPr><t>Ana</t></r><r>` + trecho +
			`<t xml:space="preserve"> Souza</t></r></si>` +
			`<si><t>011987654321</t></si><si><t>Cliente &amp; parceira</t></si>` +
			`<si><t>João</t></si><si><t>Caio</t></si><si><t>Dora</t></si>` +
			`<si><t>Gerência</t></si><si><t>Outra Pessoa</t></si></sst>`},
	})
}

// ================================================================ CSV

func TestLerPlanilha_CSVComVirgulaLeONomeONumeroEAObs(t *testing.T) {
	conferirContatos(t, "Nome,N\xc3\xbamero,Observa\xc3\xa7\xc3\xa3o\r\nAna Souza,2002,cliente\r\n",
		"Ana Souza|2002|cliente")
}

func TestLerPlanilha_CSVComPontoEVirgulaEmWindows1252LeOsAcentos(t *testing.T) {
	const dados = "Nome;Telefone\r\nJo\xe3o;(11) 5060-3000\r\n"
	conferirContatos(t, dados, "João|(11) 5060-3000|")
	// O número fica como foi escrito (UTF-8).
	if contatos, _ := LerPlanilha([]byte(dados)); len(contatos) != 1 || contatos[0].Numero != "(11) 5060-3000" {
		t.Errorf("o número lido é %q, queria \"(11) 5060-3000\"", textosDosContatos(contatos))
	}
}

func TestLerPlanilha_CSVEmUTF8ComBOMETabsViraContatos(t *testing.T) {
	conferirContatos(t, "\xef\xbb\xbfnome\ttelefone\nCarlos\t11988887777\n", "Carlos|11988887777|")
}

func TestLerPlanilha_CamposEntreAspasGuardamOSeparadorAsAspasEAsQuebras(t *testing.T) {
	conferirContatos(t, "Nome;Numero;Obs\n\"Silva; Ana\";2003;\"diz \"\"oi\"\"\nsegunda linha\"\n",
		"Silva; Ana|2003|diz \"oi\"\nsegunda linha")
	// A aspa no meio do campo é só uma letra.
	conferirContatos(t, "Nome;Numero\nAna \"Bia\" Souza;2004\n", "Ana \"Bia\" Souza|2004|")
}

func TestLerPlanilha_LinhasEmBrancoEColunasVaziasNoFimFicamDeFora(t *testing.T) {
	conferirContatos(t, "Nome;Numero;;\r\n\r\nAna;2002;;\r\n;;;\r\n", "Ana|2002|")
}

func TestLerPlanilha_CSVDoMicroSIPJuntaONomeEOSobrenomeEPegaOCelular(t *testing.T) {
	conferirContatos(t, "\xef\xbb\xbf"+cabecalhoDoMicroSIP+
		",,Ana,Souza,,11977776666,,,,,,obs,,,0,0,0\r\n"+
		"Bruno Lima,2003,,,,,,,,,,,,,0,0,1\r\n"+
		",,,Costa,2004,,,,,,,,,,0,0,0\r\n",
		"Ana Souza|11977776666|obs", "Bruno Lima|2003|", "Costa|2004|")
}

func TestLerPlanilha_CSVSemCabecalhoEhLidoDesdeAPrimeiraLinhaQuandoBEhNumero(t *testing.T) {
	conferirContatos(t, "Ana;2002\nBruno;2003\n", "Ana|2002|", "Bruno|2003|")
	// A coluna C é a observação.
	conferirContatos(t, "Ana;(11) 2002-3000;cliente\nBruno;2003\n", "Ana|(11) 2002-3000|cliente", "Bruno|2003|")
}

func TestLerPlanilha_CSVSemAsColunasESemNumeroNaColunaBEhIlegivel(t *testing.T) {
	conferirErro(t, "Ana;Bruno\nCarla;Davi\n", PlanilhaIlegivel)
	// Um dígito só, ou uma letra junto, não é número.
	conferirErro(t, "Ana;7\nBruno;8\n", PlanilhaIlegivel)
	conferirErro(t, "Ana;Ramal 2002\n", PlanilhaIlegivel)
	// Sem separador, uma coluna só: não há coluna B.
	conferirErro(t, "Nome\nAna\n", PlanilhaIlegivel)
}

func TestLerPlanilha_LinhaSemNomeOuSemNumeroFicaDeFora(t *testing.T) {
	conferirContatos(t, "Nome;Numero\n;2002\nAna;\nBia;---\nCaio;2004\n", "Caio|2004|")
}

func TestLerPlanilha_NomesDasColunasSemAcentoSemCaixaESemEspacosNasPontas(t *testing.T) {
	conferirContatos(t,
		" NOME ;\tTELEFONE\t; Observa\xc3\xa7\xc3\xa3o \n  Ana Souza  ;  (11) 2002-3000 ;  vip  \n",
		"Ana Souza|(11) 2002-3000|vip")

	// Cada nome de coluna da spec (6.2), como ele aparece numa planilha.
	for _, titulo := range []string{"Nome", "NAME", "Contato"} {
		conferirContatos(t, titulo+";Telefone\nAna;2002\n", "Ana|2002|")
	}
	for _, titulo := range []string{"N\xc3\xbamero", "Number", "Telefone", "Fone", "Ramal", "Celular", "Phone",
		"Phone Number", "PRIMARY PHONE", "Mobile", "Mobile Number"} {
		conferirContatos(t, "Nome;"+titulo+"\nAna;2002\n", "Ana|2002|")
	}
	for _, titulo := range []string{"Observa\xc3\xa7\xc3\xa3o", "Obs", "Comment", "Notes", "Setor", "Departamento",
		"Empresa"} {
		conferirContatos(t, "Nome;Telefone;"+titulo+"\nAna;2002;x\n", "Ana|2002|x")
	}
	// O nome e a observação repetidos: vale a coluna mais à esquerda.
	conferirContatos(t, "Nome;Contato;Telefone;Obs;Setor\nAna;Bia;2002;x;y\n", "Ana|2002|x")
}

func TestLerPlanilha_ComVariasColunasDeNumeroValeAPrimeiraComNumeroNaLinha(t *testing.T) {
	conferirContatos(t, "Nome;Telefone;Celular\nAna;;11977776666\nBia;2002;11966665555\nCaio;-;2004\n",
		"Ana|11977776666|", "Bia|2002|", "Caio|2004|")
}

func TestLerPlanilha_SeparadorEhOQueMaisApareceNaPrimeiraLinhaForaDasAspas(t *testing.T) {
	// Fora das aspas, duas vírgulas e nenhum ponto e vírgula.
	conferirContatos(t, "Nome,Telefone,\"Setor; filial; andar\"\nAna,2002,x\n", "Ana|2002|")
	// Empate: o ponto e vírgula ganha da vírgula.
	conferirContatos(t, "Nome;Telefone;a,b,c\nAna;2002;x,y\n", "Ana|2002|")
	// As linhas em branco do começo não contam.
	conferirContatos(t, "\r\n \r\nNome\tTelefone\r\nAna\t2002\r\n", "Ana|2002|")
}

func TestLerPlanilha_LinhasDoCSVTerminamEmCRLFLFOuCREAUltimaSemQuebra(t *testing.T) {
	conferirContatos(t, "Nome;Numero\rAna;2002\rBia;2003", "Ana|2002|", "Bia|2003|")
	conferirContatos(t, "Nome;Numero\r\nAna;2002\nBia;2003\r", "Ana|2002|", "Bia|2003|")
}

func TestLerPlanilha_CSVGravadoPeloExcelEmPortuguesViraContatos(t *testing.T) {
	// O "Salvar como CSV" do Excel em português: Windows-1252 (com o euro, o travessão e as aspas curvas da faixa
	// 0x80-0x9F), ponto e vírgula, CRLF e as colunas vazias no fim.
	conferirContatos(t, "Nome;Telefone;Observa\xe7\xe3o;;\r\n"+
		"Jo\xe3o da Silva;(11) 5060-3000;Ger\xeancia;;\r\n"+
		"Maria Ol\xedvia;11 98888-7777;\"Setor; vendas\";;\r\n"+
		"Z\xe9 \x96 Caf\xe9;2002;\x93VIP\x94 \x80 10;;\r\n"+
		";;;;\r\n",
		"João da Silva|(11) 5060-3000|Gerência", "Maria Olívia|11 98888-7777|Setor; vendas",
		"Zé \u2013 Café|2002|\u201cVIP\u201d € 10")
}

func TestLerPlanilha_CSVTodoEmWindows1252MesmoOndeDoisBytesParecemUTF8(t *testing.T) {
	// O CSV que o Excel grava (Windows-1252, sem o BOM), com o espaço que não quebra (0xA0) de um texto colado da
	// web, de um e-mail ou do Word: o "JOSÉ" com o É (0xC9) colado nele forma C9 A0, um UTF-8 bem formado (U+0260).
	// Uma sequência dessas contra um byte solto (o 0xE3 de "João") não é maioria, e o arquivo inteiro é Windows-1252.
	conferirContatos(t, "Nome;Telefone\r\nJOS\xc9\xa0;2001\r\nJo\xe3o;2002\r\n", "JOSÉ|2001|", "João|2002|")
	// No meio da célula, o espaço que não quebra fica, e o É também.
	conferirContatos(t, "Nome;Telefone\r\nJOS\xc9\xa0DA SILVA;2001\r\nJo\xe3o;2002\r\n",
		"JOSÉ\u00a0DA SILVA|2001|", "João|2002|")
	// O "IRMÃ" com o Ã (0xC3) e o espaço que não quebra, e o "ZÉ" entre as aspas curvas (C9 94).
	conferirContatos(t, "Nome;Telefone\r\nIRM\xc3\xa0;2003\r\n\x93Z\xc9\x94;2004\r\nJo\xe3o;2002\r\n",
		"IRMÃ|2003|", "\u201cZÉ\u201d|2004|", "João|2002|")
}

func TestLerPlanilha_CSVEmUTF8ComUmByteForaDoUTF8LeSoEsseByteComoWindows1252(t *testing.T) {
	// Uma linha colada de um arquivo em Windows-1252 (o 0xE9 do "José") num CSV em UTF-8: o arquivo inteiro virava
	// Windows-1252, e os nomes em UTF-8 eram importados com dois caracteres no lugar de cada acento. Com o BOM, ele é
	// lido uma sequência por vez pelo BOM; sem o BOM, pela contagem (3 sequências contra 1 byte solto).
	const linhas = "Concei\xc3\xa7\xc3\xa3o;2002\r\nJo\xc3\xa3o;2003\r\nJos\xe9;2004\r\n"
	for _, caso := range []struct{ nome, dados string }{
		{"com o BOM", "\xef\xbb\xbf" + linhas},
		{"sem o BOM", linhas},
	} {
		t.Run(caso.nome, func(t *testing.T) {
			conferirContatos(t, caso.dados, "Conceição|2002|", "João|2003|", "José|2004|")
		})
	}
}

func TestLerPlanilha_ByteForaDoUTF8EntreAspasGuardaAsAspasOSeparadorEOUTF8(t *testing.T) {
	// O cabeçalho em UTF-8 (o acento de "Observação") põe as sequências UTF-8 na frente, 5 contra 3 bytes soltos: o
	// arquivo é lido uma sequência por vez, sem o BOM.
	conferirContatos(t, "Nome;Telefone;Observa\xc3\xa7\xc3\xa3o\r\n"+
		"\"Jo\xc3\xa3o\";2003;\"Ger\xc3\xaancia\"\r\n"+
		"\"Jos\xe9 \"\"Z\xe9\"\"\";2004;\"caf\xe9; ch\xc3\xa1\"\r\n",
		"João|2003|Gerência", "José \"Zé\"|2004|café; chá")
}

func TestLerPlanilha_SequenciaQueNaoEhUTF8BemFormadoEhLidaByteAByteComoWindows1252(t *testing.T) {
	// Bem formada: sem a forma longa, sem os substitutos (U+D800 a U+DFFF) e sem passar de U+10FFFF. O UTF-8 de 4
	// bytes (o telefone, U+1F4DE) vale, e o 0xE9 perdido na mesma linha faz o arquivo ter os dois. Com o BOM, que
	// vale mais que a contagem: sem ele, a 1 sequência contra os 14 bytes soltos faria o arquivo inteiro Windows-1252.
	conferirContatos(t, "\xef\xbb\xbfNome;Telefone\r\n"+
		"Jos\xe9 \xf0\x9f\x93\x9e;2001\r\n"+
		"A\xc0\xa9;2002\r\n"+ // a forma longa de 2 bytes
		"B\xe0\x80\xaf;2003\r\n"+ // a forma longa de 3 bytes
		"C\xed\xa0\x80;2004\r\n"+ // o substituto U+D800
		"D\xf4\x90\x80\x80;2005\r\n"+ // acima de U+10FFFF
		"E\xc3;2006\r\n", // a sequência cortada
		"José \U0001F4DE|2001|", "AÀ©|2002|", "Bà€¯|2003|", "Cí\u00a0€|2004|", "Dô\u0090€€|2005|", "EÃ|2006|")
}

func TestLerPlanilha_SoOCabecalhoEhListaVaziaEArquivoSemLinhasEhIlegivel(t *testing.T) {
	conferirContatos(t, "Nome;Numero\r\n")
	conferirContatos(t, "Nome;Numero")
	conferirContatos(t, xlsx(t, `<row r="1"><c r="A1" t="inlineStr"><is><t>Nome</t></is></c>`+
		`<c r="B1" t="inlineStr"><is><t>Telefone</t></is></c></row>`, ""))

	conferirErro(t, "", PlanilhaIlegivel)
	conferirErro(t, "\r\n \r\n;;\r\n", PlanilhaIlegivel)
	conferirErro(t, xlsx(t, "", ""), PlanilhaIlegivel)
}

// ================================================================ XLSX

func TestLerPlanilha_XLSXComTextoCompartilhadoNaCelulaEEmPedacosLeOTextoInteiro(t *testing.T) {
	conferirContatos(t, xlsx(t,
		`<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c>`+
			`<c r="C1" t="inlineStr"><is><t>Observação</t></is></c></row>`+
			`<row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2" t="inlineStr"><is><t>2002</t></is></c>`+
			`<c r="C2" t="inlineStr"><is><r><t>cliente</t></r><r><rPr><b/></rPr>`+
			`<t xml:space="preserve"> antigo</t></r></is></c></row>`+
			`<row r="3"><c r="A3" t="s"><v>3</v></c><c r="B3" t="inlineStr"><is><t>2003</t></is></c></row>`+
			// O texto fonético (<rPh>) não é parte do texto da célula, no compartilhado e na célula.
			`<row r="4"><c r="A4" t="inlineStr"><is><t>Caio</t><rPh sb="0" eb="4"><t>ka-i-o</t></rPh></is></c>`+
			`<c r="B4"><v>2004</v></c></row>`,
		`<si><t>Nome</t></si><si><t>Número</t></si><si><r><t>Ana </t></r><r><t>Souza</t></r></si>`+
			`<si><t>Bia</t><rPh sb="0" eb="3"><t>bi-a</t></rPh><phoneticPr fontId="1"/></si>`),
		"Ana Souza|2002|cliente antigo", "Bia|2003|", "Caio|2004|")
}

func TestLerPlanilha_NumeroGrandeDoXLSXSaiSemANotacaoCientifica(t *testing.T) {
	conferirContatos(t, xlsx(t,
		`<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>`+
			`<row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>11999998888</v></c></row>`+
			`<row r="3"><c r="A3" t="s"><v>3</v></c><c r="B3"><v>1.1999998888E10</v></c></row>`,
		`<si><t>Nome</t></si><si><t>Celular</t></si><si><t>Ana</t></si><si><t>Bia</t></si>`),
		"Ana|11999998888|", "Bia|11999998888|")
}

func TestLerPlanilha_InteiroPerdeOExpoenteEOPontoZeroEOsOutrosValoresFicamComoEstao(t *testing.T) {
	// A observação mostra os valores que não são inteiros: como estão no <v>.
	conferirContatos(t, xlsx(t,
		`<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c>`+
			`<c r="C1" t="s"><v>2</v></c></row>`+
			`<row r="2"><c r="A2" t="s"><v>3</v></c><c r="B2"><v>2002.0</v></c><c r="C2"><v>1.5</v></c></row>`+
			`<row r="3"><c r="A3" t="s"><v>4</v></c><c r="B3"><v>1.23E2</v></c><c r="C3"><v>1E-3</v></c></row>`+
			`<row r="4"><c r="A4" t="s"><v>5</v></c><c r="B4" t="n"><v>4E+3</v></c>`+
			`<c r="C4" t="b"><v>1</v></c></row>`+
			`<row r="5"><c r="A5" t="s"><v>6</v></c><c r="B5" t="str"><f>"20"&amp;"05"</f><v>2005</v></c>`+
			`<c r="C5" t="d"><v>2026-10-27T00:00:00</v></c></row>`,
		`<si><t>Nome</t></si><si><t>Numero</t></si><si><t>Obs</t></si>`+
			`<si><t>Ana</t></si><si><t>Bia</t></si><si><t>Caio</t></si><si><t>Dora</t></si>`),
		"Ana|2002|1.5", "Bia|123|1E-3", "Caio|4000|1", "Dora|2005|2026-10-27T00:00:00")
}

func TestLerPlanilha_FormulaDoXLSXLeOValorGuardadoComEla(t *testing.T) {
	conferirContatos(t, xlsx(t,
		`<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>`+
			`<row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><f>A1</f><v>2002</v></c></row>`,
		`<si><t>Nome</t></si><si><t>Ramal</t></si><si><t>Ana</t></si>`),
		"Ana|2002|")
}

func TestLerPlanilha_CelulasVaziasDoXLSXDeixamAsOutrasNasColunasDasReferencias(t *testing.T) {
	conferirContatos(t, xlsx(t,
		`<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c>`+
			`<c r="C1" t="s"><v>2</v></c><c r="D1" t="s"><v>3</v></c></row>`+
			// Sem a B2: a coluna B fica vazia, e a C é a observação.
			`<row r="2"><c r="A2" t="s"><v>4</v></c><c r="C2" t="s"><v>5</v></c>`+
			`<c r="D2"><v>11977776666</v></c></row>`+
			// Só o nome e a observação: sem número, fica de fora.
			`<row r="3"><c r="A3" t="s"><v>6</v></c><c r="C3"><v>2003</v></c></row>`+
			// Sem a referência, a célula vai para a coluna seguinte à da anterior.
			`<row r="4"><c t="s"><v>7</v></c><c><v>2004</v></c><c t="s"><v>5</v></c></row>`+
			`<row r="5"><c r="A5" t="s"><v>8</v></c><c r="C5" t="s"><v>5</v></c><c><v>2005</v></c></row>`+
			// As células fora de ordem ficam nas colunas delas.
			`<row r="6"><c r="D6"><v>2006</v></c><c r="A6" t="s"><v>9</v></c></row>`,
		`<si><t>Nome</t></si><si><t>Telefone</t></si><si><t>Observação</t></si><si><t>Celular</t></si>`+
			`<si><t>Ana</t></si><si><t>cliente</t></si><si><t>Bruno</t></si><si><t>Caio</t></si>`+
			`<si><t>Dora</t></si><si><t>Eva</t></si>`),
		"Ana|11977776666|cliente", "Caio|2004|cliente", "Dora|2005|cliente", "Eva|2006|")
}

func TestLerPlanilha_CelulasDepoisDaUltimaColunaDoExcelFicamDeFora(t *testing.T) {
	// A XFD (a coluna 16.384) é a última do Excel: o que vem depois dela fica de fora, como no Excel.
	ateXFC := strings.Repeat(";", 16382) // "Nome" na XFC, "Telefone" na XFD
	conferirContatos(t, ateXFC+"Nome;Telefone\n"+ateXFC+"Ana;2002\n", "Ana|2002|")
	ateXFD := strings.Repeat(";", 16383) // "Nome" na XFD, "Telefone" depois dela
	conferirErro(t, ateXFD+"Nome;Telefone\n"+ateXFD+"Ana;2002\n", PlanilhaIlegivel)

	const nome = `<row r="1"><c r="A1" t="inlineStr"><is><t>Nome</t></is></c>`
	const ana = `<row r="2"><c r="A2" t="inlineStr"><is><t>Ana</t></is></c>`
	conferirContatos(t, xlsx(t, nome+`<c r="XFD1" t="inlineStr"><is><t>Telefone</t></is></c></row>`+
		ana+`<c r="XFD2"><v>2002</v></c></row>`, ""), "Ana|2002|")
	conferirErro(t, xlsx(t, nome+`<c r="XFE1" t="inlineStr"><is><t>Telefone</t></is></c></row>`+
		ana+`<c r="XFE2"><v>2002</v></c></row>`, ""), PlanilhaIlegivel)
}

func TestLerPlanilha_NumeroComZeroNaFrenteGuardadoComoTextoGuardaOZero(t *testing.T) {
	conferirContatos(t, xlsx(t,
		`<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>`+
			`<row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2" t="s"><v>3</v></c></row>`,
		`<si><t>Nome</t></si><si><t>Telefone</t></si><si><t>Ana</t></si><si><t>011987654321</t></si>`),
		"Ana|011987654321|")
}

func TestLerPlanilha_APrimeiraAbaDaPastaEhLidaMesmoEscondidaENoSheet2(t *testing.T) {
	const cabecalho = `<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>`
	conferirContatos(t, zipar(t, partesDoXLSX([]abaDeTeste{
		{"Contatos", "sheet2.xml",
			cabecalho + `<row r="2"><c r="A2" t="s"><v>2</v></c><c r="B2"><v>2002</v></c></row>`, true},
		{"Planilha1", "sheet1.xml",
			cabecalho + `<row r="2"><c r="A2" t="s"><v>3</v></c><c r="B2"><v>2003</v></c></row>`, false},
	}, `<si><t>Nome</t></si><si><t>Telefone</t></si><si><t>Ana</t></si><si><t>Bruno</t></si>`)),
		"Ana|2002|")
}

func TestLerPlanilha_XLSXGravadoPeloExcelEmPortuguesViraContatos(t *testing.T) {
	conferirContatos(t, pastaDoExcel(t), "Ana Souza|011987654321|Cliente & parceira", "João|11988887777|",
		"Caio|2004|", "Dora|5511999998888|Gerência")
}

func TestLerPlanilha_EntidadesEReferenciasDoXMLViramOCaractere(t *testing.T) {
	conferirContatos(t, xlsx(t,
		`<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c>`+
			`<c r="C1" t="s"><v>2</v></c></row>`+
			`<row r="2"><c r="A2" t="s"><v>3</v></c><c r="B2" t="inlineStr"><is><t>&#50;&#x30;02</t></is></c>`+
			`<c r="C2" t="s"><v>4</v></c></row>`+
			`<row r="3"><c r="A3" t="inlineStr"><is><t><![CDATA[Bia <Lima>]]></t></is></c>`+
			`<c r="B3"><v>2003</v></c></row>`,
		`<si><t>Nome</t></si><si><t>Telefone</t></si><si><t>Obs</t></si><si><t>Ana &amp; Bia</t></si>`+
			`<si><t>&lt;vip&gt; &quot;sim&quot; &apos;ok&apos; caf&#233; ma&#xE7;&#xe3; &#128222; `+
			`&nbsp; a & b</t></si>`),
		"Ana & Bia|2002|<vip> \"sim\" 'ok' café maçã \U0001F4DE &nbsp; a & b", "Bia <Lima>|2003|")
}

// ================================================================ Limites

func TestLerPlanilha_MaisDe10000ContatosEhGrandeDemais(t *testing.T) {
	var csv strings.Builder
	csv.WriteString("Nome;Numero\n")
	for i := 0; i < MaxContatos; i++ {
		csv.WriteString("Contato " + strconv.Itoa(i) + ";" + strconv.Itoa(100000+i) + "\n")
	}
	// As linhas que não viram contato não contam.
	csv.WriteString(";2002\nSem numero;\n")
	if contatos, erro := LerPlanilha([]byte(csv.String())); erro != PlanilhaBoa || len(contatos) != MaxContatos {
		t.Errorf("a planilha cheia deu %d contatos, erro %d; queria %d, sem erro", len(contatos), erro, MaxContatos)
	}

	csv.WriteString("Mais um;2002\n")
	conferirErro(t, csv.String(), PlanilhaGrande)
}

func TestLerPlanilha_ArquivoDeMaisDe10MBEhGrandeDemais(t *testing.T) {
	csv := "Nome;Numero\nAna;2002\n"
	csv += strings.Repeat(" ", MaxBytes-len(csv))
	if _, erro := LerPlanilha([]byte(csv)); erro != PlanilhaBoa {
		t.Errorf("a planilha de %d bytes deu o erro %d, queria sem erro", len(csv), erro)
	}
	csv += " "
	conferirErro(t, csv, PlanilhaGrande)
}

func TestLerPlanilha_ParteDoXLSXDeMaisDe50MBDescompactadaEhGrandeDemais(t *testing.T) {
	// Zeros: o deflate comprime muito, e o .xlsx fica pequeno.
	zeros := strings.Repeat("0", maxParte+1)
	dados := ziparNoNivel(t, comParte(partesDoXLSX([]abaDeTeste{{"Contatos", "sheet1.xml", "", false}}, ""),
		"xl/worksheets/sheet1.xml", zeros), flate.BestSpeed)
	if len(dados) >= MaxBytes {
		t.Fatalf("o .xlsx tem %d bytes, queria menos de %d", len(dados), MaxBytes)
	}
	conferirErro(t, dados, PlanilhaGrande)
}

func TestLerPlanilha_TextoCompartilhadoGrandeEmMuitasCelulasEhGrandeDemais(t *testing.T) {
	// Um texto compartilhado de 1 MB em 60 células: o .xlsx é pequeno, mas o texto das células passa de 50 MB.
	celulas := strings.Repeat(`<c t="s"><v>2</v></c>`, 60)
	dados := xlsx(t,
		`<row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row><row r="2">`+celulas+`</row>`,
		`<si><t>Nome</t></si><si><t>Telefone</t></si><si><t>`+strings.Repeat("x", 1048576)+`</t></si>`)
	if len(dados) >= MaxBytes {
		t.Fatalf("o .xlsx tem %d bytes, queria menos de %d", len(dados), MaxBytes)
	}
	conferirErro(t, dados, PlanilhaGrande)
}

func TestLerPlanilha_XMLFundoDemaisOuComAtributosDemaisNumElementoEhIlegivel(t *testing.T) {
	// O .xlsx usa uns 10 níveis e uns 20 atributos num elemento: o limite é 256 de cada.
	aba := func(profundidade, atributos int) string {
		var texto strings.Builder
		texto.WriteString("<worksheet")
		for i := 0; i < atributos; i++ {
			texto.WriteString(" a" + strconv.Itoa(i) + `=""`)
		}
		texto.WriteString(`><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>Nome</t></is></c>` +
			`<c r="B1" t="inlineStr"><is><t>Telefone</t></is></c></row>` +
			`<row r="2"><c r="A2" t="inlineStr"><is><t>Ana</t></is></c><c r="B2"><v>2002</v></c></row>` +
			`</sheetData>`)
		texto.WriteString(strings.Repeat("<x>", profundidade))
		texto.WriteString(strings.Repeat("</x>", profundidade))
		texto.WriteString("</worksheet>")
		return texto.String()
	}
	partes := partesDoXLSX([]abaDeTeste{{"Contatos", "sheet1.xml", "", false}}, "")
	const parteDaAba = "xl/worksheets/sheet1.xml"
	// A raiz e mais 255 níveis, e 256 atributos: ainda lê.
	dados := zipar(t, comParte(partes, parteDaAba, aba(255, 256)))
	if contatos, erro := LerPlanilha([]byte(dados)); len(contatos) != 1 {
		t.Errorf("com 256 níveis e 256 atributos, %d contatos e o erro %d; queria 1 contato", len(contatos), erro)
	}
	conferirErro(t, zipar(t, comParte(partes, parteDaAba, aba(256, 0))), PlanilhaIlegivel)
	conferirErro(t, zipar(t, comParte(partes, parteDaAba, aba(0, 257))), PlanilhaIlegivel)
}

func TestLerPlanilha_MilharesDeColunasDeNumeroNaoMultiplicamOTrabalhoPelasLinhas(t *testing.T) {
	// Um cabeçalho com 16.000 colunas de número e 100.000 linhas só com o nome: cada linha olha só as células que
	// tem. Uma busca por coluna de número em cada linha seriam 1,6 bilhão de buscas (dezenas de segundos), e a lista
	// da empresa é lida de novo a cada 15 minutos.
	var csv strings.Builder
	csv.WriteString("Nome" + strings.Repeat(";Fone", 16000) + "\n")
	csv.WriteString(strings.Repeat("a\n", 100000))
	// A primeira coluna de número com um número, da esquerda para a direita, continua valendo.
	csv.WriteString("Caio;2004" + strings.Repeat(";", 15998) + "2005\n")
	csv.WriteString("Bia" + strings.Repeat(";", 15999) + "-;2002;2003\n")
	limite := 2 * time.Second
	if comCorrida {
		limite = 20 * time.Second
	}
	dados := []byte(csv.String())
	comeco := time.Now()
	contatos, erro := LerPlanilha(dados)
	duracao := time.Since(comeco)
	queria := []string{"Caio|2004|", "Bia|2002|"}
	if lidos := textosDosContatos(contatos); erro != PlanilhaBoa || !slices.Equal(lidos, queria) {
		t.Errorf("LerPlanilha = %q, erro %d; queria %q, sem erro", lidos, erro, queria)
	}
	if duracao >= limite {
		t.Errorf("a leitura levou %v, queria menos de %v", duracao, limite)
	}
}

func TestLerPlanilha_ColunaRepetidaNaLinhaDoXLSXContaSoAPrimeiraCelula(t *testing.T) {
	// Um .xlsx estragado, com duas células na coluna B: vale a primeira, como no nome e na observação.
	conferirContatos(t, xlsx(t,
		`<row r="1"><c r="A1" t="inlineStr"><is><t>Nome</t></is></c>`+
			`<c r="B1" t="inlineStr"><is><t>Telefone</t></is></c>`+
			`<c r="C1" t="inlineStr"><is><t>Celular</t></is></c></row>`+
			`<row r="2"><c r="A2" t="inlineStr"><is><t>Ana</t></is></c>`+
			`<c r="B2" t="inlineStr"><is><t>-</t></is></c><c r="B2"><v>2002</v></c>`+
			`<c r="C2"><v>3003</v></c></row>`, ""),
		"Ana|3003|")
}

// ================================================================ O que não é planilha

func TestLerPlanilha_BytesQueNaoSaoPlanilhaSaoIlegiveis(t *testing.T) {
	conferirErro(t, "PK", PlanilhaIlegivel)
	conferirErro(t, "PK isto nao e um zip, so parece", PlanilhaIlegivel)
	conferirErro(t, "PK\x03\x04 lixo", PlanilhaIlegivel)

	partes := partesDoXLSX([]abaDeTeste{{"Contatos", "sheet1.xml",
		`<row r="1"><c r="A1" t="inlineStr"><is><t>Nome</t></is></c>` +
			`<c r="B1" t="inlineStr"><is><t>Telefone</t></is></c></row>` +
			`<row r="2"><c r="A2" t="inlineStr"><is><t>Ana</t></is></c><c r="B2"><v>2002</v></c></row>`,
		false}}, "")
	if contatos, erro := LerPlanilha([]byte(zipar(t, partes))); len(contatos) != 1 {
		t.Fatalf("o .xlsx inteiro deu %d contatos e o erro %d; queria 1 contato", len(contatos), erro)
	}
	// Um zip que não é um .xlsx: sem o workbook.xml, ou sem a aba que ele aponta.
	conferirErro(t, zipar(t, semParte(partes, "xl/workbook.xml")), PlanilhaIlegivel)
	conferirErro(t, zipar(t, semParte(partes, "xl/worksheets/sheet1.xml")), PlanilhaIlegivel)
	conferirErro(t, zipar(t, []parte{{"word/document.xml", "<w:document/>"}}), PlanilhaIlegivel)
	// O XML estragado.
	const aba = "xl/worksheets/sheet1.xml"
	conferirErro(t, zipar(t, comParte(partes, aba, `<worksheet><sheetData><row r="1"><c r="A1"`)), PlanilhaIlegivel)
	conferirErro(t, zipar(t, comParte(partes, aba, `<worksheet><sheetData><row></sheetData></worksheet>`)),
		PlanilhaIlegivel)
	conferirErro(t, zipar(t, comParte(partes, "xl/workbook.xml", `<workbook><sheets></workbook>`)),
		PlanilhaIlegivel)
	// Um fim que não fecha o elemento aberto, mesmo com as contas certas no fim.
	conferirErro(t, zipar(t, comParte(partes, aba, `<worksheet><sheetData><row r="1">`+
		`<c r="A1" t="inlineStr"><is><t>Nome</t></is></c>`+
		`<c r="B1" t="inlineStr"><is><t>Telefone</t></is></c></row>`+
		`<row r="2"><c r="A2" t="inlineStr"><is><t>Ana</t></is></c>`+
		`<c r="B2"><v>2002</v></x></row></sheetData></worksheet>`)), PlanilhaIlegivel)

	// A página HTML (o Google ou a Microsoft pedindo login), mesmo quando a primeira linha pareceria uma linha sem
	// cabeçalho.
	conferirErro(t, "<!DOCTYPE html><html><head><title>Fazer login</title></head><body>\xe2\x80\xa6",
		PlanilhaIlegivel)
	conferirErro(t, "\xef\xbb\xbf\r\n  <HTML lang=\"pt-BR\">;2002\nAna;2003\n", PlanilhaIlegivel)
}

// ================================================================ Novos (sem par no PC)

func TestNormalizarNumero(t *testing.T) {
	for _, caso := range []struct{ numero, queria string }{
		{"+55 (11) 5060-3000", "+551150603000"},
		{"ç 😀 #", "ç😀#"},
		{"\u00a0 2005\r\n", "2005"},
		{"1+2", "12"},
		{"+-+1", "+1"},
		{"( ) -.", ""},
	} {
		if numero := NormalizarNumero(caso.numero); numero != caso.queria {
			t.Errorf("NormalizarNumero(%q) = %q, queria %q", caso.numero, numero, caso.queria)
		}
	}
}

func TestLerPlanilha_NumeroSoComSeparadoresFicaDeFora(t *testing.T) {
	// Como no KeepEntries do PC: o número que o NormalizarNumero deixa vazio não é número.
	conferirContatos(t, "Nome;Número\nAna;( )\nBia;2002\n", "Bia|2002|")
}

func TestLerPlanilha_XMLQueAcabaComUmElementoAbertoEhIlegivel(t *testing.T) {
	// As marcas inteiras, mas o arquivo acaba antes do </sheetData> e do </worksheet>: ilegível, como no PC. Quem
	// confere isso é o leitorXML, porque o RawToken não confere.
	partes := partesDoXLSX([]abaDeTeste{{"Contatos", "sheet1.xml", "", false}}, "")
	conferirErro(t, zipar(t, comParte(partes, "xl/worksheets/sheet1.xml", `<worksheet><sheetData>`+
		`<row r="1"><c r="A1" t="inlineStr"><is><t>Nome</t></is></c>`+
		`<c r="B1" t="inlineStr"><is><t>Telefone</t></is></c></row>`+
		`<row r="2"><c r="A2" t="inlineStr"><is><t>Ana</t></is></c><c r="B2"><v>2002</v></c></row>`)),
		PlanilhaIlegivel)
}

func TestLerPlanilha_MilhoesDeAtributosNumaMarcaDaoIlegivelSemEncherAMemoria(t *testing.T) {
	// Uma marca com milhões de atributos: 5,2 milhões de bytes descompactados e uns 11 KB no zip, dentro de todos os
	// limites de tamanho. O PC recusa o 257º atributo ainda lendo a marca. O encoding/xml monta todos os atributos de
	// uma marca (um xml.Attr de 48 bytes cada, mais o crescimento da lista) antes de entregá-la: contados depois, eles
	// custavam 634 MiB (" a") e 262 MiB (` a=""`, o XML válido, que o modo estrito não recusaria) para dar ilegível,
	// e o custo cresce com os atributos, até a parte de 50 MB. O contador de atributos para o decodificador no 257º.
	//
	// O limite do que a leitura aloca, 16 MiB: a parte descompactada fica na memória uma vez (5 MiB, como no PC); os
	// até 256 atributos que o decodificador monta são uns 12 KiB; o zip e o deflate, umas centenas de KiB. Sobra
	// folga, e fica muito abaixo do que custava.
	const limite = 16 << 20
	partes := partesDoXLSX([]abaDeTeste{{"Contatos", "sheet1.xml", "", false}}, "")
	for _, caso := range []struct {
		atributo string
		vezes    int
	}{
		{" a", 2600000},    // sem valor: 2 bytes cada, como o modo não estrito os lê
		{` a=""`, 1040000}, // o XML válido
	} {
		t.Run(caso.atributo, func(t *testing.T) {
			// Com a declaração e o CRLF do Excel: a marca vem depois de um texto, cujo '<' o decodificador já leu.
			aba := declaracaoXML + "<worksheet" + strings.Repeat(caso.atributo, caso.vezes) + "/>"
			dados := []byte(zipar(t, comParte(partes, "xl/worksheets/sheet1.xml", aba)))
			var antes, depois runtime.MemStats
			runtime.ReadMemStats(&antes)
			contatos, erro := LerPlanilha(dados)
			runtime.ReadMemStats(&depois)
			if erro != PlanilhaIlegivel || len(contatos) != 0 {
				t.Errorf("LerPlanilha = %d contatos, erro %d; queria o erro %d, sem contatos", len(contatos), erro,
					PlanilhaIlegivel)
			}
			if alocado := depois.TotalAlloc - antes.TotalAlloc; alocado > limite {
				t.Errorf("a leitura de %d bytes no zip, com %d bytes na aba, alocou %d MiB; queria no máximo %d MiB",
					len(dados), len(aba), alocado>>20, limite>>20)
			}
		})
	}
}

func TestLerPlanilha_OLimiteDe256AtributosContaComESemValor(t *testing.T) {
	// O limite conta os atributos como o modo não estrito os lê: sem valor, com o valor sem aspas, entre aspas simples
	// ou duplas, e sem espaço entre eles. 256 ainda lê; o 257º dá ilegível.
	partes := partesDoXLSX([]abaDeTeste{{"Contatos", "sheet1.xml", "", false}}, "")
	for _, atributo := range []string{" a", " a=b", " a=''", ` a=""`, `a=""`} {
		t.Run(atributo, func(t *testing.T) {
			aba := func(atributos int) string {
				return "<worksheet " + strings.Repeat(atributo, atributos) +
					`><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>Nome</t></is></c>` +
					`<c r="B1" t="inlineStr"><is><t>Telefone</t></is></c></row>` +
					`<row r="2"><c r="A2" t="inlineStr"><is><t>Ana</t></is></c><c r="B2"><v>2002</v></c></row>` +
					`</sheetData></worksheet>`
			}
			conferirContatos(t, zipar(t, comParte(partes, "xl/worksheets/sheet1.xml", aba(256))), "Ana|2002|")
			conferirErro(t, zipar(t, comParte(partes, "xl/worksheets/sheet1.xml", aba(257))), PlanilhaIlegivel)
		})
	}
}

func TestLeitorXML_OsPedacosSaoOsDoDecodificadorSozinho(t *testing.T) {
	// O leitorXML lê pelo contador de atributos, que acompanha o decodificador byte a byte. Nestes XML, com o que o
	// .xlsx não costuma ter (o <!DOCTYPE> com aspas, '<', '>' e comentário dentro; comentário, <?...?> e CDATA com uma
	// marca dentro; valores com '>' e '/'; aspas simples; valor sem aspas; atributos sem valor ou sem espaço entre
	// eles; CR, LF e tab como espaço; nomes que não são ASCII), os pedaços e o erro do fim são os mesmos do
	// decodificador sozinho: o contador não muda nem recusa nada antes dele. Os estragados dão o erro do decodificador.
	ler := func(proximo func() (xml.Token, error)) ([]xml.Token, string) {
		var pedacos []xml.Token
		for {
			pedaco, err := proximo()
			if err != nil {
				return pedacos, err.Error()
			}
			pedacos = append(pedacos, xml.CopyToken(pedaco))
		}
	}
	for _, documento := range []string{
		"\xef\xbb\xbf<?xml version=\"1.0\"?>\r\n" +
			`<!DOCTYPE a [<!ENTITY e "x>y"> <!-- c > d --> <!ELEMENT a ANY>]>` +
			`<a b='1>2' c="x/y" d=e f g h="i"j="k" l = 'm'>` +
			`<!-- <x y=z> --><?pi <b c=d>?><![CDATA[<c d="e">]]>texto &amp; &nbsp; a & b<b/>fim</a>`,
		"<a\n\tb\r\n=\t\"1\"\nc\n/>",
		`<ação título="sim" ção/>`,
		`<a b="&quot;>&#34;" c='&apos;"' d=""/>`,
		`<a b="<">`, `<a "b">`, `<a b/c>`, `< a>`, `<a b=c.d>`,
	} {
		sozinho := xml.NewDecoder(strings.NewReader(documento))
		sozinho.Strict = false
		esperados, erroEsperado := ler(sozinho.RawToken)
		lidos, erroLido := ler(novoLeitorXML([]byte(documento)).pedaco)
		if !reflect.DeepEqual(lidos, esperados) || erroLido != erroEsperado {
			t.Errorf("%q: pelo leitorXML %v e %q; sozinho %v e %q", documento, lidos, erroLido, esperados,
				erroEsperado)
		}
	}
}
