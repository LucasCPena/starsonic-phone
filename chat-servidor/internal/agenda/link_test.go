package agenda

import (
	"strings"
	"testing"
)

// Testes do link da planilha da empresa, portados de tests/desktop/test_lista_empresa.cpp (os casos do CompanySourceFor
// e do FromHttp). Todos os links, endereços e ids daqui são inventados.

// linhaDeFonte é o link colado, o tipo da fonte e o que o servidor busca.
type linhaDeFonte struct {
	link     string
	tipo     Tipo
	endereco string
}

func conferirFontes(t *testing.T, linhas []linhaDeFonte) {
	t.Helper()
	for _, linha := range linhas {
		fonte, ok := FonteDe(linha.link, false)
		if !ok {
			t.Errorf("FonteDe(%q) não valeu, queria %v %q", linha.link, linha.tipo, linha.endereco)
			continue
		}
		if fonte.Tipo != linha.tipo || fonte.Endereco != linha.endereco {
			t.Errorf("FonteDe(%q) = %v %q, queria %v %q", linha.link, fonte.Tipo, fonte.Endereco, linha.tipo,
				linha.endereco)
		}
	}
}

func conferirNada(t *testing.T, links []string) {
	t.Helper()
	for _, link := range links {
		if fonte, ok := FonteDe(link, false); ok {
			t.Errorf("FonteDe(%q) = %v %q, queria nada", link, fonte.Tipo, fonte.Endereco)
		}
	}
}

func TestFonteDe_PlanilhaGoogleViraOCSVDaAba(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit#gid=456", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/export?format=csv&gid=456"},
		// Sem a aba, o Google manda a primeira.
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit?usp=sharing", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/export?format=csv"},
		// A aba nos dois lugares.
		{"https://docs.google.com/spreadsheets/d/1AbC/edit?gid=789#gid=789", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv&gid=789"},
		// Só na consulta, não sendo o primeiro parâmetro.
		{"https://docs.google.com/spreadsheets/d/1AbC/edit?usp=sharing&gid=12", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv&gid=12"},
		// A aba 0 é uma aba: fica no endereço.
		{"https://docs.google.com/spreadsheets/d/1AbC/edit#gid=0", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv&gid=0"},
		// O fragmento tem outros parâmetros além do gid.
		{"https://docs.google.com/spreadsheets/d/1AbC/edit#gid=5&range=A1:C9", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv&gid=5"},
		// O link sem o /edit, e o de quem tem mais de uma conta Google (/u/1/).
		{"https://docs.google.com/spreadsheets/d/1AbC", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv"},
		{"https://docs.google.com/spreadsheets/u/1/d/1AbC/edit#gid=3", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv&gid=3"},
		// O link de baixar que a pessoa já tinha: o formato que vale é o CSV.
		{"https://docs.google.com/spreadsheets/d/1AbC/export?format=xlsx&gid=7", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv&gid=7"},
	})
}

func TestFonteDe_AbaDoGoogleEhDoFragmentoDepoisDaConsultaESoDigitos(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		// Os dois, diferentes: vale o do fragmento (o que o Google atualiza ao trocar de aba).
		{"https://docs.google.com/spreadsheets/d/1AbC/edit?gid=1#gid=2", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv&gid=2"},
		// Um gid que não é número não vira parte do endereço.
		{"https://docs.google.com/spreadsheets/d/1AbC/edit#gid=abc", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv"},
		{"https://docs.google.com/spreadsheets/d/1AbC/edit?gid=12x", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv"},
		{"https://docs.google.com/spreadsheets/d/1AbC/edit?gid=", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv"},
		// Um fragmento sem gid que presta deixa valer o da consulta.
		{"https://docs.google.com/spreadsheets/d/1AbC/edit?gid=4#gid=x", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC/export?format=csv&gid=4"},
	})
}

func TestFonteDe_GooglePublicadoNaWebViraOCSVPublicado(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		{"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pubhtml", TipoGooglePublicado,
			"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pub?output=csv"},
		{"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pub?gid=0&single=true&output=xlsx",
			TipoGooglePublicado,
			"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pub?output=csv&gid=0&single=true"},
		// O que a janela "Publicar na Web" dá de uma aba só.
		{"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pubhtml?gid=123&single=true", TipoGooglePublicado,
			"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pub?output=csv&gid=123&single=true"},
		{"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pubhtml#gid=55", TipoGooglePublicado,
			"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pub?output=csv&gid=55"},
		// O que não é "single=true" não vai.
		{"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pub?single=false&output=csv", TipoGooglePublicado,
			"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pub?output=csv"},
		{"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pub?output=csv", TipoGooglePublicado,
			"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/pub?output=csv"},
	})
}

func TestFonteDe_ArquivoDoGoogleDriveViraOLinkDeBaixar(t *testing.T) {
	const baixar = "https://drive.google.com/uc?export=download&id=1AbC_dEf-123"
	conferirFontes(t, []linhaDeFonte{
		// O "Copiar link" do Compartilhar de um arquivo enviado (um CSV ou um .xlsx que não virou planilha do Google).
		{"https://drive.google.com/file/d/1AbC_dEf-123/view?usp=sharing", TipoGoogleDrive, baixar},
		// O mesmo arquivo pelo /edit, pelo /preview, sem nada depois do id, e o de quem tem mais de uma conta (/u/1/).
		{"https://drive.google.com/file/d/1AbC_dEf-123/edit", TipoGoogleDrive, baixar},
		{"https://drive.google.com/file/d/1AbC_dEf-123/preview", TipoGoogleDrive, baixar},
		{"https://drive.google.com/file/d/1AbC_dEf-123", TipoGoogleDrive, baixar},
		{"https://drive.google.com/u/1/file/d/1AbC_dEf-123/view?usp=drive_link", TipoGoogleDrive, baixar},
		// O link antigo de abrir e o de baixar, com ou sem o export (também com o /u/<n>/).
		{"https://drive.google.com/open?id=1AbC_dEf-123", TipoGoogleDrive, baixar},
		{"https://drive.google.com/uc?id=1AbC_dEf-123&export=download", TipoGoogleDrive, baixar},
		{"https://drive.google.com/uc?id=1AbC_dEf-123", TipoGoogleDrive, baixar},
		{"https://drive.google.com/u/0/uc?id=1AbC_dEf-123&export=download", TipoGoogleDrive, baixar},
		// O resourcekey de alguns links vai junto.
		{"https://drive.google.com/file/d/1AbC_dEf-123/view?usp=sharing&resourcekey=0-XyZ_12ab", TipoGoogleDrive,
			"https://drive.google.com/uc?export=download&id=1AbC_dEf-123&resourcekey=0-XyZ_12ab"},
		{"https://drive.google.com/open?id=1AbC_dEf-123&resourcekey=0-XyZ_12ab", TipoGoogleDrive,
			"https://drive.google.com/uc?export=download&id=1AbC_dEf-123&resourcekey=0-XyZ_12ab"},
	})
}

func TestFonteDe_PlanilhaGoogleComRtpofEhOArquivoDoOfficeNoDrive(t *testing.T) {
	const baixar = "https://drive.google.com/uc?export=download&id=1AbC_dEf-123"
	conferirFontes(t, []linhaDeFonte{
		// O .xlsx enviado ao Drive sem converter, aberto no Planilhas e compartilhado de lá.
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit?usp=sharing&ouid=1112223334&rtpof=true&sd=true",
			TipoGoogleDrive, baixar},
		// O gid da aba não vale para o arquivo do Office.
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit?usp=sharing&ouid=111&rtpof=true&sd=true#gid=456",
			TipoGoogleDrive, baixar},
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit?gid=456&rtpof=true", TipoGoogleDrive, baixar},
		// O resourcekey vai junto.
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit?rtpof=true&sd=true&resourcekey=0-XyZ_12ab",
			TipoGoogleDrive, "https://drive.google.com/uc?export=download&id=1AbC_dEf-123&resourcekey=0-XyZ_12ab"},
		{"https://docs.google.com/spreadsheets/u/1/d/1AbC_dEf-123/edit?rtpof=true", TipoGoogleDrive, baixar},
		// Sem o rtpof=true, a planilha do Google de sempre: o CSV da aba.
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit?usp=sharing&rtpof=false&sd=true#gid=456", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/export?format=csv&gid=456"},
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit?usp=sharing&ouid=111&sd=true", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/export?format=csv"},
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit#rtpof=true", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/export?format=csv"},
	})
}

func TestFonteDe_LinkDoDriveQueNaoEhDeArquivoFicaComoEsta(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		// Uma pasta.
		{"https://drive.google.com/drive/folders/1AbC_dEf-123?usp=sharing", TipoOutro,
			"https://drive.google.com/drive/folders/1AbC_dEf-123?usp=sharing"},
		// Sem id, ou com um que não é id do Google.
		{"https://drive.google.com/file/d/", TipoOutro, "https://drive.google.com/file/d/"},
		{"https://drive.google.com/file/d/1Ab%20C/view", TipoOutro, "https://drive.google.com/file/d/1Ab%20C/view"},
		{"https://drive.google.com/open?usp=sharing", TipoOutro, "https://drive.google.com/open?usp=sharing"},
		{"https://drive.google.com", TipoOutro, "https://drive.google.com"},
	})
}

func TestFonteDe_OneDrivePessoalViraComDownload1(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		{"https://1drv.ms/x/s!AbCdEf123", TipoOneDrive, "https://1drv.ms/x/s!AbCdEf123?download=1"},
		{"https://1drv.ms/x/c/1a2b3c4d5e6f7a8b/EaBcDeF_123?e=Xy12Ab", TipoOneDrive,
			"https://1drv.ms/x/c/1a2b3c4d5e6f7a8b/EaBcDeF_123?e=Xy12Ab&download=1"},
		{"https://onedrive.live.com/edit?id=ABC123%21105&resid=ABC123%21105&authkey=!XyZ", TipoOneDrive,
			"https://onedrive.live.com/edit?id=ABC123%21105&resid=ABC123%21105&authkey=!XyZ&download=1"},
		// O fragmento não é um parâmetro: sai.
		{"https://onedrive.live.com/:x:/g/personal/1A2B3C4D5E6F7A8B/EaBcDeF_123?e=Xy12Ab#x", TipoOneDrive,
			"https://onedrive.live.com/:x:/g/personal/1A2B3C4D5E6F7A8B/EaBcDeF_123?e=Xy12Ab&download=1"},
		// Quem já tem o download=1 fica como está.
		{"https://1drv.ms/x/c/1a2b/EaB?download=1", TipoOneDrive, "https://1drv.ms/x/c/1a2b/EaB?download=1"},
	})
}

func TestFonteDe_SharePointGanhaDownload1UmaVez(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		{"https://empresa.sharepoint.com/:x:/s/Comercial/EaBcD?e=Xy12", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/Comercial/EaBcD?e=Xy12&download=1"},
		{"https://empresa-my.sharepoint.com/:x:/g/personal/ana_empresa_com/EaBc#x", TipoSharePoint,
			"https://empresa-my.sharepoint.com/:x:/g/personal/ana_empresa_com/EaBc?download=1"},
		{"https://empresa.sharepoint.com/:x:/s/C/EaB?download=1", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/C/EaB?download=1"},
		// A consulta e o fragmento juntos; o download=1 que já estava no meio fica, e só o fragmento sai.
		{"https://empresa.sharepoint.com/:x:/s/C/EaB?e=1&download=1&x=2#topo", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/C/EaB?e=1&download=1&x=2"},
		{"https://empresa.sharepoint.com/:x:/s/C/EaB?e=Xy12#topo", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/C/EaB?e=Xy12&download=1"},
		// Um download=0 passa a 1, no mesmo lugar.
		{"https://empresa.sharepoint.com/:x:/s/C/EaB?download=0&e=1", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/C/EaB?download=1&e=1"},
		// Só o parâmetro de nome download conta, e uma consulta vazia ou terminada em & não ganha um & a mais.
		{"https://empresa.sharepoint.com/:x:/s/C/EaB?mydownload=1", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/C/EaB?mydownload=1&download=1"},
		{"https://empresa.sharepoint.com/:x:/s/C/EaB?e=download=1", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/C/EaB?e=download=1&download=1"},
		{"https://empresa.sharepoint.com/:x:/s/C/EaB?", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/C/EaB?download=1"},
		{"https://empresa.sharepoint.com/:x:/s/C/EaB?e=1&", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/C/EaB?e=1&download=1"},
		// O link direto do arquivo na biblioteca.
		{"https://empresa.sharepoint.com/sites/Comercial/Shared%20Documents/contatos.xlsx", TipoSharePoint,
			"https://empresa.sharepoint.com/sites/Comercial/Shared%20Documents/contatos.xlsx?download=1"},
	})
}

func TestFonteDe_DropboxGanhaDl1(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		{"https://www.dropbox.com/scl/fi/abc/contatos.xlsx?rlkey=k1&dl=0", TipoDropbox,
			"https://www.dropbox.com/scl/fi/abc/contatos.xlsx?rlkey=k1&dl=1"},
		{"https://www.dropbox.com/s/abc/contatos.csv", TipoDropbox, "https://www.dropbox.com/s/abc/contatos.csv?dl=1"},
		{"https://www.dropbox.com/scl/fi/abc/contatos.xlsx?rlkey=k1&dl=1", TipoDropbox,
			"https://www.dropbox.com/scl/fi/abc/contatos.xlsx?rlkey=k1&dl=1"},
		{"https://www.dropbox.com/s/abc/contatos.csv?dl=0#topo", TipoDropbox,
			"https://www.dropbox.com/s/abc/contatos.csv?dl=1"},
		{"https://dropbox.com/s/abc/contatos.csv", TipoDropbox, "https://dropbox.com/s/abc/contatos.csv?dl=1"},
	})
}

func TestFonteDe_OutroHttpsFicaComoEstaSemOFragmento(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		{"https://intranet.empresa.com.br/contatos.csv#topo", TipoOutro,
			"https://intranet.empresa.com.br/contatos.csv"},
		{"https://intranet.empresa.com.br/contatos.csv", TipoOutro, "https://intranet.empresa.com.br/contatos.csv"},
		{"https://intranet.empresa.com.br/lista?formato=csv&x=1#a", TipoOutro,
			"https://intranet.empresa.com.br/lista?formato=csv&x=1"},
		{"https://intranet.empresa.com.br", TipoOutro, "https://intranet.empresa.com.br"},
		// Um serviço do Google que não é planilha, e o Google no meio do caminho de outro servidor, não são Google.
		{"https://docs.google.com/document/d/1AbC/edit", TipoOutro, "https://docs.google.com/document/d/1AbC/edit"},
		{"https://intranet.empresa.com.br/docs.google.com/spreadsheets/d/X/edit", TipoOutro,
			"https://intranet.empresa.com.br/docs.google.com/spreadsheets/d/X/edit"},
		{"https://intranet.empresa.com.br/lista?de=https://empresa.sharepoint.com/x", TipoOutro,
			"https://intranet.empresa.com.br/lista?de=https://empresa.sharepoint.com/x"},
		// Um link https entre aspas também perde as aspas.
		{"\"https://intranet.empresa.com.br/contatos.csv\"", TipoOutro, "https://intranet.empresa.com.br/contatos.csv"},
	})
}

func TestFonteDe_CaminhoNaoEhLink(t *testing.T) {
	conferirNada(t, []string{
		// Os caminhos que o app do PC lê do disco; o servidor não lê disco.
		`  \\servidor\pasta\contatos.xlsx  `,
		`"C:\Users\Ana\contatos.csv"`,
		` "C:\Users\Ana Maria\Meus contatos.csv" `,
		`"\\servidor\pasta compartilhada\lista.xlsx"`,
		"Z:/lista.xlsx",
		`Z:\lista.xlsx`,
		`c:\dados\lista.csv`,
		"\tZ:/lista.xlsx\r\n",
		// O file:// que viraria um caminho do Windows.
		"file:///C:/Users/Ana/Meus%20contatos.csv",
		"file://servidor/pasta/x.xlsx",
		"file:///C:/Users/Ana/Lista%20de%20contatos%20-%20Jos%C3%A9.csv",
		"file://///servidor/pasta/x.xlsx",
		"file:////servidor/pasta/x.xlsx",
		"file:///C%3A/Users/Ana/x.csv",
		"FILE:///C:/Users/Ana/X.CSV",
		"File://Servidor/Pasta/X.xlsx",
		"file:///C:/Users/Ana/100%.csv",
		"file:///C:/Users/Ana/a%2.csv",
		"file:///C:/Users/Ana/a%zzb.csv",
	})
}

func TestFonteDe_OQueNaoEhHttpsNemTemHostNaoEhNada(t *testing.T) {
	conferirNada(t, []string{
		"http://intranet/contatos.csv",
		"",
		"contatos",
		"ftp://x/y.csv",
		"https://",
		// Pontas sem nada, aspas sem nada.
		"   ",
		"\"\"",
		"\"",
		"\"https://intranet.empresa.com.br/contatos.csv",
		// O https tem de ter host.
		"https:///contatos.csv",
		"https://:443/contatos.csv",
		"https://usuario@/contatos.csv",
		"https:/intranet.empresa.com.br/contatos.csv",
		"https:intranet.empresa.com.br",
		"HTTP://intranet/contatos.csv",
		// Um espaço ou um caractere de controle no meio de um link não é link.
		"https://intranet.empresa.com.br/meus contatos.csv",
		"https://intranet.empresa.com.br/contatos.csv outra coisa",
		"https://intranet.empresa.com.br/\ncontatos.csv",
		"https://intranet.empresa.com.br/con\x00tatos.csv",
		"https://intranet.empresa.com.br/con\x01tatos.csv",
		// Caminhos que não são de arquivo do Windows.
		`\\`,
		`\\\servidor\pasta`,
		"C:",
		"C:contatos.csv",
		`1:\contatos.csv`,
		"//servidor/pasta/x.xlsx",
		"/usr/lib/x.csv",
		`pasta\contatos.csv`,
		"C:\\pasta\\con\ntatos.csv",
		// file: sem o formato do Windows ou com bytes que não são texto.
		"file://",
		"file:///",
		"file:////",
		"file://///",
		"file:/C:/x.csv",
		"file:C:/x.csv",
		"file:///Users/ana/x.csv",
		"file:///C:/x%00.csv",
		"file:///C:/x%E9.csv",
		"file:///C:/x%C3.csv",
		"file:///C:/x%0A.csv",
	})
}

func TestFonteDe_BrancosInvisiveisDasPontasSaem(t *testing.T) {
	// O Outlook clássico e o Word põem o espaço que não quebra (U+00A0) no texto copiado: o link que o administrador
	// mandou por e-mail chega com ele no fim.
	conferirFontes(t, []linhaDeFonte{
		// O SharePoint: com a consulta, o espaço ia para dentro da chave (e=Xy12, antes do &download=1); sem ela, para
		// o fim do caminho.
		{"https://empresa.sharepoint.com/:x:/s/Comercial/EaB?e=Xy12\xc2\xa0", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/Comercial/EaB?e=Xy12&download=1"},
		{"https://empresa.sharepoint.com/:x:/s/Comercial/EaB\xc2\xa0", TipoSharePoint,
			"https://empresa.sharepoint.com/:x:/s/Comercial/EaB?download=1"},
		// Outro https, com o U+00A0 ou o U+200B no fim, e com o U+00A0 antes.
		{"https://intranet.empresa.com.br/contatos.csv\xc2\xa0", TipoOutro,
			"https://intranet.empresa.com.br/contatos.csv"},
		{"https://intranet.empresa.com.br/contatos.csv\xe2\x80\x8b", TipoOutro,
			"https://intranet.empresa.com.br/contatos.csv"},
		{"\xc2\xa0" + "https://intranet.empresa.com.br/contatos.csv", TipoOutro,
			"https://intranet.empresa.com.br/contatos.csv"},
		// O Google: o /edit com o espaço já dava certo (o endereço sai só do id), e o #gid= com ele perdia a aba.
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit\xc2\xa0", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/export?format=csv"},
		{"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/edit#gid=456\xc2\xa0", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/1AbC_dEf-123/export?format=csv&gid=456"},
		// O U+FEFF antes e o U+3000 depois.
		{"\xef\xbb\xbf" + "https://intranet.empresa.com.br/contatos.csv", TipoOutro,
			"https://intranet.empresa.com.br/contatos.csv"},
		{"https://intranet.empresa.com.br/contatos.csv\xe3\x80\x80", TipoOutro,
			"https://intranet.empresa.com.br/contatos.csv"},
	})
	// Um link entre aspas, com o espaço depois delas e com ele dentro delas.
	conferirFontes(t, []linhaDeFonte{
		{"\"https://intranet.empresa.com.br/contatos.csv\"\xc2\xa0", TipoOutro,
			"https://intranet.empresa.com.br/contatos.csv"},
		{"\"https://intranet.empresa.com.br/contatos.csv\xc2\xa0\"", TipoOutro,
			"https://intranet.empresa.com.br/contatos.csv"},
	})
	// Um caminho de arquivo, com o espaço, continua não valendo.
	conferirNada(t, []string{
		"\\\\servidor\\pasta\\contatos.xlsx\xc2\xa0",
		"C:\\Users\\Ana\\contatos.csv\xc2\xa0",
		"\"C:\\Users\\Ana\\contatos.csv\"\xc2\xa0",
		"\"C:\\Users\\Ana\\contatos.csv\xc2\xa0\"",
		// Só as pontas: o espaço no meio de um link continua fazendo dele um "não é link".
		"https://intranet.empresa.com.br/meus contatos.csv\xc2\xa0",
	})
}

func TestFonteDe_CadaBrancoInvisivelDaListaSaiDasDuasPontas(t *testing.T) {
	codigos := []rune{0x00A0, 0x2000, 0x2001, 0x2002, 0x2003, 0x2004, 0x2005, 0x2006, 0x2007, 0x2008, 0x2009, 0x200A,
		0x200B, 0x202F, 0x205F, 0x3000, 0xFEFF}
	for _, codigo := range codigos {
		branco := string(codigo)
		fonte, ok := FonteDe(branco+"https://intranet.empresa.com.br/contatos.csv"+branco+branco, false)
		if !ok {
			t.Errorf("U+%04X: o link não valeu", codigo)
			continue
		}
		if fonte.Endereco != "https://intranet.empresa.com.br/contatos.csv" {
			t.Errorf("U+%04X: endereço %q", codigo, fonte.Endereco)
		}
	}
}

func TestFonteDe_EsquemaEHostSemCaixaCaminhoEConsultaComACaixaDeles(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		{"HTTPS://DOCS.GOOGLE.COM/spreadsheets/d/AbC_Dd/edit#gid=5", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/AbC_Dd/export?format=csv&gid=5"},
		{"Https://Docs.Google.Com/spreadsheets/d/e/2PACX-AbCd/pubhtml?gid=7&single=true", TipoGooglePublicado,
			"https://docs.google.com/spreadsheets/d/e/2PACX-AbCd/pub?output=csv&gid=7&single=true"},
		{"HTTPS://DRIVE.GOOGLE.COM/file/d/AbC_Dd/view?usp=sharing", TipoGoogleDrive,
			"https://drive.google.com/uc?export=download&id=AbC_Dd"},
		{"HTTPS://1DRV.MS/x/s!AbCdEf123", TipoOneDrive, "https://1drv.ms/x/s!AbCdEf123?download=1"},
		{"https://OneDrive.Live.com/Edit?Id=ABC&AuthKey=!XyZ", TipoOneDrive,
			"https://onedrive.live.com/Edit?Id=ABC&AuthKey=!XyZ&download=1"},
		{"Https://EMPRESA-MY.SharePoint.Com/:x:/g/personal/Ana_Empresa_Com/EaBc?E=Xy", TipoSharePoint,
			"https://empresa-my.sharepoint.com/:x:/g/personal/Ana_Empresa_Com/EaBc?E=Xy&download=1"},
		// O nome de um parâmetro também é do link: o "DL" não é o "dl".
		{"HTTPS://WWW.DROPBOX.COM/s/AbC/Contatos.CSV?DL=0", TipoDropbox,
			"https://www.dropbox.com/s/AbC/Contatos.CSV?DL=0&dl=1"},
		{"HTTPS://Intranet.Empresa.com.br/Contatos/Lista.CSV?Token=AbC#Topo", TipoOutro,
			"https://intranet.empresa.com.br/Contatos/Lista.CSV?Token=AbC"},
	})
}

func TestFonteDe_OHostDecideEUmHostSoCasaUmDominioNaFronteiraDeUmNome(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		// Quem compra um nome parecido não é do Google, da Microsoft nem do Dropbox.
		{"https://sharepoint.com.example.org/:x:/s/C/EaB", TipoOutro, "https://sharepoint.com.example.org/:x:/s/C/EaB"},
		{"https://notsharepoint.com/:x:/s/C/EaB", TipoOutro, "https://notsharepoint.com/:x:/s/C/EaB"},
		{"https://empresa.sharepoint.com.br/:x:/s/C/EaB", TipoOutro, "https://empresa.sharepoint.com.br/:x:/s/C/EaB"},
		{"https://docs.google.com.example.org/spreadsheets/d/AbC/edit", TipoOutro,
			"https://docs.google.com.example.org/spreadsheets/d/AbC/edit"},
		{"https://notdocs.google.com/spreadsheets/d/AbC/edit", TipoOutro,
			"https://notdocs.google.com/spreadsheets/d/AbC/edit"},
		{"https://drive.google.com.example.org/file/d/AbC/view", TipoOutro,
			"https://drive.google.com.example.org/file/d/AbC/view"},
		{"https://notdrive.google.com/file/d/AbC/view", TipoOutro, "https://notdrive.google.com/file/d/AbC/view"},
		{"https://dropbox.com.example.org/s/abc/x.csv", TipoOutro, "https://dropbox.com.example.org/s/abc/x.csv"},
		{"https://mydropbox.com/s/abc/x.csv", TipoOutro, "https://mydropbox.com/s/abc/x.csv"},
		{"https://1drv.ms.example.org/x/s!AbC", TipoOutro, "https://1drv.ms.example.org/x/s!AbC"},
		{"https://x1drv.ms/x/s!AbC", TipoOutro, "https://x1drv.ms/x/s!AbC"},
		{"https://live.com/edit?id=1", TipoOutro, "https://live.com/edit?id=1"},
		// O nome do serviço no caminho ou na consulta de outro servidor.
		{"https://example.org/sharepoint.com/x", TipoOutro, "https://example.org/sharepoint.com/x"},
		{"https://example.org/x?u=https://empresa.sharepoint.com/y", TipoOutro,
			"https://example.org/x?u=https://empresa.sharepoint.com/y"},
		// O usuário antes do @ não é o host: o host é o que vem depois.
		{"https://docs.google.com@example.org/spreadsheets/d/AbC/edit", TipoOutro,
			"https://docs.google.com@example.org/spreadsheets/d/AbC/edit"},
		{"https://example.org@docs.google.com/spreadsheets/d/AbC/edit", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/AbC/export?format=csv"},
		// A porta também não é o host. No Google ela sai; nos outros fica como estava.
		{"https://docs.google.com:443/spreadsheets/d/AbC/edit", TipoGoogle,
			"https://docs.google.com/spreadsheets/d/AbC/export?format=csv"},
		{"https://empresa.sharepoint.com:443/:x:/s/C/EaB", TipoSharePoint,
			"https://empresa.sharepoint.com:443/:x:/s/C/EaB?download=1"},
		{"https://Usuario:Senha@Intranet.empresa.com.br:8443/lista.csv", TipoOutro,
			"https://Usuario:Senha@intranet.empresa.com.br:8443/lista.csv"},
	})
}

func TestFonteDe_LinkDoGoogleQueNaoEhDePlanilhaFicaComoEsta(t *testing.T) {
	conferirFontes(t, []linhaDeFonte{
		{"https://docs.google.com/spreadsheets/", TipoOutro, "https://docs.google.com/spreadsheets/"},
		{"https://docs.google.com/spreadsheets/d/", TipoOutro, "https://docs.google.com/spreadsheets/d/"},
		{"https://docs.google.com/spreadsheets/d/e", TipoOutro, "https://docs.google.com/spreadsheets/d/e"},
		{"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/edit", TipoOutro,
			"https://docs.google.com/spreadsheets/d/e/2PACX-1vXyz/edit"},
		{"https://docs.google.com/spreadsheets/d/1Ab%20C/edit", TipoOutro,
			"https://docs.google.com/spreadsheets/d/1Ab%20C/edit"},
		{"https://docs.google.com/spreadsheets/d/../edit", TipoOutro, "https://docs.google.com/spreadsheets/d/../edit"},
		{"https://docs.google.com/spreadsheets/u/x/d/1AbC/edit", TipoOutro,
			"https://docs.google.com/spreadsheets/u/x/d/1AbC/edit"},
	})
}

func TestFonteDe_ModoDeTeste(t *testing.T) {
	validos := []struct{ link, endereco string }{
		{"http://127.0.0.1:8092/contatos.csv", "http://127.0.0.1:8092/contatos.csv"},
		{"http://127.0.0.1/x.csv", "http://127.0.0.1/x.csv"},
		// O fragmento sai, como no outro https.
		{"http://127.0.0.1:8092/contatos.csv#topo", "http://127.0.0.1:8092/contatos.csv"},
		{"HTTP://127.0.0.1:8092/a?b=1", "http://127.0.0.1:8092/a?b=1"},
	}
	for _, v := range validos {
		fonte, ok := FonteDe(v.link, true)
		if !ok || fonte != (Fonte{TipoOutro, v.endereco}) {
			t.Errorf("FonteDe(%q, true) = %v, %v; queria TipoOutro %q", v.link, fonte, ok, v.endereco)
		}
	}
	for _, link := range []string{
		"http://127.0.0.2/x.csv",
		"http://localhost/x.csv",
		"http://exemplo.com.br/x.csv",
		"http://127.0.0.1.exemplo.com.br/x.csv",
		"http://127.0.0.1@exemplo.com.br/x.csv",
		"http://127.0.0.10:8092/x.csv",
	} {
		if fonte, ok := FonteDe(link, true); ok {
			t.Errorf("FonteDe(%q, true) = %v, queria nada", link, fonte)
		}
	}
	// Fora do modo de teste, o http:// nunca vale.
	for _, link := range []string{"http://127.0.0.1:8092/contatos.csv", "http://127.0.0.1/x.csv"} {
		if fonte, ok := FonteDe(link, false); ok {
			t.Errorf("FonteDe(%q, false) = %v, queria nada", link, fonte)
		}
	}
	// No modo de teste, o https continua valendo como sempre.
	fonte, ok := FonteDe("https://intranet.empresa.com.br/contatos.csv", true)
	if !ok || fonte.Tipo != TipoOutro {
		t.Errorf("https no modo de teste: %v, %v", fonte, ok)
	}
}

func TestFonteDe_LinkLongoDemais(t *testing.T) {
	const base = "https://exemplo.com.br/"
	com2048 := base + strings.Repeat("a", 2048-len(base))
	if fonte, ok := FonteDe(com2048, false); !ok || fonte.Endereco != com2048 {
		t.Errorf("o link de 2048 bytes devia valer: %v, %v", len(fonte.Endereco), ok)
	}
	com2049 := com2048 + "a"
	if fonte, ok := FonteDe(com2049, false); ok {
		t.Errorf("o link de 2049 bytes não devia valer: %v", fonte)
	}
	// Os brancos das pontas não contam.
	if _, ok := FonteDe("  "+com2048+"\xc2\xa0\xc2\xa0", false); !ok {
		t.Error("o link de 2048 bytes com brancos nas pontas devia valer")
	}
	// Os 2049 bytes contam depois do LimparBrancos, e valem para o modo de teste também.
	if _, ok := FonteDe(" "+com2049, false); ok {
		t.Error("o link de 2049 bytes com branco na ponta não devia valer")
	}
	local := "http://127.0.0.1:8092/" + strings.Repeat("a", 2049-len("http://127.0.0.1:8092/"))
	if _, ok := FonteDe(local, true); ok {
		t.Error("o link de teste de 2049 bytes não devia valer")
	}
}

func TestLimparBrancos(t *testing.T) {
	casos := []struct{ entrada, esperado string }{
		{"", ""},
		{"  a b \t\r\n", "a b"},
		{"\u00a0\u200b a \u3000\ufeff", "a"},
		{"a\u00a0b", "a\u00a0b"},
		{"\xff a \xff", "\xff a \xff"},
	}
	for _, c := range casos {
		if resultado := LimparBrancos(c.entrada); resultado != c.esperado {
			t.Errorf("LimparBrancos(%q) = %q, queria %q", c.entrada, resultado, c.esperado)
		}
	}
}

func TestNomeDoTipo(t *testing.T) {
	casos := map[Tipo]string{
		TipoGoogle:          "Google Planilhas",
		TipoGooglePublicado: "Google Planilhas (publicada)",
		TipoGoogleDrive:     "Google Drive",
		TipoOneDrive:        "OneDrive",
		TipoSharePoint:      "SharePoint",
		TipoDropbox:         "Dropbox",
		TipoOutro:           "outro site",
	}
	for tipo, nome := range casos {
		if resultado := NomeDoTipo(tipo); resultado != nome {
			t.Errorf("NomeDoTipo(%d) = %q, queria %q", tipo, resultado, nome)
		}
	}
}

// ================================================================ ResultadoHTTP

func TestResultadoHTTP_Um200ComCorpoQueNaoEPaginaEBoa(t *testing.T) {
	corpos := [][]byte{
		[]byte("Nome;Numero\n"),
		// Os bytes passam como vieram: um .xlsx tem NULs e não é texto.
		[]byte("PK\x03\x04\x14\x00\x00\x00\x08\x00"),
		// Sem corpo, a leitura da planilha é que diz que não é planilha.
		{},
		nil,
	}
	for _, corpo := range corpos {
		if resultado := ResultadoHTTP(200, false, false, corpo); resultado != BuscaBoa {
			t.Errorf("corpo %q: %v, queria BuscaBoa", corpo, resultado)
		}
	}
}

func TestResultadoHTTP_SoOComecoDoCorpoDizQueEPagina(t *testing.T) {
	planilhas := []string{
		"Nome;Numero\nAna;2002\n",
		"\xef\xbb\xbfNome;N\xc3\xbamero\r\nAna;2002\r\n",
		"Nome;Numero\n<html>;2002\n",
		"<Nome>;Numero\n",
		"html;2002\n",
		"<!-- sem fim",
		"<!-- um -->Nome;Numero\n",
	}
	for _, planilha := range planilhas {
		if resultado := ResultadoHTTP(200, false, false, []byte(planilha)); resultado != BuscaBoa {
			t.Errorf("corpo %q: %v, queria BuscaBoa", planilha, resultado)
		}
	}
}

func TestResultadoHTTP_Um200ComUmaPaginaWebEUmLinkFechado(t *testing.T) {
	paginas := []string{
		"<!DOCTYPE html><html><head><title>Sign in</title></head><body></body></html>",
		"  <html>",
		"\r\n\t <!doctype HTML PUBLIC \"-//W3C//DTD HTML 4.01//EN\">",
		"<HTML lang=\"pt-BR\">",
		"\xef\xbb\xbf<!DOCTYPE html>",
		// A página de entrar da Microsoft começa com um comentário.
		"<!-- Copyright (C) Microsoft Corporation. All rights reserved. -->\r\n<!DOCTYPE html>\r\n<html dir=\"ltr\">",
		"<!-- um -->  <!-- dois --><html>",
	}
	for _, pagina := range paginas {
		if resultado := ResultadoHTTP(200, false, false, []byte(pagina)); resultado != BuscaFechada {
			t.Errorf("corpo %q: %v, queria BuscaFechada", pagina, resultado)
		}
	}
}

func TestResultadoHTTP_401403E404SaoLinkFechado(t *testing.T) {
	for _, status := range []int{401, 403, 404} {
		for _, corpo := range []string{"", "<html>Not found</html>", "Nome;Numero\n"} {
			if resultado := ResultadoHTTP(status, false, false, []byte(corpo)); resultado != BuscaFechada {
				t.Errorf("status %d, corpo %q: %v, queria BuscaFechada", status, corpo, resultado)
			}
		}
	}
}

func TestResultadoHTTP_ErroDoServidorErroDeRedeEOutroStatusSaoSemConexao(t *testing.T) {
	for _, status := range []int{500, 502, 503, 504, 599} {
		if resultado := ResultadoHTTP(status, false, false, []byte("<html>Erro</html>")); resultado != BuscaSemConexao {
			t.Errorf("status %d: %v, queria BuscaSemConexao", status, resultado)
		}
	}
	// Sem resposta: o status não diz nada.
	for _, status := range []int{0, 200, 404} {
		if resultado := ResultadoHTTP(status, true, false, []byte("Nome;Numero\n")); resultado != BuscaSemConexao {
			t.Errorf("sem rede, status %d: %v, queria BuscaSemConexao", status, resultado)
		}
	}
	// Os outros: o redirecionamento que não foi seguido, o que não existe mais, o limite de pedidos...
	for _, status := range []int{0, 204, 206, 301, 302, 304, 400, 410, 429} {
		if resultado := ResultadoHTTP(status, false, false, []byte("Nome;Numero\n")); resultado != BuscaSemConexao {
			t.Errorf("status %d: %v, queria BuscaSemConexao", status, resultado)
		}
	}
}

func TestResultadoHTTP_CorpoAlemDoLimiteEGrandeDemais(t *testing.T) {
	// O corpo cortado no limite não se julga: nem página, nem bytes.
	for _, corpo := range []string{"", "<!DOCTYPE html>", "Nome;Numero\n"} {
		if resultado := ResultadoHTTP(200, false, true, []byte(corpo)); resultado != BuscaGrande {
			t.Errorf("corpo %q: %v, queria BuscaGrande", corpo, resultado)
		}
	}
	// Sem status (a busca parou no limite antes de ler o cabeçalho) ainda é grande demais.
	if resultado := ResultadoHTTP(0, false, true, nil); resultado != BuscaGrande {
		t.Errorf("status 0: %v, queria BuscaGrande", resultado)
	}
	// A página de erro grande de um link fechado ou de um servidor fora do ar diz o que o status diz.
	if resultado := ResultadoHTTP(404, false, true, nil); resultado != BuscaFechada {
		t.Errorf("404 grande: %v, queria BuscaFechada", resultado)
	}
	if resultado := ResultadoHTTP(403, false, true, nil); resultado != BuscaFechada {
		t.Errorf("403 grande: %v, queria BuscaFechada", resultado)
	}
	if resultado := ResultadoHTTP(503, false, true, nil); resultado != BuscaSemConexao {
		t.Errorf("503 grande: %v, queria BuscaSemConexao", resultado)
	}
	// E sem rede não há o que medir.
	if resultado := ResultadoHTTP(200, true, true, nil); resultado != BuscaSemConexao {
		t.Errorf("sem rede e grande: %v, queria BuscaSemConexao", resultado)
	}
}
