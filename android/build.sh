#!/usr/bin/env bash
# Compila la app Android sin Gradle: aapt2 + javac + d8 + apksigner.
# Necesita: JDK 17 (JAVA_HOME) y Android SDK con build-tools 34 y platform 34.
#
# Dos variantes:
#   ./build.sh                     -> Repetido.apk       (1.1, accesibilidad solo WhatsApp)
#   VARIANT=respaldo ./build.sh    -> Repetido-1.0.apk   (respaldo sin esa restricción)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK_ROOT:-/tmp/android-sdk}"
JAVA_HOME="${JAVA_HOME:-/tmp/jdk}"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
OUT="$ROOT/build"
KS="$ROOT/keystore.jks"
PASSFILE="$ROOT/.keystore-pass"

# La contraseña no vive en el código: se lee de android/.keystore-pass (ignorado por git)
# o de la variable KSPASS. Si no hay keystore, se crea uno nuevo con clave aleatoria.
KSPASS="${KSPASS:-$(cat "$PASSFILE" 2>/dev/null || true)}"
if [ -z "$KSPASS" ] && [ -f "$KS" ]; then
  echo "Falta la contraseña del keystore: crea $PASSFILE o define KSPASS." >&2
  exit 1
fi

export PATH="$JAVA_HOME/bin:$PATH"

if [ ! -x "$BT/aapt2" ] || [ ! -f "$ANDROID_JAR" ]; then
  echo "Falta el SDK de Android en $SDK (build-tools 34 y platforms/android-34)." >&2
  exit 1
fi

# Variante de respaldo: quita packageNames para que el servicio vea cualquier app
# (comportamiento de la 1.0). Version code 3 para poder instalarla encima de la 1.1.
if [ "${VARIANT:-scoped}" = "respaldo" ]; then
  VERSION_CODE=3
  VERSION_NAME="1.0-respaldo"
  APK_NAME="Repetido-1.0.apk"
  MAKE_OVERLAY=1
else
  VERSION_CODE=2
  VERSION_NAME="1.1"
  APK_NAME="Repetido.apk"
  MAKE_OVERLAY=0
fi

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== recursos =="
"$BT/aapt2" compile --dir "$ROOT/app/src/main/res" -o "$OUT/res.zip"

LINK_ARGS=(-R "$OUT/res.zip")

if [ "$MAKE_OVERLAY" = "1" ]; then
  echo "== overlay de respaldo (sin packageNames) =="
  mkdir -p "$OUT/overlay/xml"
  sed '/packageNames=/d' "$ROOT/app/src/main/res/xml/accessibility_config.xml" \
    > "$OUT/overlay/xml/accessibility_config.xml"
  "$BT/aapt2" compile --dir "$OUT/overlay" -o "$OUT/overlay.zip"
  LINK_ARGS+=(-R "$OUT/overlay.zip")
fi

echo "== link ($VERSION_NAME, versionCode $VERSION_CODE) =="
# El manifest manda sobre las opciones de aapt2: copiamos y cambiamos la versión ahí.
sed -e "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"$VERSION_CODE\"/" \
    -e "s/android:versionName=\"[^\"]*\"/android:versionName=\"$VERSION_NAME\"/" \
    "$ROOT/app/src/main/AndroidManifest.xml" > "$OUT/AndroidManifest.xml"
"$BT/aapt2" link \
  -o "$OUT/app-unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$OUT/AndroidManifest.xml" \
  --java "$OUT/gen" \
  "${LINK_ARGS[@]}" \
  --auto-add-overlay \
  --min-sdk-version 24 \
  --target-sdk-version 34

echo "== java =="
find "$ROOT/app/src/main/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVA_HOME/bin/javac" \
  -source 8 -target 8 -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" \
  -d "$OUT/classes" \
  @"$OUT/sources.txt"

echo "== dex =="
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --lib "$ANDROID_JAR" --min-api 24 --output "$OUT/dex" @"$OUT/classes.txt"

echo "== empaquetar =="
python3 - "$OUT/app-unsigned.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
PY

echo "== alinear =="
"$BT/zipalign" -f 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"

echo "== firmar =="
if [ ! -f "$KS" ]; then
  if [ -z "$KSPASS" ]; then
    KSPASS="$(python3 -c 'import secrets; print(secrets.token_urlsafe(24))')"
    printf '%s' "$KSPASS" > "$PASSFILE"
    chmod 600 "$PASSFILE"
    echo "Keystore nuevo. Contraseña guardada en $PASSFILE (no la subas a git)."
  fi
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KS" -alias repetido \
    -storepass "$KSPASS" -keypass "$KSPASS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Repetido, O=Personal, C=MX" >/dev/null 2>&1
fi
"$BT/apksigner" sign \
  --ks "$KS" --ks-pass "pass:$KSPASS" --key-pass "pass:$KSPASS" \
  --out "$ROOT/$APK_NAME" "$OUT/app-aligned.apk"

"$BT/apksigner" verify --print-certs "$ROOT/$APK_NAME" | head -2

BADGE="$("$BT/aapt2" dump badging "$ROOT/$APK_NAME" | head -1)"
case "$BADGE" in
  *"versionCode='$VERSION_CODE'"*"versionName='$VERSION_NAME'"*) ;;
  *) echo "Versión incorrecta en el APK: $BADGE" >&2; exit 1 ;;
esac

ls -lh "$ROOT/$APK_NAME"
echo "Listo: $ROOT/$APK_NAME ($VERSION_NAME)"
