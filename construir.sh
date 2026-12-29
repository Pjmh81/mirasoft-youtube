#!/bin/bash
# Compila el motor de YouTube con el último NewPipeExtractor, lo prueba contra YouTube y publica su huella. No necesita claves.
# Uso: ./construir.sh   →  salida/ytmodule.json y salida/ytmodule.ytm
set -euo pipefail; cd "$(dirname "$0")"
OUT=salida; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; mkdir -p $OUT "$T/lib" "$T/clases" "$T/prueba" "$T/dex"
BT=${BUILD_TOOLS:-$(ls -d "${ANDROID_HOME:?falta ANDROID_HOME}"/build-tools/* | sort -V | tail -1)}; AJ=${ANDROID_JAR:-$(ls "$ANDROID_HOME"/platforms/android-*/android.jar | sort -V | tail -1)}
MOTOR=${MOTOR:-$(curl -fsSL https://jitpack.io/api/builds/com.github.TeamNewPipe/NewPipeExtractor/latestOk | python3 -c 'import json,sys;print(json.load(sys.stdin)["version"])')}
echo "NewPipeExtractor $MOTOR"
# Maven baja el motor con sus bibliotecas exactas
cat > "$T/pom.xml" <<P
<project><modelVersion>4.0.0</modelVersion><groupId>x</groupId><artifactId>x</artifactId><version>1</version>
<repositories><repository><id>jitpack</id><url>https://jitpack.io</url></repository></repositories>
<dependencies><dependency><groupId>com.github.TeamNewPipe</groupId><artifactId>NewPipeExtractor</artifactId><version>$MOTOR</version></dependency></dependencies></project>
P
mvn -q -B -f "$T/pom.xml" dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory="$T/lib"
HUELLA=$(sha256sum "$T"/lib/NewPipeExtractor*.jar | cut -c1-12)
if [ -n "${ANTERIOR:-}" ] && [ "$ANTERIOR" = "$MOTOR-$HUELLA" ]; then echo "Sin cambios desde la última vez"; echo "nuevo=no" >> "${GITHUB_OUTPUT:-/dev/null}"; exit 0; fi
CP=$(ls "$T"/lib/*.jar | tr '\n' ':'); mkdir "$T/src"; cp -r src/* "$T/src/"
sed -i "s/TAG = \"[^\"]*\"/TAG = \"$MOTOR ($HUELLA)\"/" "$T/src/com/mirasoft/ytmod/Engine.java"
curl -fsSL -o "$T/json.jar" https://repo.maven.apache.org/maven2/org/json/json/20240303/json-20240303.jar
javac -nowarn --release 11 -d "$T/clases" -cp "$CP:$T/json.jar" $(find "$T/src" -name '*.java') 2>&1 | grep -v '^Picked\|^Note' || true
test -f "$T/clases/com/mirasoft/ytmod/Engine.class"
javac -nowarn -d "$T/prueba" -cp "$T/clases:$CP:$T/json.jar" prueba/Prueba.java 2>&1 | grep -v '^Picked\|^Note' || true
if [ "${SIN_PRUEBA:-}" != 1 ]; then java -cp "$T/prueba:$T/clases:$CP:$T/json.jar" Prueba 2>&1 | grep -v ^Picked; fi
# A formato Android. La interfaz (com.mirasoft.iptv) la pone la app; las fechas modernas (java.time) van dentro, para televisores antiguos
rm -rf "$T/clases/com/mirasoft/iptv.jar"; (cd "$T/clases" && jar cf "$T/motor.jar" com/mirasoft/ytmod); (cd "$T/clases" && jar cf "$T/interfaz.jar" com/mirasoft/iptv)
G=https://dl.google.com/dl/android/maven2/com/android/tools; V=2.1.5
curl -fsSL -o "$T/conf.jar" $G/desugar_jdk_libs_configuration_nio/$V/desugar_jdk_libs_configuration_nio-$V.jar; curl -fsSL -o "$T/jdk.jar" $G/desugar_jdk_libs_nio/$V/desugar_jdk_libs_nio-$V.jar
unzip -qp "$T/conf.jar" META-INF/desugar/d8/desugar.json > "$T/desugar.json"
java -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 24 --lib "$AJ" --classpath "$T/interfaz.jar" --desugared-lib "$T/desugar.json" --output "$T/dex" "$T/motor.jar" "$T"/lib/*.jar > "$T/d8.log" 2>&1 || { tail -30 "$T/d8.log"; exit 1; }
mkdir "$T/l8"; java -cp "$BT/lib/d8.jar" com.android.tools.r8.L8 --release --min-api 24 --lib "$AJ" --desugared-lib "$T/desugar.json" --output "$T/l8" "$T/jdk.jar" "$T/conf.jar" > "$T/l8.log" 2>&1 || { tail -30 "$T/l8.log"; exit 1; }
n=$(ls "$T"/dex/classes*.dex | wc -l); for f in "$T"/l8/classes*.dex; do n=$((n+1)); mv "$f" "$T/dex/classes$n.dex"; done
mkdir "$T/paq"; python3 - "$T/dex" "$T/paq/module.jar" <<'P'
import sys,zipfile,glob,os
z=zipfile.ZipFile(sys.argv[2],'w',zipfile.ZIP_DEFLATED)
for f in sorted(glob.glob(sys.argv[1]+'/classes*.dex')): z.writestr(zipfile.ZipInfo(os.path.basename(f),(2020,1,1,0,0,0)),open(f,'rb').read(),zipfile.ZIP_DEFLATED)
z.close()
P
B=${BUILD:-$(date -u +%Y%m%d%H)}
printf '{"build":%s,"api":2,"extractor":"%s","huella":"%s"}' "$B" "$MOTOR" "$HUELLA" > "$T/paq/manifest.json"
rm -f $OUT/*; (cd "$T/paq" && jar cfM "$OLDPWD/$OUT/ytmodule.ytm" manifest.json module.jar)
printf '{"build":%s,"url":"ytmodule.ytm","extractor":"%s","huella":"%s","sha256":"%s"}\n' "$B" "$MOTOR" "$MOTOR-$HUELLA" "$(sha256sum $OUT/ytmodule.ytm | cut -d' ' -f1)" > $OUT/ytmodule.json
echo "nuevo=si" >> "${GITHUB_OUTPUT:-/dev/null}"; echo "build=$B" >> "${GITHUB_OUTPUT:-/dev/null}"; ls -la $OUT; cat $OUT/ytmodule.json
