# Repetido

Envía el mismo mensaje de WhatsApp varias veces, con un intervalo de tiempo.
Escribes "Hola", eliges 3 veces cada 5 segundos, y la app manda "Hola" tres veces.

Repositorio: https://github.com/jhoxwe-lgtm/Android-Spam-app

El proyecto tiene **dos versiones** de la misma idea:

| Versión | Automatiza el toque "Enviar" | Necesita instalar | Enlace |
| --- | --- | --- | --- |
| **Web (PWA)** | No, tú pulsas Enviar cada vez | No, se abre en Chrome | https://mensaje-repetido-j71atq-preview.freebuff.site/ |
| **Android (APK)** | Sí, la app pulsa Enviar por ti | Sí, APK con permiso de accesibilidad | `android/Repetido.apk` |

---

## Estructura del repositorio

```
.
├── public/                  Versión web publicada (PWA)
│   ├── index.html
│   ├── app.js, styles.css, sw.js
│   ├── manifest.webmanifest, icon-192.png, icon-512.png
│   ├── Repetido.apk        Copia descargable desde la web (1.2)
│   └── Repetido-1.0.apk    Copia descargable desde la web (respaldo)
├── android/                 App nativa
│   ├── app/src/main/...     Código, recursos y manifest
│   ├── build.sh             Compilación sin Gradle
│   ├── keystore.jks         Clave de firma (local, no se sube)
│   ├── Repetido.apk         APK 1.2 compilado
│   ├── Repetido.aab         Bundle firmado para Google Play
│   └── Repetido-1.0.apk     APK de respaldo compilado
├── worker.js                Sirve `public/` en Sites
├── site-manifest.json       Configuración de la publicación
└── README.md
```

Clonar y compilar:

```bash
git clone https://github.com/jhoxwe-lgtm/Android-Spam-app.git
cd Android-Spam-app/android
export JAVA_HOME=/ruta/al/jdk17
export ANDROID_SDK_ROOT=/ruta/al/android-sdk
./build.sh
```

`android/build/` no se guarda en el repositorio: se genera al compilar. Los APK firmados sí se guardan, porque la firma no se puede repetir igual.

---

## 1. Versión web (PWA)

Carpeta: `public/`.

### Qué hace
- Mensaje de hasta 1000 caracteres.
- Número de WhatsApp opcional, con código de país (por ejemplo `5215512345678`).
- Rondas (1 a 99) e intervalo (0,5 a 3600 segundos).
- Ronda 1 sale al instante; las demás con el intervalo elegido.
- En cada ronda abre WhatsApp con el texto ya escrito y vibra.
- Guarda tu mensaje y ajustes en el teléfono (localStorage).
- Se instala como app desde Chrome: menú → "Instalar app".

### Cómo funciona el temporizador
- La app guarda la hora real de inicio y calcula cuántas rondas tocan.
- Revisa cada 150 ms y dispara una ronda cuando llega su hora.
- Después de cada envío vuelve a tomar la hora real, para no lanzar varias rondas juntas si el teléfono estuvo ocupado.
- Al volver a la app recalcula todo desde la hora real, no desde el último tic.

### Límites reales
- Una página web **no puede pulsar "Enviar"** dentro de otra app. Por eso la versión web abre el chat y espera tu toque.
- El navegador congela los temporizadores cuando la app está en segundo plano. Si pasas mucho rato fuera, algunas rondas pueden saltarse.
- El aviso y la vibración solo funcionan con la app abierta o recién oculta.

### Archivos
| Archivo | Para qué sirve |
| --- | --- |
| `public/index.html` | Formulario y estado |
| `public/app.js` | Temporizador, rondas, enlace de WhatsApp, avisos |
| `public/styles.css` | Diseño oscuro, verde WhatsApp, móvil primero |
| `public/manifest.webmanifest` | Datos de instalación (nombre, iconos, colores) |
| `public/sw.js` | Caché sin conexión (red primero, caché si falla) |
| `public/icon-192.png`, `public/icon-512.png` | Iconos |
| `site-manifest.json`, `worker.js` | Publicación en Sites (sirve `public/`) |

---

## 2. Versión Android (APK)

Carpeta: `android/`. APK ya compilado: `android/Repetido.apk` (versión 1.2, unos 25 KB). El bundle para Google Play es `android/Repetido.aab`.

### Qué hace diferente
Pulsa "Enviar" por ti usando el **servicio de accesibilidad** de Android. No hay trucos raros: Android ofrece esa API para que una app ayude a personas con dificultades motrices. Repetido la usa para escribir en el campo de texto de WhatsApp y pulsar el botón de enviar.

### Flujo completo
1. Instalas el APK y lo abres.
2. Escribes el mensaje, el número (opcional), las veces y el intervalo.
3. Pulsas **Iniciar secuencia**.
4. La app abre el chat de WhatsApp con `wa.me/<número>`.
5. En cada ronda el servicio:
   - busca el campo de texto (`com.whatsapp:id/entry`, también el de WhatsApp Business),
   - escribe el mensaje con `ACTION_SET_TEXT`,
   - espera 550 ms a que el botón cambie de micrófono a enviar,
   - busca el botón (`com.whatsapp:id/send`, o por descripción "Enviar" / "Send"),
   - pulsa con `ACTION_CLICK`.
6. Cuenta la ronda y espera el intervalo.

### Casos de fallo y qué hace
- **No hay campo de texto**: todavía no abriste el chat. Reintenta cada 1,4 s hasta 20 veces (unos 28 s) y luego se detiene con un aviso.
- **No encuentra el botón Enviar**: reintenta hasta 6 veces y se detiene.
- **WhatsApp cambia los identificadores**: los busca por nombre de recurso y, si falla, por descripción. Si aun así falla, hay que actualizar los ids en `AutoSendService.java`.
- Todo se ve en la pantalla principal ("Enviado 2 de 3") y en una notificación fija.

### Permisos (versión 1.2)
La app pide **un solo permiso especial**: accesibilidad. No pide cámara, contactos, almacenamiento, ubicación, internet ni notificaciones. Revisa el APK con `aapt2 dump permissions`: la lista sale vacía.

| Permiso | Por qué |
| --- | --- |
| Accesibilidad (`BIND_ACCESSIBILITY_SERVICE`) | Escribir y pulsar Enviar en WhatsApp |

Ese permiso está **limitado a WhatsApp**: `accessibility_config.xml` usa `android:packageNames="com.whatsapp,com.whatsapp.w4b"`. Android solo le entrega ventanas y eventos de esas dos apps. Fuera de WhatsApp, el servicio no ve nada de otras apps.

Además:
- `allowBackup="false"`: tu mensaje y tu número no se copian a la nube de Google.
- Sin permiso de notificaciones desde la 1.1: menos cuadros de diálogo. El avance se ve en la pantalla de la app.
- El servicio solo hace algo después de que tú pulsas **Iniciar secuencia**. No escucha ni reacciona a eventos: `onAccessibilityEvent` está vacío y el envío va por temporizador.
- No hay código de red. El APK no tiene permiso de internet, así que no puede enviar datos a ningún lado aunque quisiera.

### Cómo instalarlo en el teléfono
1. Abre `https://mensaje-repetido-j71atq.freebuff.site/Repetido.apk` en Chrome del teléfono, o pasa el archivo por cable / WhatsApp.
2. Chrome pedirá permiso para instalar apps desconocidas: actívalo para Chrome.
3. Play Protect dirá que no conoce la app. Toca **Más detalles** → **Instalar de todos modos**. Es normal en cualquier APK que no venga de Google Play.
4. En Android 13 o más, el sistema puede pedir **Permitir ajustes restringidos** (menú de la app → ⋮ → Permitir ajustes restringidos). Sin eso no deja activar la accesibilidad.
5. Abre **Repetido**.
6. Toca **Activar permiso de accesibilidad** y activa "Repetido" en la lista. La descripción de la pantalla ahora dice que solo funciona en WhatsApp.
7. Vuelve, escribe el mensaje y pulsa **Iniciar secuencia**.

**Si tienes instalada una versión anterior a esto (firmada con la clave vieja), desinstálala primero.** Android no instala un APK firmado con otra clave encima de una app existente. Al desinstalar pierdes el mensaje guardado y el permiso de accesibilidad: hay que volver a activarlo.

El APK está firmado con una clave propia (`android/keystore.jks`). Es para uso personal, no para Google Play.

La clave **no está en el repositorio** (`android/keystore.jks` está en `.gitignore`). Si compilas en un equipo nuevo, `build.sh` crea una clave distinta. Esa clave nueva firma con otra identidad: Android no la acepta como actualización y hay que desinstalar la app antes de instalar el APK nuevo.

### Clave de firma nueva (14 de diciembre de 2026)
La clave anterior estuvo en un repositorio público, así que se puede considerar filtrada. La tiré y creé otra. Los dos APK publicados están firmados con la clave nueva:

```
DN: CN=Repetido, O=Personal, C=MX
SHA-256: bc4231bb9fe55a4a280ff2fcd6c901d105004e48019c57b75b174f4e852a0c39
```

Consecuencias:
- Los APK nuevos **no se instalan encima** de la app firmada con la clave vieja. Primero desinstala.
- La clave nueva no está en el repositorio ni en ningún sitio público. Vive en `android/keystore.jks` de este equipo.
- Guarda una copia de `android/keystore.jks` en un lugar privado. Si la pierdes, no podrás publicar actualizaciones que se instalen encima; solo reinstalar la app desde cero.

### Respaldo y cómo volver atrás
Hay dos APK publicados, firmados con la misma clave nueva:

| Archivo | Qué es | versionCode |
| --- | --- | --- |
| `Repetido.apk` | Versión 1.2: target 36, aviso de accesibilidad y confirmación | 4 |
| `Repetido-1.0.apk` | Respaldo con el comportamiento de la 1.0: sin límite de apps | 3 |

Los dos enlaces:
- https://mensaje-repetido-j71atq.freebuff.site/Repetido.apk
- https://mensaje-repetido-j71atq.freebuff.site/Repetido-1.0.apk

Huellas SHA-256 de los archivos publicados (comprueba que la descarga es la misma):

```
4d227754bb92ea325f60b252da2412b18e4bd2981cd7e7eea8ef5a4ec66e1e0e  Repetido.apk       (25205 bytes)
f489f7b06486a0c15dc3daecd3ea99840769394cd40d5c0ae2c885711f49515a  Repetido-1.0.apk   (21109 bytes)
99fe6f77fc2792a2a78699de116a92d2a49c5eb90fadc1616776ac87f914df2e  Repetido.aab       (bundle, no se instala)
```

En el teléfono puedes ver la huella con cualquier app de checksum; en Linux: `sha256sum Repetido.apk`.

**Si la 1.2 no envía**, instala `Repetido-1.0.apk` encima. No hace falta desinstalar ni pierdes nada: usa la misma clave nueva y el versionCode es mayor (3), así que Android lo acepta como actualización.

```
1. Descarga Repetido-1.0.apk en el teléfono.
2. Toca el archivo y elige Instalar.
3. Abre Repetido. Si acabas de instalar desde cero, activa la accesibilidad otra vez.
4. Prueba 3 mensajes.
```

**El respaldo no es un binario antiguo guardado.** Se compila del mismo código fuente con `VARIANT=respaldo`, que quita una sola cosa: `android:packageNames` del permiso de accesibilidad. Todo lo demás es igual a la 1.2 (sin internet, sin backup, sin permiso de notificaciones).

Para volver a la 1.2 después, instala `Repetido.apk`. Su versionCode es 4, mayor que 3, así que Android lo acepta como actualización y no pierdes nada.

### Cómo compilarlo de nuevo
Necesitas JDK 17, el SDK de Android (build-tools 34+, platform 36) y `bundletool` para el AAB. No usa Gradle.

```bash
export JAVA_HOME=/ruta/al/jdk
export ANDROID_SDK_ROOT=/ruta/al/android-sdk
export BUNDLETOOL=/ruta/bundletool.jar   # /tmp/bundletool.jar en este equipo
cd android
./build.sh                         # Repetido.apk (1.2) y Repetido.aab
BUNDLE=0 ./build.sh                # solo el APK
VARIANT=respaldo ./build.sh        # Repetido-1.0.apk (respaldo, solo a mano)
```

`build.sh` hace esto:
1. `aapt2 compile` compila recursos.
2. `aapt2 link` arma el APK y genera `R.java`.
3. `javac` compila el Java contra `android.jar`.
4. `d8` pasa el bytecode a `classes.dex`.
5. Añade el dex al APK y lo alinea con `zipalign`.
6. Firma con `apksigner` (crea el keystore la primera vez).
7. `aapt2 link --proto-format` + `bundletool build-bundle` arman `Repetido.aab`.
8. Firma el AAB con `jarsigner` y la misma clave de subida, y lo valida con `bundletool validate`.

La contraseña de la clave no está en el código. `build.sh` la lee de `android/.keystore-pass`, un archivo local que git ignora, o de la variable `KSPASS`. Si falta ese archivo y el keystore existe, el script se detiene con un aviso. Si no hay keystore, crea uno con una contraseña aleatoria y la guarda en `android/.keystore-pass`.

### Cómo correr las pruebas
Las pruebas usan Robolectric: ejecutan la app en la computadora, sin emulador ni teléfono. Necesitan Coursier (`cs`) para bajar JUnit y Robolectric; la primera vez tarda porque descarga `android-all`.

```bash
cd android
./test.sh
```

`test.sh` compila la app con `build.sh`, compila las pruebas de `app/src/test/java`, las corre con JUnit y deja capturas de la pantalla renderizada en `android/screenshots/`:

| Captura | Qué muestra |
| --- | --- |
| `01-aviso-accesibilidad.png` | Aviso de accesibilidad del primer inicio |
| `02-pantalla-principal.png` | Pantalla completa, con el enlace de privacidad |
| `03-confirmacion.png` | Confirmación con mensaje, destino, veces e intervalo |

Qué comprueban: el aviso sale en el primer inicio, "Ahora no" no guarda consentimiento ni abre Ajustes, "Acepto y abrir Ajustes" sí lo hace, el botón del permiso pide consentimiento antes de abrir Ajustes, la confirmación muestra mensaje/número/veces, y el enlace de privacidad abre la URL pública.

Lo que **no** cubren: el envío real en WhatsApp. Eso necesita un teléfono con el servicio de accesibilidad activo.

### Archivos
| Archivo | Para qué sirve |
| --- | --- |
| `app/src/main/AndroidManifest.xml` | Pantalla principal y declaración del servicio de accesibilidad |
| `app/src/main/res/layout/activity_main.xml` | Interfaz de la app |
| `app/src/main/res/xml/accessibility_config.xml` | Qué puede leer y hacer el servicio (`packageNames` = solo WhatsApp) |
| `app/src/main/java/com/repetido/autosend/MainActivity.java` | Formulario, validación, abrir WhatsApp, estado |
| `app/src/main/java/com/repetido/autosend/AutoSendService.java` | Escribe, pulsa Enviar, cuenta rondas, notifica |
| `build.sh` | Compilación sin Gradle |
| `test.sh` | Pruebas con Robolectric y capturas, sin Gradle |
| `app/src/test/java/com/repetido/autosend/MainActivityTest.java` | Pruebas del aviso, consentimiento, confirmación y privacidad |

---

## 3. Seguridad: por qué Android desconfía y qué se puede hacer

Los avisos que viste no son un defecto de este APK. Salen en **cualquier** app instalada fuera de Google Play.

| Aviso | Por qué sale | ¿Se puede quitar? |
| --- | --- | --- |
| "Instalar apps desconocidas" | Android solo deja instalar a mano si lo autorizas una vez para Chrome o el explorador | No, si instalas a mano |
| Play Protect: "app no reconocida" o "bloqueada" | Google no ha visto este APK. Se bloquea solo por no venir de Play | No del todo; puedes tocar "Instalar de todos modos". Solo desaparece si la app está en Play Store |
| "Permitir ajustes restringidos" (Android 13+) | Android pone trabas a apps de fuera de Play que usan accesibilidad | No; es un paso único por app |
| Aviso de accesibilidad | Android avisa siempre que una app puede tocar otras apps | No; es el permiso que hace posible el envío automático |

### Lo que ya hice en la versión 1.2
- `targetSdk 36`: cumple el requisito de Google Play desde el 31 de agosto de 2026.
- Aviso de accesibilidad dentro de la app, con aceptación expresa antes de abrir Ajustes.
- Diálogo de confirmación con el mensaje, el destino y las veces antes de enviar.
- Enlace a la política de privacidad: https://mensaje-repetido-j71atq.freebuff.site/privacidad.html
- El servicio de accesibilidad está limitado a WhatsApp y WhatsApp Business (`packageNames`).
- Quité el permiso de notificaciones: un diálogo menos.
- `allowBackup="false"`: nada se copia a la nube.
- El APK no tiene permiso de internet. No puede mandar tus datos a ningún servidor.
- El texto de la pantalla de accesibilidad explica el alcance real: solo WhatsApp, y solo cuando tú inicias la secuencia.
- Firma propia y estable: las actualizaciones instalan encima sin pedir de nuevo todo.

### Lo que no puedo quitar yo
- **El permiso de accesibilidad.** Es la única forma de que una app pulse Enviar dentro de WhatsApp. Sin él, la app vuelve a ser la versión web (tú pulsas Enviar).
- **Los avisos de Play Protect y de ajustes restringidos.** Dependen de que el APK venga de fuera de Play.

### La única forma de que no salga ningún aviso
Publicar la app en Google Play. Cuesta 25 USD una vez y pasa revisión. Dos problemas:
1. Google permite la accesibilidad para automatización por reglas fijas, pero exige declararla, un aviso dentro de la app y un video. Aun así, la revisión puede rechazarla.
2. La revisión puede tardar días, y la prueba cerrada de una cuenta personal nueva suma 14 días.

Otras opciones, sin Play:
- **F-Droid o Amazon Appstore**: quitan el aviso de "desconocida", pero la instalación sigue siendo a mano y sigue el aviso de accesibilidad.
- **Tasker o MacroDroid** (están en Play, con buena reputación): automatizan el envío con sus propios plugins, pero también piden accesibilidad y son de pago o con anuncios.

### Cómo comprobar que el APK es el tuyo
El APK está firmado con esta clave (no cambia entre versiones):

```
DN: CN=Repetido, O=Personal, C=MX
SHA-256: bc4231bb9fe55a4a280ff2fcd6c901d105004e48019c57b75b174f4e852a0c39
```

La clave que se usó antes del 14 de diciembre de 2026 (`10d7ec74…`) está retirada. Si un APK trae esa huella, es antiguo o no es de esta compilación.

Compruébalo con:

```bash
apksigner verify --print-certs Repetido.apk
```

Si el SHA-256 coincide, el archivo es el que compilamos aquí y nadie lo cambió.

## 4. Google Play: qué falta

La app ya cumple los requisitos técnicos. Esto es lo que ya está hecho:

| Requisito | Estado |
| --- | --- |
| `targetSdk 36` (obligatorio desde el 31/08/2026) | Hecho |
| AAB firmado con la clave de subida | `android/Repetido.aab` |
| Aviso de accesibilidad dentro de la app, con aceptación | Hecho |
| Diálogo de confirmación con mensaje, destino y veces | Hecho |
| Política de privacidad pública | https://mensaje-repetido-j71atq.freebuff.site/privacidad.html |
| Enlace a la política dentro de la app | Hecho |
| Sin permiso de internet, sin SDKs, sin anuncios | Hecho |

Queda solo lo que se hace en Play Console, con una cuenta de desarrollador:

1. Crear la cuenta (25 USD una vez), verificar identidad y verificar un teléfono Android.
2. Crear la app, subir `Repetido.aab` y aceptar la firma de app de Play.
3. Rellenar la ficha: nombre, descripción corta y larga, icono 512×512, gráfico 1024×500, 2 capturas y correo de contacto.
4. En "Contenido de la app": política de privacidad, anuncios = no, clasificación por edad, público 18+, seguridad de datos = no recoge datos, acceso = sin inicio de sesión.
5. En "Accesibilidad": completar la declaración (app que no es herramienta de accesibilidad), explicar el uso y subir un video que muestre el aviso, la aceptación y un envío.
6. Prueba cerrada con 12 personas durante 14 días seguidos (solo cuentas personales nuevas).
7. Pedir acceso a producción y esperar la revisión.

Ojo: a Play solo va la variante normal (1.2). El respaldo sin límite de apps no se sube.

## Por qué la versión web no puede ser automática

Android aísla las apps entre sí. Una app solo puede tocar otra si:
- la otra app expone una interfaz pública (WhatsApp no la tiene para enviar mensajes), o
- el usuario le da el permiso de accesibilidad (la versión Android), o
- se usa la API oficial de WhatsApp Business (solo para empresas, con plantillas aprobadas y el cliente debe escribirte primero).

Un navegador nunca recibe el permiso de accesibilidad, así que la versión web siempre necesitará tu toque.

## Aviso de uso

Esto automatiza el envío de mensajes. Úsalo con tus propios chats y con personas que estén de acuerdo.
WhatsApp puede limitar o cerrar cuentas que envían mensajes en masa o mensajes repetidos.
