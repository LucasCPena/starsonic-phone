#!/usr/bin/env python3
"""As bibliotecas do iPhone: o que os scripts de build/ios leem do build/deps.lock, e a conferência dos módulos.

- A libre, o baresip e a libg722 são os da chave "baresip" (os commits do motor testado no Linux); o Opus e o resto
  vêm da chave "ios".
- Os módulos do baresip do iPhone são os do Linux ("baresip.modules") e depois os só do iPhone ("ios.modules").
- A conferência lê o nm de um libstarsonic-deps.a: cada módulo é um símbolo exports_<nome> definido (o nm do Mac põe o
  sublinhado na frente). Falta um módulo, ou sobra um que não está no deps.lock (o g722, sob a LGPL da spandsp, por
  exemplo): é um problema.

Uso (com o build/deps.lock do repositório):
  deps_ios.py valor <chave>...                    o valor (uma lista sai um item por linha)
  deps_ios.py modulos                             os módulos do baresip do iPhone, um por linha
  deps_ios.py fontes                              "nome repo commit" de cada fonte, uma por linha
  deps_ios.py conferir-modulos <arquivo do nm>    código 1 com um problema por linha
  deps_ios.py ferramenta <nome> [arquitetura]     "url sha256" (o node pede arm64 ou x64)
"""
import json
import pathlib
import re
import sys

LOCK = pathlib.Path(__file__).resolve().parents[1] / "deps.lock"

# "<endereço> <tipo> <nome>" ou, num símbolo só usado, "<espaços> U <nome>".
_SIMBOLO = re.compile(r"^\s*(?:[0-9a-fA-F]+\s+)?([A-Za-z])\s+_?exports_([A-Za-z0-9_]+)\s*$")


def ler_lock(caminho=LOCK):
    return json.loads(pathlib.Path(caminho).read_text(encoding="utf-8"))


def modulos(lock):
    """Os módulos do baresip do iPhone: os do Linux e depois os só do iPhone."""
    return list(lock["baresip"]["modules"]) + list(lock["ios"]["modules"])


def fontes(lock):
    """(nome, repo, commit) das fontes que o build-deps.sh busca, na ordem em que ele as compila."""
    baresip = lock["baresip"]
    lista = [(nome, baresip[nome]["repo"], baresip[nome]["commit"]) for nome in ("re", "baresip", "libg722")]
    opus = lock["ios"]["opus"]
    lista.append(("opus", opus["repo"], opus["commit"]))
    return lista


def conferir_modulos(texto_do_nm, esperados):
    """Os problemas da lista de módulos do arquivo, em português; vazia quando confere."""
    achados = []
    for linha in texto_do_nm.splitlines():
        encontrado = _SIMBOLO.match(linha)
        if not encontrado or encontrado.group(1) in ("U", "u"):
            continue
        nome = encontrado.group(2)
        if nome not in achados:
            achados.append(nome)
    problemas = ["falta o módulo %s" % nome for nome in esperados if nome not in achados]
    problemas += ["sobra o módulo %s, que não está no build/deps.lock" % nome for nome in achados
                  if nome not in esperados]
    return problemas


def ferramenta(lock, nome, arquitetura):
    """(url, sha256) da ferramenta do Mac. KeyError para um nome ou uma arquitetura que não existem."""
    item = lock["ios"]["ferramentas"][nome]
    if "url" not in item:
        if arquitetura is None:
            raise KeyError("%s pede a arquitetura (arm64 ou x64)" % nome)
        item = item[arquitetura]
    return item["url"], item["sha256"]


def _valor(lock, chaves):
    no = lock
    for chave in chaves:
        no = no[chave]
    return "\n".join(no) if isinstance(no, list) else str(no)


def main(argv):
    if not argv:
        print(__doc__.strip(), file=sys.stderr)
        return 2
    lock = ler_lock()
    comando, argumentos = argv[0], argv[1:]
    try:
        if comando == "valor" and argumentos:
            print(_valor(lock, argumentos))
        elif comando == "modulos" and not argumentos:
            print("\n".join(modulos(lock)))
        elif comando == "fontes" and not argumentos:
            for nome, repo, commit in fontes(lock):
                print("%s %s %s" % (nome, repo, commit))
        elif comando == "conferir-modulos" and len(argumentos) == 1:
            texto = pathlib.Path(argumentos[0]).read_text(encoding="utf-8", errors="replace")
            problemas = conferir_modulos(texto, modulos(lock))
            for problema in problemas:
                print(problema)
            return 1 if problemas else 0
        elif comando == "ferramenta" and len(argumentos) in (1, 2):
            url, sha256 = ferramenta(lock, argumentos[0], argumentos[1] if len(argumentos) == 2 else None)
            print("%s %s" % (url, sha256))
        else:
            print(__doc__.strip(), file=sys.stderr)
            return 2
    except KeyError as erro:
        print("deps_ios: chave que não existe no build/deps.lock: %s" % erro, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
