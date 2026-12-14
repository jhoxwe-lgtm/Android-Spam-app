#!/usr/bin/env bash
# Pruebas de la pantalla principal con Robolectric, sin Gradle ni emulador.
# Compila la app con build.sh, descarga las librerías de prueba con Coursier
# y ejecuta JUnit. Deja capturas de la pantalla en android/screenshots/.
#
# Variables:
#   COURSIER=/ruta/cs   binario de Coursier (por defecto /tmp/cs o `cs` en PATH)
#   SDK, JAVA_HOME, BT_DIR, BUNDLETOOL  igual que en build.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK_ROOT:-/tmp/android-sdk}"
JAVA_HOME="${JAVA_HOME:-/tmp/jdk17}"
BT="${BT_DIR:-$SDK/build-tools/34.0.0}"
ANDROID_JAR="$SDK/platforms/android-36/android.jar"
COURSIER="${COURSIER:-$(command -v cs || echo /tmp/cs)}"
OUT="$ROOT/build"
SHOTS="$ROOT/screenshots"
CP_FILE="$OUT/test-cp.txt"
AAR_FILE="$OUT/test-aars.txt"

# 1. Compila la app: deja las clases, el R y el APK con recursos binarios.
echo "== compilar app =="
BUNDLE=0 "$ROOT/build.sh"

# 2. Classpath de JUnit + Robolectric (se descarga una sola vez).
if [ ! -s "$CP_FILE" ]; then
  echo "== descargar librerías de prueba =="
  [ -x "$COURSIER" ] || { echo "Falta Coursier: define COURSIER=/ruta/cs" >&2; exit 1; }
  # android.test:monitor vive en el repositorio de Google, no en Maven Central.
  "$COURSIER" fetch --classpath \
    -r https://maven.google.com \
    org.robolectric:robolectric:4.14.1 \
    junit:junit:4.13.2 > "$CP_FILE"
  # Robolectric necesita estas dos, y solo existen como AAR.
  "$COURSIER" fetch --classpath --artifact-type aar \
    -r https://maven.google.com \
    androidx.test:monitor:1.7.2 \
    androidx.test.espresso:espresso-idling-resource:3.6.1 > "$AAR_FILE"
fi

# 2b. Algunas librerías de androidx son AAR: usa su classes.jar.
TOOLS="$OUT/test-tools"
rm -rf "$TOOLS" && mkdir -p "$TOOLS"
CP=":"
while IFS= read -r entry; do
  [ -z "$entry" ] && continue
  case "$entry" in
    *.aar)
      name="$(basename "$entry" .aar)"
      mkdir -p "$TOOLS/$name"
      unzip -qo "$entry" classes.jar -d "$TOOLS/$name"
      CP="$CP$TOOLS/$name/classes.jar:"
      ;;
    *) CP="$CP$entry:" ;;
  esac
done < <(cat "$CP_FILE" | tr ':' '\n'; [ -s "$AAR_FILE" ] && tr ':' '\n' < "$AAR_FILE")

# 3. Robolectric lee los recursos y el manifest compilados por aapt2.
TEST_CONFIG="$OUT/test-config"
mkdir -p "$TEST_CONFIG/com/android/tools"
cat > "$TEST_CONFIG/com/android/tools/test_config.properties" <<EOF
android_merged_manifest=$OUT/AndroidManifest.xml
android_resource_apk=$OUT/app-unsigned.apk
android_custom_package=com.repetido.autosend
EOF

# 4. Compila las pruebas.
echo "== compilar pruebas =="
rm -rf "$OUT/test-classes"
mkdir -p "$OUT/test-classes"
find "$ROOT/app/src/test/java" -name '*.java' > "$OUT/test-sources.txt"
"$JAVA_HOME/bin/javac" \
  -source 8 -target 8 -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" \
  -cp "$CP$OUT/classes" \
  -d "$OUT/test-classes" \
  @"$OUT/test-sources.txt"

# 5. Ejecuta JUnit. android-all se descarga la primera vez.
echo "== ejecutar pruebas =="
mkdir -p "$SHOTS"
"$JAVA_HOME/bin/java" \
  -Drobolectric.graphicsMode=NATIVE \
  -Drobolectric.logging=stdout \
  -Dscreens.dir="$SHOTS" \
  -cp "$CP$OUT/test-classes:$OUT/classes:$TEST_CONFIG:$ANDROID_JAR" \
  org.junit.runner.JUnitCore com.repetido.autosend.MainActivityTest

ls -lh "$SHOTS"
