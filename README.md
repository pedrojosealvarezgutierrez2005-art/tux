# Tux

Lanzador y asistente personal nativo para Android. Corre un modelo de IA **dentro del teléfono**,
controla el teléfono por accesibilidad, tiene su propio navegador y terminal, habla y escucha,
muestra una cara animada y se puede usar como servidor desde otro dispositivo, con vinculación
por código.

APKs: `dist/tux-0.7.0-release.apk` (firmado, arm64, Android 10 o superior) y
`dist/tux-0.7.0-debug.apk` (para probar).

## Qué hace hoy

| Área | Estado |
|---|---|
| Modelo local | Qwen3 1.7B Q4 vía llama.cpp (SDK `llamabro`), CPU, contexto 4096. Viene dentro del APK: el primer arranque solo lo copia a la memoria de la app, sin descargas. |
| Herramientas | 19: buscar en web, leer páginas, navegador propio (abrir, leer, pulsar, escribir), abrir apps, leer pantalla, pulsar por texto o coordenadas, escribir, deslizar, teclas del sistema, volumen, linterna, alarma, memoria y shell. |
| Control del teléfono | Servicio de accesibilidad propio. Sin root. Shizuku opcional por reflexión. |
| Voz | Reconocimiento de voz en español (prefiere el modo sin conexión). Tux trae una muestra de tu voz dentro de la app y mide tu tono y tu timbre; también puedes grabar más muestras. Habla con una voz parecida a la tuya (motor propio en la app). La cara mueve la boca mientras habla. |
| Cara animada | Pingüino dibujado con Canvas: respira, parpadea, brilla al escuchar y al pensar. |
| Servidor | El servidor es este mismo teléfono: HTTP en el puerto 8765, página web propia, servicio en primer plano. Sin servidor externo y sin coste. |
| Internet | Automático: con Wi-Fi e internet, el teléfono pide al router (UPnP) abrir el puerto 8765 hacia sí mismo y muestra la dirección pública. Sin internet, o en datos móviles, el servidor queda solo en la red local. Sin túnel, sin servidor externo y sin pagos. |
| Vinculación | Código de 6 dígitos válido 2 minutos y token por dispositivo. Se pueden revocar dispositivos. |
| Personalidad | Prompt en español: breve, sin inventar datos, usa herramientas antes de responder. |
| Lanzador | Pantalla de inicio propia con estética Tux-Linux (cian, magenta, fondo oscuro): reloj grande, fecha, batería, RAM y carga de CPU, cara de Tux con su estado, buscador, apps agrupadas en Social / Trabajo / Juegos / Multimedia / Sistema / Otras y dock con Tux, Terminal, Navegador y Sistema. Pulsación larga en una app abre su información. |
| Terminal | Pantalla propia con historial: ejecuta comandos en el teléfono (root o Shizuku si están; si no, en el espacio de la app) y guarda los últimos 60. |
| Actualizaciones | Consulta la última versión en GitHub Releases y, si es nueva, avisa en la portada. Descarga el APK e intenta instalarlo (hace falta permitir la instalación desde Tux). |
| Estados de Tux | Feliz si hablaste con él hace poco, aburrido tras 6 horas sin hablarle, dormido de 23:00 a 07:00 y trabajando mientras piensa. |

## El lanzador

La app se puede poner como pantalla de inicio: al pulsar Inicio, Android pregunta qué app usar;
elige **Tux** y marca "siempre". El lanzador está en `app/.../launcher/`:

- `LauncherActivity` pinta la portada, el buscador y la rejilla de apps.
- `AppCatalog` lee las apps instaladas con el `PackageManager` y las agrupa por nombre y paquete.
- `SystemStats` lee batería, RAM y carga de CPU (`/proc/loadavg`), sin permisos y sin servicios.
- `TuxMood` guarda el último uso y calcula el estado de la cara.

El asistente sigue en **Tux** (dock). La terminal no usa Termux todavía: usa el shell de la app,
o root/Shizuku cuando existen, así que sin ellos solo ve los archivos de Tux.

## Cómo habla con tu voz

El motor de voz está dentro de la app y no descarga nada:

1. La app trae una muestra de tu voz (`assets/voz/tux.wav`) y la mide en el arranque. En
   Ajustes → Tu voz puedes grabar las 5 frases (20 s cada una, 24 kHz) para afinarla.
2. `Analisis` mide de cada muestra tu **tono** (frecuencia fundamental), la **inclinación del
espectro** (cuántos graves tiene tu voz) y el **brillo**. Guarda la mediana en `perfil_voz.txt`.
3. Al hablar, `MotorVoz` pide el audio al motor de voz del sistema, estima su tono, lo lleva al
   tuyo con un cambio de tono que conserva la duración (WSOLA) y ajusta graves y agudos hacia
   tu inclinación. Después lo reproduce. Todo en la CPU del teléfono.

Esto es un clon de **timbre y tono**, no una red neuronal de clonación. Suena a una voz con tu
tono y tu color, pero la pronunciación sigue siendo la del motor del sistema. La interfaz tiene
un interruptor para volver a la voz del sistema.

El interruptor de la voz pide el motor de voz del sistema en español (Ajustes de Android →
Text-to-speech). Las pruebas del cálculo de voz están en `app/src/test/.../ProcesadorTest.kt`.

## Licencia (opcional)

Nada de Tux necesita una licencia: ni la app, ni el servidor, ni la vinculación. No hay
servidor externo ni pagos. La licencia es solo un texto firmado con la clave privada del
vendedor por si quieres vender copias: la app comprueba la firma con la clave pública que lleva
dentro, así que nadie puede inventar ni editar una licencia.

1. El cliente abre Ajustes → Licencia y te manda el **id de este teléfono**.
2. Tú creas la licencia:
   ```bash
   ./tools/firmar_licencia.sh cliente@ejemplo.com 365 <idDelTelefono>
   ```
   Sin el id, la licencia vale en cualquier teléfono (`*`).
3. El cliente pega el texto en Ajustes → Licencia → Activar licencia.

La clave privada está en `keys/licencias_privada.pem` y **no se sube** al repositorio
(está en `.gitignore`). Guárdala bien: sin ella no se pueden firmar más licencias. Si la
pierdes, hay que publicar una versión nueva de la app con otra clave pública.

La comprobación de la licencia es local: no hay backend y no hace falta internet.

## Qué falta todavía

1. **Pantalla de bloqueo propia.** No está: Android 11 no deja sustituir la pantalla de bloqueo
   del sistema sin root. Se puede añadir una vista sobre la pantalla de bloqueo con
   `SYSTEM_ALERT_WINDOW`, pero no reemplaza al PIN del sistema.
2. **Terminal con Termux:API y proot.** La terminal actual corre en el espacio de la app. Falta
   el puente por intents con Termux para llegar a Arch ARM y a los comandos reales del sistema.
3. **Wake word y tamagotchi con Lottie.** La cara y los estados están, pero no hay detección de
   "Hey Tux" ni animaciones Lottie.
4. **Sincronización con PC (SSH, Syncthing, ntfy).** No está.
5. **Clon de voz neuronal.** El motor actual copia tu tono y tu timbre (ver arriba). Un clon
   neuronal real en español necesita un modelo de clonación de unos 100 MB o más dentro del
   APK (por ejemplo NeuTTS Mini 1 o PocketTTS). No está integrado.
6. **Acceso desde otra red.** Ya está por UPnP y se abre solo cuando hay Wi-Fi con internet:
   funciona en una red Wi-Fi con UPnP activo en el router. Sin internet el servidor se queda en la
   red local. No funciona con datos móviles (no hay router al que pedir el puerto) ni con routers
   sin UPnP; en esos casos hace falta un túnel. El acceso es HTTP, así que el token puede viajar
   sin cifrar: úsalo con gente de confianza.
7. **Pruebas en dispositivos reales.** El SDK de inferencia solo está verificado por su autor en
   un OnePlus 13; por eso Tux fuerza la CPU. Hay que probar en el Redmi M1908C3JGG.

## Distribución

Google Play **no admite** apps que usan la accesibilidad para iniciar, planear y ejecutar
acciones de forma autónoma. Un asistente que pulsa por ti entra en esa prohibición. La vía
correcta es APK propio (esta carpeta `dist/`, una web o GitHub Releases).

GitHub Actions compila el APK en cada push: `.github/workflows/build.yml`.

## Firmar el APK de release

El APK `dist/tux-0.7.0-release.apk` ya está firmado. La clave está en
`keys/tux-release.jks` y sus datos en `keystore.properties`; los dos quedan fuera del
repositorio.

Para volver a firmar:

```bash
gradle :app:assembleRelease
```

En GitHub Actions, la firma usa estos secretos del repositorio: `TUX_KEYSTORE_B64`
(el `.jks` en base64), `TUX_KEYSTORE_PASSWORD`, `TUX_KEY_ALIAS` y `TUX_KEY_PASSWORD`.
Sin ellos el APK de release sale sin firmar.

## Compilar

El modelo no está en el repositorio (pesa 1,1 GB y GitHub no admite archivos tan grandes).
Antes de compilar, bánalo a `model/`:

```bash
./tools/traer_modelo.sh

bash
export ANDROID_HOME=/ruta/al/sdk
gradle :app:assembleDebug    # Gradle 8.13, JDK 17, compileSdk 37
gradle :app:testDebugUnitTest   # pruebas del motor de voz
```

Si `model/Qwen3-1.7B-Q4_K_M.gguf` existe, Gradle lo mete en el APK y `Brain` lo copia a la
memoria de la app en el primer arranque (unos 30 s). Si no existe, la app lo descarga de
Hugging Face la primera vez, como antes. Después funciona sin internet.

## Uso

1. Instala el APK y abre Tux. La primera vez copia el modelo que ya viene dentro (unos 30 s)
   y lo carga. Necesita unos 2,3 GB libres: 1,2 GB del APK y 1,1 GB de la copia del modelo.
2. Ajustes → Abrir accesibilidad → activa **Tux: control del teléfono**.
3. Ajustes → Quitar ahorro de batería, para que el modelo no se descargue de memoria.
4. Para el servidor: enciende el interruptor de Ajustes → Servidor en este teléfono, conecta
   el otro dispositivo a la misma red o al punto de acceso y abre `http://IP:8765`. Genera el
   código en la app y escríbelo en la web. No hace falta licencia.
5. Para usarlo desde otra red: deja activado **Abrir al internet cuando haya** (viene activado).
   Con Wi-Fi e internet, Tux pide al router abrir el puerto y muestra la dirección pública. Sin
   internet, o en datos móviles, sigue solo en tu red local. Si lo apagas, puedes abrirlo a mano.
   El router debe tener UPnP activo. Al apagar el servidor, Tux quita el puerto del router.

## Estructura

```
app/src/main/java/com/tux/assistant/
  core/       Brain (modelo y bucle de herramientas) y personalidad
  tools/      Las 19 herramientas, accesibilidad, navegador, shell
  acc/        Servicio de accesibilidad
  voice/      Altavoz, micrófono y grabación de muestras
  voz/        Motor de voz propio: MotorVoz y dsp/ (FFT, WAV, análisis, procesado)
  license/    Licencias firmadas opcionales e id del teléfono
  server/     HTTP propio, vinculación y servicio en primer plano
  ui/         Cara animada y pantalla de chat
app/src/main/assets/voz/tux.wav   muestra de voz incluida
app/src/main/assets/Qwen3-1.7B-Q4_K_M.gguf   modelo incluido (solo si existe model/ al compilar)
```

## Licencias

- `io.github.whyisitworking:llamabro` — Apache-2.0 (llama.cpp, MIT).
- Qwen3 1.7B — Apache-2.0.
- El código de Tux es tuyo.
