#!/usr/bin/env bash
# Gera dist/Controle.apk (LG, Samsung e HTV num app só) sem Android Studio.
# Precisa de: Java (JDK 17+), python3, curl, unzip, zip.
# Usa o alinhador e o assinador do app Caixa do Mês (../../android).
set -euo pipefail
cd "$(dirname "$0")"

VERSAO_CODIGO=3
VERSAO_NOME=2.1
SENHA=controlehtv   # senha da chave de assinatura em controle-htv.p12

COMUM=../../android
FER=.ferramentas
OUT=build
DIST=../../dist
mkdir -p "$FER" "$DIST"

baixar() { [ -s "$FER/$1" ] || curl -fsSL -o "$FER/$1" "$2"; }
baixar bundletool.jar https://github.com/google/bundletool/releases/download/1.17.2/bundletool-all-1.17.2.jar
baixar android.jar https://raw.githubusercontent.com/Sable/android-platforms/master/android-33/android.jar
baixar dx.jar https://repo1.maven.org/maven2/com/jakewharton/android/repackaged/dalvik-dx/16.0.1/dalvik-dx-16.0.1.jar
if [ ! -x "$FER/aapt2" ]; then
  unzip -p "$FER/bundletool.jar" linux/aapt2 > "$FER/aapt2"
  chmod +x "$FER/aapt2"
fi

# Chave: controle-htv.p12 (a mesma do Controle HTV 1.0, para instalar por cima). Fica só nesta máquina. Guarde-a: com outra chave, o Android não aceita
# instalar a atualização por cima (é preciso desinstalar antes).
if [ ! -f controle-htv.p12 ]; then
  keytool -genkeypair -keystore controle-htv.p12 -storetype PKCS12 -alias htv \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Controle HTV" \
    -storepass "$SENHA" -keypass "$SENHA"
fi

rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen/br/controlehtv/app" "$OUT/classes" "$OUT/assets" "$OUT/assina"

cp ../app/index.html "$OUT/assets/index.html"
cat > "$OUT/gen/br/controlehtv/app/BuildConfigVersao.java" <<JAVA
package br.controlehtv.app;
final class BuildConfigVersao { static final String NOME = "$VERSAO_NOME"; }
JAVA

"$FER/aapt2" compile --dir res -o "$OUT/res/"
"$FER/aapt2" link -o "$OUT/base.apk" -I "$FER/android.jar" \
  --manifest AndroidManifest.xml --java "$OUT/gen" -A "$OUT/assets" \
  --min-sdk-version 24 --target-sdk-version 34 \
  --version-code "$VERSAO_CODIGO" --version-name "$VERSAO_NOME" \
  "$OUT"/res/*.flat

javac -nowarn -source 8 -target 8 -bootclasspath "$FER/android.jar" -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java') 2>&1 | grep -v 'warning: \[options\]' || true
java -cp "$FER/dx.jar" com.android.dx.command.Main --dex --min-sdk-version=24 \
  --output="$OUT/classes.dex" "$OUT/classes"
(cd "$OUT" && zip -q base.apk classes.dex)
python3 "$COMUM/alinhar.py" "$OUT/base.apk" "$OUT/alinhado.apk"

javac -nowarn -cp "$FER/bundletool.jar" -d "$OUT/assina" "$COMUM/Assina.java"
java -cp "$FER/bundletool.jar:$OUT/assina" Assina controle-htv.p12 "$SENHA" "$OUT/alinhado.apk" "$DIST/Controle.apk"
python3 "$COMUM/alinhar.py" --conferir "$DIST/Controle.apk"
echo "Pronto: dist/Controle.apk"
