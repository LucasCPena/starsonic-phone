#!/usr/bin/env python3
"""Confere o AAB da loja (Google Play) do Starsonic Phone antes de publicar. É o par do check_apk.py: o mesmo formato
de saída e os mesmos códigos, lendo o próprio AAB (um zip com o módulo base/).

- Bibliotecas: base/lib/<abi>/libstarsonic.so, liboboe.so e libc++_shared.so em cada ABI pedida, e nenhuma outra ABI;
  16 KB nas de 64 bits (sem o deslocamento no zip, que é da Play ao gerar os APKs); nenhum "MicroSIP"; e o perfil
  (base/assets/perfil.ini) com a seção [conta] e sem comentários.
- O manifesto (`bundletool dump manifest`, lido como XML): o pacote; versionName e versionCode da versão
  (version_code.py); minSdkVersion 28; targetSdkVersion 36; as permissões exatamente as de PERMISSIONS_LOJA (sem a
  de instalar apps); sem android:debuggable="true", sem networkSecurityConfig nem usesCleartextTraffic; e nenhum
  componente (activity, service, receiver, provider) do pacote br.com.starsonic.phone.update (o atualizador é só do sabor link).
- A assinatura: `keytool -printcert -jarfile` com um assinante só, com o certificado do SHA-256 de --cert-sha256
  (o da chave de upload), e `jarsigner -verify` dizendo "jar verified." (os avisos de cadeia e de validade não contam).
- Os símbolos: o mapa do R8 (BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map) e a tabela de símbolos
  da libstarsonic.so de cada ABI (BUNDLE-METADATA/com.android.tools.build.debugsymbols/<abi>/), para a Play
  desofuscar os erros.
- Com --nm: a libstarsonic.so de cada ABI só exporta o JNI. Com --dexdump: o que o R8 precisa manter (KEPT_COMUM)
  nos base/dex/classes*.dex, nenhuma classe do atualizador e, com --nm também, a função da ponte de cada native.

Uso: check_aab.py AAB --version VERSAO --cert-sha256 ARQ --bundletool JAR [--java BIN] [--keytool BIN]
                  [--jarsigner BIN] [--abis ABI...] [--nm BIN] [--dexdump BIN]
  --abis  padrão: arm64-v8a armeabi-v7a x86_64 (também separadas por vírgula)
  --bundletool  o bundletool-all-<versão>.jar (build/android/baixar-bundletool.sh baixa o da versão fixada)
Código 0 = tudo certo; 1 = algum problema (todos são listados); 2 = uso (argumentos, AAB ou arquivo do certificado).
No GitHub Actions, cada problema também vira uma anotação, e o resumo do que passou, um aviso.
"""
import argparse
import os
import re
import sys
import tempfile
import xml.etree.ElementTree as ElementTree
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))   # os módulos ao lado, também com python3 -I

import check_apk  # noqa: E402
import version_code  # noqa: E402

ANDROID = "{http://schemas.android.com/apk/res/android}"
PREFIX = "base/"
PROFILE = PREFIX + check_apk.PROFILE
DEX = re.compile(r"base/dex/classes\d*\.dex")
UPDATE_NAME = check_apk.UPDATE_PACKAGE[1:].replace("/", ".")   # br.com.starsonic.phone.update.
R8_MAP = "BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map"
SYMBOLS = "BUNDLE-METADATA/com.android.tools.build.debugsymbols/%s/libstarsonic.so.%s"
SYMBOL_KINDS = ("sym", "dbg")   # o AGP escreve .so.sym para SYMBOL_TABLE e .so.dbg para FULL
COMPONENTS = ("activity", "activity-alias", "service", "receiver", "provider")
# keytool e jarsigner traduzem as mensagens: em inglês, a conferência não depende do idioma do computador.
LOCALE = ("-J-Duser.language=en", "-J-Duser.country=US")
_PERMISSION_TAG = re.compile(r"uses-permission(?:-sdk-\d+)?")
_SIGNER = re.compile(r"^Signer #(\d+):\s*$")
_CERTIFICATE = re.compile(r"^Certificate #(\d+):\s*$")
_SHA256 = re.compile(r"^\s*SHA256:\s*([0-9A-Fa-f:]+)\s*$")


def check_manifest(text, version):
    """O `bundletool dump manifest`: pacote, versão, SDKs, permissões, debuggable, HTTP sem TLS e o atualizador."""
    try:
        root = ElementTree.fromstring(text.strip())
    except ElementTree.ParseError as error:
        return ["o bundletool dump manifest não mostrou o manifesto em XML (%s): %s"
                % (error, check_apk._tail(text) or "saída vazia")]
    if root.tag != "manifest":
        return ["o bundletool dump manifest não mostrou o manifesto (a raiz é <%s>)" % root.tag]
    errors = []
    package = root.get("package", "")
    expected = {"package": (root.get("package"), check_apk.PACKAGE),
                "versionName": (root.get(ANDROID + "versionName"), version),
                "versionCode": (root.get(ANDROID + "versionCode"), str(version_code.version_code(version)))}
    for key, (found, wanted) in expected.items():
        if found != wanted:
            errors.append("manifesto: %s='%s' (esperado '%s')" % (key, found or "", wanted))
    sdk = root.find("uses-sdk")
    for attribute, wanted in (("minSdkVersion", check_apk.MIN_SDK), ("targetSdkVersion", check_apk.TARGET_SDK)):
        found = sdk.get(ANDROID + attribute) if sdk is not None else None
        if found != wanted:
            errors.append("manifesto: %s='%s' (esperado '%s')" % (attribute, found or "", wanted))
    requested = {item.get(ANDROID + "name", "") for item in root if _PERMISSION_TAG.fullmatch(item.tag)}
    missing = sorted(check_apk.PERMISSIONS_LOJA - requested)
    extra = sorted(requested - check_apk.PERMISSIONS_LOJA)
    if missing or extra:
        parts = (["falta(m) %s" % ", ".join(missing)] if missing else []) + \
                (["sobra(m) %s (permissão nova: só com a lista do check_apk.py)" % ", ".join(extra)] if extra else [])
        errors.append("as permissões do AAB (uses-permission) não são as esperadas: %s" % "; ".join(parts))
    application = root.find("application")
    if application is None:
        errors.append("o manifesto não tem <application>")
        return errors
    if application.get(ANDROID + "debuggable") == "true":
        errors.append('o AAB de publicação está marcado como android:debuggable="true"')
    for attribute in ("networkSecurityConfig", "usesCleartextTraffic"):
        if application.get(ANDROID + attribute) is not None:
            errors.append("o manifesto do AAB de publicação tem %s (o HTTP sem TLS é só do build de debug)" % attribute)
    for kind in COMPONENTS:
        for component in application.findall(kind):
            name = component.get(ANDROID + "name", "")
            if name.startswith("."):
                name = package + name
            elif "." not in name:
                name = package + "." + name
            if name.startswith(UPDATE_NAME):
                errors.append("o manifesto tem o componente %s (%s) do atualizador; a loja não leva o atualizador"
                              % (name, kind))
    return errors


def check_signer(text, expected):
    """O `keytool -printcert -jarfile`: um assinante só, e o SHA-256 do certificado dele (o primeiro da cadeia dele)."""
    signers = []   # o SHA-256 do primeiro certificado de cada assinante
    certificate = 0
    for line in text.splitlines():
        if _SIGNER.match(line):
            signers.append(None)
            certificate = 0
        elif _CERTIFICATE.match(line):
            certificate += 1
        elif signers and certificate == 1 and signers[-1] is None and _SHA256.match(line):
            signers[-1] = _SHA256.match(line).group(1).replace(":", "").lower()
    if not signers:
        return ["o keytool não mostrou o assinante do AAB (%s)" % (check_apk._tail(text) or "saída vazia")]
    if len(signers) > 1:
        return ["o AAB tem %d assinantes (%s); esperado um só, com o certificado %s"
                % (len(signers), ", ".join(item or "?" for item in signers), expected)]
    if signers[0] is None:
        return ["o keytool não mostrou o SHA-256 do certificado do AAB (%s)" % check_apk._tail(text)]
    if signers[0] != expected:
        return ["o AAB foi assinado com o certificado SHA-256 %s, e não com o esperado (%s)" % (signers[0], expected)]
    return []


def check_jarsigner(text):
    """O `jarsigner -verify`: "jar verified." (os avisos depois dele não contam; o código de saída não diz nada)."""
    if any(line.strip() == "jar verified." for line in text.splitlines()):
        return []
    return ["o jarsigner -verify não disse \"jar verified.\" (%s)" % (check_apk._tail(text) or "saída vazia")]


def check_symbols(aab, abis):
    """O mapa do R8 e a tabela de símbolos da libstarsonic.so de cada ABI, em BUNDLE-METADATA."""
    names = set(aab.namelist())
    errors = []
    if R8_MAP not in names:
        errors.append("o AAB não traz %s (o mapa do R8, para a Play desofuscar os erros)" % R8_MAP)
    for abi in abis:
        if not any(SYMBOLS % (abi, kind) in names for kind in SYMBOL_KINDS):
            errors.append("o AAB não traz os símbolos da libstarsonic.so de %s (%s)"
                          % (abi, " ou ".join(SYMBOLS % (abi, kind) for kind in SYMBOL_KINDS)))
    return errors


def _annotation(kind, text):
    text = text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
    return "::%s title=check_aab::%s" % (kind, text)


def _check(aab, args, abis, expected, notes):
    problems = []
    problems += check_apk.check_libraries(aab, abis, prefix=PREFIX, what="AAB")
    problems += check_apk.check_alignment(aab, prefix=PREFIX, zip_offsets=False)
    problems += check_apk.check_forbidden_text(aab, what="AAB")
    problems += check_apk.check_profile(aab, name=PROFILE, what="AAB")
    problems += check_symbols(aab, abis)
    text = check_apk._run(problems, "bundletool dump manifest",
                          [args.java, "-jar", args.bundletool, "dump", "manifest", "--bundle=" + args.aab])
    if text is not None:
        problems += check_manifest(text, args.version)
    text = check_apk._run(problems, "keytool -printcert",
                          [args.keytool, *LOCALE, "-printcert", "-jarfile", args.aab])
    if text is not None:
        problems += check_signer(text, expected)
    text = check_apk._run(problems, "jarsigner -verify", [args.jarsigner, *LOCALE, "-verify", args.aab])
    if text is not None:
        problems += check_jarsigner(text)
    names = aab.namelist()
    with tempfile.TemporaryDirectory() as tmp:
        exports = None
        if args.nm:
            exports = {}
            for abi in abis:
                name = "%slib/%s/libstarsonic.so" % (PREFIX, abi)
                if name not in names:
                    continue   # check_libraries já reclamou
                output = check_apk._run(problems, "nm (%s)" % abi,
                                        [args.nm, "-D", "--defined-only", check_apk._extract(aab, name, tmp)])
                if output is not None:
                    symbols = check_apk.parse_nm(output)
                    problems += check_apk.check_exports(symbols, abi)
                    exports[abi] = symbols
            notes.append("a libstarsonic.so só exporta o JNI em %s" % ", ".join(exports))
        if args.dexdump:
            dex = [check_apk._extract(aab, name, tmp) for name in sorted(names) if DEX.fullmatch(name)]
            if not dex:
                problems.append("o AAB não traz base/dex/classes.dex")
            else:
                classes = check_apk._run_dexdump(problems, args.dexdump, dex)
                if classes is not None:
                    problems += check_apk.check_dex(classes, exports, check_apk.KEPT_COMUM, check_apk.UPDATE_PACKAGE)
                    notes.append(check_apk.describe_dex(classes, exports, check_apk.KEPT_COMUM))
    return problems


def main(argv):
    parser = argparse.ArgumentParser(description="Confere o AAB da loja do Starsonic Phone antes de publicar.")
    parser.add_argument("aab")
    parser.add_argument("--version", required=True, help="X.Y.Z ou X.Y.Z-rc.N (versionName; o versionCode sai dela)")
    parser.add_argument("--cert-sha256", required=True, help="arquivo com o SHA-256 do certificado esperado")
    parser.add_argument("--bundletool", required=True, help="o bundletool-all-<versão>.jar")
    parser.add_argument("--java", default="java")
    parser.add_argument("--keytool", default="keytool")
    parser.add_argument("--jarsigner", default="jarsigner")
    parser.add_argument("--abis", nargs="+", default=list(check_apk.ABIS))
    parser.add_argument("--nm", help="llvm-nm (os símbolos exportados da libstarsonic.so)")
    parser.add_argument("--dexdump", help="dexdump (o que o R8 precisa manter no dex)")
    args = parser.parse_args(argv)
    abis = [abi for value in args.abis for abi in value.split(",") if abi]
    try:
        code = version_code.version_code(args.version)
        expected = check_apk.read_expected_sha256(args.cert_sha256)
        aab = zipfile.ZipFile(args.aab)
    except (ValueError, OSError, zipfile.BadZipFile) as error:
        print("check_aab: %s" % error, file=sys.stderr)
        return 2
    notes = []
    with aab:
        problems = _check(aab, args, abis, expected, notes)
        libraries = sum(1 for name in aab.namelist() if name.startswith(PREFIX + "lib/") and name.endswith(".so"))
    actions = os.environ.get("GITHUB_ACTIONS") == "true"
    if problems:
        for problem in problems:
            print("check_aab: %s" % problem, file=sys.stderr)
            if actions:
                print(_annotation("error", problem))
        print("check_aab: %d problema(s) em %s" % (len(problems), args.aab), file=sys.stderr)
        return 1
    summary = ("%s: %s %s (versionCode %d), ABIs %s, %d bibliotecas .so (16 KB nas de 64 bits), sem %s, sem a "
               "permissão de instalar apps nem o atualizador, mapa do R8 e símbolos nativos, um assinante com o "
               "certificado SHA-256 %s" % (os.path.basename(args.aab), check_apk.PACKAGE, args.version, code,
                                           ", ".join(abis), libraries, check_apk.FORBIDDEN, expected))
    summary = "; ".join([summary] + notes)
    print("ok: " + summary)
    if actions:
        print(_annotation("notice", summary))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
