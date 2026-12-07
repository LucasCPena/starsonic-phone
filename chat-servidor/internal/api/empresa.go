package api

import (
	"bytes"
	"compress/gzip"
	"encoding/json"
	"net/http"
	"strconv"
	"strings"
)

// corpoSemLista é o que o aparelho recebe quando a empresa não tem lista: sem link, ou sem nenhuma leitura boa.
const corpoSemLista = `{"versao":"","lidaEm":0,"contatos":[]}`

// GET /api/v1/empresa/contatos: a última lista de contatos da empresa do aparelho. Não precisa de pessoa.
//
// O corpo é montado em volta do JSON guardado, sem decodificar e codificar de novo. Com lista, o ETag (a versão) e o
// Lista-Lida-Em (a hora da última leitura boa, em ms) vão no 200 e no 304: cada leitura boa muda a hora, mesmo quando a
// lista, e o ETag, ficam os mesmos. Nada da lista (nome, número, observação) vai ao log nem a uma mensagem de erro.
func (s *servidor) contatosDaEmpresa(w http.ResponseWriter, r *http.Request) {
	_, emp := computadorDe(r)
	lista, tem, err := s.banco.ListaDaEmpresa(r.Context(), emp.ID)
	if err != nil {
		erroServidor(w, err)
		return
	}
	corpo := corpoSemLista
	etag, lidaEm := "", ""
	if tem && lista.Versao != "" {
		etag = `"` + lista.Versao + `"`
		lidaEm = strconv.FormatInt(lista.LidaEm, 10)
		versao, _ := json.Marshal(lista.Versao)
		corpo = `{"versao":` + string(versao) + `,"lidaEm":` + lidaEm + `,"contatos":` + lista.Contatos + `}`
	}
	w.Header().Set("Cache-Control", "private, no-cache")
	if etag != "" {
		w.Header().Set("ETag", etag)
		w.Header().Set("Lista-Lida-Em", lidaEm)
		if casaComETag(r.Header.Get("If-None-Match"), etag) {
			w.WriteHeader(http.StatusNotModified)
			return
		}
	}
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("X-Content-Type-Options", "nosniff")
	dados := []byte(corpo + "\n")
	if aceitaGzip(r.Header.Get("Accept-Encoding")) {
		var buf bytes.Buffer
		zw := gzip.NewWriter(&buf)
		zw.Write(dados)
		zw.Close()
		dados = buf.Bytes()
		w.Header().Set("Content-Encoding", "gzip")
		w.Header().Add("Vary", "Accept-Encoding")
	}
	w.WriteHeader(http.StatusOK)
	w.Write(dados)
}

// casaComETag diz se o If-None-Match tem o etag (sem o W/) ou é o "*".
func casaComETag(cabecalho, etag string) bool {
	for _, e := range strings.Split(cabecalho, ",") {
		e = strings.TrimSpace(e)
		if e == "*" || strings.TrimPrefix(e, "W/") == etag {
			return true
		}
	}
	return false
}

// aceitaGzip diz se o Accept-Encoding tem o gzip com q diferente de 0.
func aceitaGzip(cabecalho string) bool {
	for _, item := range strings.Split(cabecalho, ",") {
		partes := strings.Split(item, ";")
		if !strings.EqualFold(strings.TrimSpace(partes[0]), "gzip") {
			continue
		}
		for _, p := range partes[1:] {
			p = strings.TrimSpace(p)
			if len(p) > 2 && (p[0] == 'q' || p[0] == 'Q') && p[1] == '=' {
				if q, err := strconv.ParseFloat(p[2:], 64); err == nil && q == 0 {
					return false
				}
			}
		}
		return true
	}
	return false
}
