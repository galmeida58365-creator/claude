#!/usr/bin/env bash
# Gera baixar-instagram/dist/BaixarInstagram.apk, sem Android Studio.
# Precisa de: Java (JDK 17+), python3, curl, unzip, zip.
# Usa o alinhar.py e o Assina.java do app Caixa do Mês (pasta android/ na raiz).
set -euo pipefail
cd "$(dirname "$0")"

VERSAO_CODIGO=2
VERSAO_NOME=1.1

# Assina com a mesma chave do Baixar TikTok (apps diferentes podem ter a mesma chave).
# A chave não vai para o repositório: a cópia está no backup do Google Drive
# (pasta claude/Baixar TikTok, baixar-tiktok-backup-2026-11-28.zip).
CHAVE=../../baixar-tiktok/android/baixar-tiktok.p12
SENHA=baixartiktok

COMUM=../../android
FER=.ferramentas
OUT=build
DIST=../dist
mkdir -p "$FER" "$DIST"

if [ ! -f "$CHAVE" ]; then
  echo "Falta a chave de assinatura: $CHAVE" >&2
  echo "Pegue o baixar-tiktok.p12 do backup do Drive e coloque em baixar-tiktok/android/." >&2
  echo "(Sem ela, um APK novo não instala por cima do que já está no celular.)" >&2
  exit 1
fi

baixar() { [ -s "$FER/$1" ] || curl -fsSL -o "$FER/$1" "$2"; }
baixar bundletool.jar https://github.com/google/bundletool/releases/download/1.17.2/bundletool-all-1.17.2.jar
baixar android.jar https://raw.githubusercontent.com/Sable/android-platforms/master/android-33/android.jar
baixar dx.jar https://repo1.maven.org/maven2/com/jakewharton/android/repackaged/dalvik-dx/16.0.1/dalvik-dx-16.0.1.jar
if [ ! -x "$FER/aapt2" ]; then
  unzip -p "$FER/bundletool.jar" linux/aapt2 > "$FER/aapt2"
  chmod +x "$FER/aapt2"
fi

rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/assina"

"$FER/aapt2" compile --dir res -o "$OUT/res/"
"$FER/aapt2" link -o "$OUT/base.apk" -I "$FER/android.jar" \
  --manifest AndroidManifest.xml --java "$OUT/gen" -A assets \
  --min-sdk-version 29 --target-sdk-version 34 \
  --version-code "$VERSAO_CODIGO" --version-name "$VERSAO_NOME" \
  "$OUT"/res/*.flat

javac -Xlint:-options -source 8 -target 8 -bootclasspath "$FER/android.jar" -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java')
java -cp "$FER/dx.jar" com.android.dx.command.Main --dex --min-sdk-version=26 \
  --output="$OUT/classes.dex" "$OUT/classes"
(cd "$OUT" && zip -q base.apk classes.dex)
python3 "$COMUM/alinhar.py" "$OUT/base.apk" "$OUT/alinhado.apk"

javac -nowarn -cp "$FER/bundletool.jar" -d "$OUT/assina" "$COMUM/Assina.java"
java -cp "$FER/bundletool.jar:$OUT/assina" Assina "$CHAVE" "$SENHA" "$OUT/alinhado.apk" "$DIST/BaixarInstagram.apk"
python3 "$COMUM/alinhar.py" --conferir "$DIST/BaixarInstagram.apk"
echo "Pronto: baixar-instagram/dist/BaixarInstagram.apk"
