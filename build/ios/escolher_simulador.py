#!/usr/bin/env python3
"""O simulador dos testes do iPhone, pelo texto do `xcodebuild -showdestinations` do Xcode da vez.

Vale só um destino da lista dos disponíveis (os "Ineligible destinations" ficam de fora) com a plataforma
"iOS Simulator", o OS e o nome começando por "iPhone" (os "Any ..." não têm o OS; os iPad e os com erro não valem). O
escolhido é o de OS mais alto; no empate, o da arquitetura da máquina (arm64 no Mac com chip da Apple, x86_64 no Mac
Intel); depois, o primeiro da lista.

Uso: xcodebuild ... -showdestinations | escolher_simulador.py
     escreve "platform=iOS Simulator,id=<id>"; sem um iPhone, sai com o código 1.
"""
import platform
import re
import sys

_DESTINO = re.compile(r"\{\s*(.*?)\s*\}")
_CAMPO = re.compile(r"(\w+):(.*?)(?=,\s*\w+:|$)")


def _campos(texto):
    return {chave: valor.strip() for chave, valor in _CAMPO.findall(texto)}


def _versao(texto):
    partes = []
    for parte in texto.split("."):
        if not parte.isdigit():
            break
        partes.append(int(parte))
    return tuple(partes)


def escolher(texto, arquitetura):
    """O destino do xcodebuild (platform=iOS Simulator,id=...), ou None sem um simulador de iPhone."""
    candidatos = []
    for indice, linha in enumerate(texto.splitlines()):
        if "Ineligible destinations" in linha:
            break
        encontrado = _DESTINO.search(linha)
        if not encontrado:
            continue
        campos = _campos(encontrado.group(1))
        if campos.get("platform") != "iOS Simulator" or "OS" not in campos or "error" in campos:
            continue
        if not campos.get("name", "").startswith("iPhone") or not campos.get("id"):
            continue
        candidatos.append((_versao(campos["OS"]), campos.get("arch") == arquitetura, -indice, campos["id"]))
    if not candidatos:
        return None
    return "platform=iOS Simulator,id=%s" % max(candidatos)[3]


def main():
    destino = escolher(sys.stdin.read(), platform.machine())
    if not destino:
        print("nenhum simulador de iPhone para este Xcode", file=sys.stderr)
        return 1
    print(destino)
    return 0


if __name__ == "__main__":
    sys.exit(main())
