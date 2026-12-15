#!/usr/bin/env bash
# Gera dist/AumentarVolume.apk sem Android Studio, com as mesmas ferramentas do app Caixa do Mês.
# Precisa de: Java (JDK 17+), python3, curl, unzip, zip.
set -euo pipefail
cd "$(dirname "$0")"

VERSAO_CODIGO=10
VERSAO_NOME=1.9
SENHA=aumentarvolume   # senha da chave de assinatura em aumentar-volume.p12

FER=../android/.ferramentas
OUT=build
DIST=../dist
mkdir -p "$FER" "$DIST"

baixar() { [ -s "$FER/$1" ] || curl -fsSL -o "$FER/$1" "$2"; }
baixar bundletool.jar https://github.com/google/bundletool/releases/download/1.17.2/bundletool-all-1.17.2.jar
baixar android.jar https://raw.githubusercontent.com/Sable/android-platforms/master/android-33/android.jar
baixar dx.jar https://repo1.maven.org/maven2/com/jakewharton/android/repackaged/dalvik-dx/16.0.1/dalvik-dx-16.0.1.jar
if [ ! -x "$FER/aapt2" ]; then
  unzip -p "$FER/bundletool.jar" linux/aapt2 > "$FER/aapt2"
  chmod +x "$FER/aapt2"
fi

if [ ! -f aumentar-volume.p12 ]; then
  keytool -genkeypair -keystore aumentar-volume.p12 -storetype PKCS12 -alias volume \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Aumentar Volume" \
    -storepass "$SENHA" -keypass "$SENHA"
fi

rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/assina"

"$FER/aapt2" compile --dir res -o "$OUT/res/"
"$FER/aapt2" link -o "$OUT/base.apk" -I "$FER/android.jar" \
  --manifest AndroidManifest.xml --java "$OUT/gen" \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code "$VERSAO_CODIGO" --version-name "$VERSAO_NOME" \
  "$OUT"/res/*.flat

javac -nowarn -source 8 -target 8 -bootclasspath "$FER/android.jar" -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java') 2>&1 | grep -v 'warning: \[options\]' || true
[ -f "$OUT/classes/br/aumentarvolume/app/MainActivity.class" ] || { echo "Erro ao compilar o Java"; exit 1; }
java -cp "$FER/dx.jar" com.android.dx.command.Main --dex --min-sdk-version=24 \
  --output="$OUT/classes.dex" "$OUT/classes"
(cd "$OUT" && zip -q base.apk classes.dex)
python3 ../android/alinhar.py "$OUT/base.apk" "$OUT/alinhado.apk"

javac -nowarn -cp "$FER/bundletool.jar" -d "$OUT/assina" ../android/Assina.java
java -cp "$FER/bundletool.jar:$OUT/assina" Assina aumentar-volume.p12 "$SENHA" "$OUT/alinhado.apk" "$DIST/AumentarVolume.apk"
python3 ../android/alinhar.py --conferir "$DIST/AumentarVolume.apk"
echo "Pronto: dist/AumentarVolume.apk"
