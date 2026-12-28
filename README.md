# Tux

Lanzador y asistente personal nativo para Android. Corre un modelo de IA **dentro del teléfono**,
controla el teléfono por accesibilidad, tiene su propio navegador, terminal y pantalla de bloqueo,
habla y escucha, muestra una cara animada y se puede usar como servidor desde otro dispositivo,
con vinculación por código.

APK: `dist/tux-0.8.2-release.apk` (firmado, arm64, Android 10 o superior, unos 68 MB).
El APK trae **el motor, no la IA**: el modelo se elige dentro de la app (ver abajo).

Última versión: <https://github.com/pedrojosealvarezgutierrez2005-art/tux/releases/latest>

## Capturas

Son recreaciones de las pantallas, hechas desde `docs/capturas/mockups.html`; no son fotos de un teléfono.

| Portada | Apps | Actualización |
|---|---|---|
| ![Portada](docs/capturas/portada.png) | ![Apps](docs/capturas/apps.png) | ![Actualización](docs/capturas/actualizacion.png) |

| Terminal | Asistente | Ajustes |
|---|---|---|
| ![Terminal](docs/capturas/terminal.png) | ![Asistente](docs/capturas/asistente.png) | ![Ajustes](docs/capturas/ajustes.png) |

## Cómo ponerle la IA

Tux funciona sin modelo (lanzador, terminal, bloqueo, servidor), pero para hablar con la IA
necesitas un archivo **GGUF** en el teléfono. Por ejemplo Qwen3 1.7B Q4_K_M (unos 1,1 GB),
que es el que mejor cabe en un teléfono de 4 GB y el que mejor usa las herramientas:

1. Descarga el archivo en el teléfono:
   <https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf>
2. Abre Tux → Ajustes → **Modelo local** → **Elegir archivo GGUF** y elige el archivo.
3. Tux lo copia a su almacenamiento (unos 30 s) y lo carga en la CPU. El original no se toca.
4. Para cambiar de modelo, elige otro archivo: Tux usa el último que pusiste.

Si el teléfono va justo de RAM, usa el modelo más pequeño que sirve: **Qwen2.5 0.5B Instruct
Q4_0**, 409 MB. Está en una release aparte del repositorio, junto al APK:

<https://github.com/pedrojosealvarezgutierrez2005-art/tux/releases/tag/modelo-qwen2.5-0.5b>

No hay descargas ocultas: si no eliges archivo, Tux no baja nada de internet.

## Qué hace hoy

| Área | Estado |
|---|---|
| Modelo local | Cualquier GGUF que elijas, vía llama.cpp (SDK `llamabro`), CPU, contexto 4096. El APK no trae modelo. |
| Herramientas | 19: buscar en web, leer páginas, navegador propio (abrir, leer, pulsar, escribir), abrir apps, leer pantalla, pulsar por texto o coordenadas, escribir, deslizar, teclas del sistema, volumen, linterna, alarma, memoria y shell. |
| Control del teléfono | Servicio de accesibilidad propio. Sin root. Shizuku opcional por reflexión. |
| Voz | Reconocimiento de voz en español (prefiere el modo sin conexión). Tux trae una muestra de tu voz dentro de la app y mide tu tono y tu timbre; también puedes grabar más muestras. Habla con una voz parecida a la tuya (motor propio en la app). La cara mueve la boca mientras habla. |
| Cara animada | Pingüino dibujado con Canvas: respira, parpadea, brilla al escuchar y al pensar. |
| Lanzador | Pantalla de inicio propia con estética Tux-Linux (cian, magenta, fondo oscuro): reloj grande, fecha, batería, RAM y carga de CPU, cara de Tux con su estado, buscador, chips de categoría que pasan a la línea siguiente (Social / Trabajo / Juegos / Multimedia / Sistema / Otras) y dock con Tux, Terminal, Navegador y Sistema. Pulsación larga en una app abre su información. |
| Terminal | Pantalla propia con historial. Recuerda la carpeta en la que estabas (`cd` se guarda y la próxima vez abre ahí). Trae sus propios comandos dentro de la app (no hace falta instalar Termux, Termux:API ni proot): `ls`, `cd`, `pwd`, `cat`, `mkdir`, `rm`, `cp`, `mv`, `touch`, `echo texto > archivo`, `df -h`, `free`, `date`, `uname -a`, `whoami`, `id`, `getprop`, `pm list packages`, `am start`, `open`, `termux-battery-status`, `termux-clipboard-get/set`, `termux-toast`, `termux-vibrate`, `clear`, `help`, `comandos` (la lista completa), `diagnostico` y `ping`. También entiende frases en español: `apaga los datos moviles`, `enciende los datos moviles`, `apaga el wifi`, `enciende el wifi`, `red` o `estado`. Sin root abre el panel de internet para que toques el interruptor; con root o Shizuku lo cambia solo. Lo que no es propio va a un shell real (root o Shizuku si están). |
| Pantalla de bloqueo | Candado propio de Tux encima del candado de Android: hora, fecha, batería, cara y atajos a Tux y Terminal. Se desbloquea deslizando hacia arriba. El PIN de Android sigue igual. Necesita el permiso de dibujar sobre otras apps. Viene apagada. |
| Servicio en marcha | Servicio en primer plano que mantiene Tux despierto, se vuelve a arrancar cada 15 minutos y después de reiniciar el teléfono (si lo activas). |
| Servidor | El servidor es este mismo teléfono: HTTP en el puerto 8765, página web propia, servicio en primer plano. Sin servidor externo y sin coste. |
| Internet | Automático: con Wi-Fi e internet, el teléfono pide al router (UPnP) abrir el puerto 8765 hacia sí mismo y muestra la dirección pública. Sin internet, o en datos móviles, el servidor queda solo en la red local. |
| Vinculación | Código de 6 dígitos válido 2 minutos y token por dispositivo. Se pueden revocar dispositivos. |
| Actualizaciones | Consulta la última versión en GitHub Releases, avisa en la portada y descarga e instala el APK. En Ajustes → Actualizaciones hay un botón para **volver a la versión anterior** si una nueva falla. |
| Estados de Tux | Feliz si hablaste con él hace poco, aburrido tras 6 horas sin hablarle, dormido de 23:00 a 07:00 y trabajando mientras piensa. |

## El lanzador

La app se puede poner como pantalla de inicio: al pulsar Inicio, Android pregunta qué app usar;
elige **Tux** y marca "siempre". Si Tux no es el inicio, la portada muestra un aviso morado
«Tux no es tu pantalla de inicio»: al pulsarlo se pide el rol de inicio (Android 10 o más) y, si
no hay rol, se abre la página de apps predeterminadas. También está en Ajustes del launcher.
El lanzador está en `app/.../launcher/`:

- `LauncherActivity` pinta la portada, el buscador, los chips de categoría y la rejilla de apps.
- `PantallaInicio` comprueba si Tux es el inicio y pide el rol de inicio o abre los ajustes.
- La portada relee las apps y el estado de inicio al volver a ella, y mientras Tux no es el inicio
  vuelve a mirar cada 4 segundos para quitar el aviso solo. La búsqueda abre la primera app con
  la tecla de buscar y tiene una X para borrar.

### Simulador

`app/src/test/java/com/tux/assistant/SimuladorTest.kt` es un teléfono de prueba en el ordenador
(Robolectric). Corre el launcher, la terminal y las órdenes sin teléfono real:

```
gradle :app:testDebugUnitTest --tests "com.tux.assistant.SimuladorTest"
```

Prueba la comprobación de inicio con respuestas falsas de MIUI y de Tux, el rol de inicio, crear
carpetas, escribir y leer un archivo, `help`, `comandos`, `inicio` y las órdenes en español. No
prueba el micrófono, la accesibilidad ni internet: eso necesita el teléfono.
- `AppCatalog` lee las apps instaladas con el `PackageManager` y las agrupa por nombre y paquete.
- `SystemStats` lee batería, RAM y carga de CPU (`/proc/loadavg`), sin permisos y sin servicios.
- `TuxMood` guarda el último uso y calcula el estado de la cara.

El asistente sigue en **Tux** (dock).

## La terminal y sus comandos

`terminal/TerminalEnv` (en `Comandos.kt`) es un intérprete propio: separa las palabras, resuelve
rutas dentro de la carpeta de la app (`files/home` por defecto) y ejecuta los comandos escritos en
Kotlin. Por eso las funciones de Termux que se usan a diario ya vienen instaladas dentro de Tux:

- archivos: `ls`, `cd`, `pwd`, `cat`, `mkdir`, `rm`, `cp`, `mv`, `touch`, `echo`
- teléfono: `df`, `free`, `date`, `uname`, `whoami`, `id`, `getprop`
- apps: `pm list packages`, `am start -n paquete/.Clase`, `am start -d url`, `open paquete`
- API de Termux: `termux-battery-status`, `termux-clipboard-get`, `termux-clipboard-set`,
  `termux-toast`, `termux-vibrate`

Cuando el comando no es propio (por ejemplo `ps`, `dumpsys`, `settings`), pasa a `Shell.run`, que
usa root o Shizuku si existen. Sin ellos, solo ve la carpeta de la app.

## Pantalla de bloqueo y servicio

- Ajustes → **Pantalla de bloqueo y servicio** → *Mantener Tux en marcha* arranca
  `lock/GuardService`: un servicio en primer plano con notificación, que se reprograma cada 15
  minutos y arranca otra vez tras un reinicio (`BootReceiver`).
- *Pantalla de bloqueo de Tux* muestra `lock/LockActivity` cuando se enciende la pantalla.
  Es una vista encima del candado del sistema, no un reemplazo: el PIN y el patrón de Android
  siguen igual. Android exige el permiso de **dibujar sobre otras apps** para abrir esa pantalla
  desde el servicio.
- Las dos opciones vienen apagadas. Si algo no te gusta, apágalas y el teléfono sigue como antes.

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
tono y tu color, pero la pronunciación sigue siendo la del motor del sistema.

## Qué falta todavía

1. **Sincronización con PC (SSH, Syncthing, ntfy).** No está: hoy se pasa por el servidor web
   del teléfono o por el navegador.
2. **Wake word ("Hey Tux") con la pantalla apagada.** Dentro del chat sí funciona el modo
   manos libres. Con la pantalla apagada todavía no: el servicio mantiene Tux vivo, pero el
   micrófono solo se abre con la app delante.
3. **Clon de voz neuronal.** El motor actual copia tu tono y tu timbre (ver arriba). Un clon
   neuronal real en español necesita un modelo de clonación de unos 100 MB o más (por ejemplo
   NeuTTS Mini 1 o PocketTTS). No está integrado.
4. **Tamagotchi con Lottie.** Hay cara dibujada y estados, pero no animaciones Lottie ni widget.
5. **Pantalla de bloqueo completa.** La de Tux es una vista encima del candado del sistema:
   Android 11 no deja sustituir el candado sin root.
6. **Acceso desde otra red con datos móviles.** Ya está por UPnP y se abre solo con Wi-Fi e
   internet. Sin router con UPnP, o con datos móviles, hace falta un túnel. El acceso es HTTP:
   el token puede viajar sin cifrar, úsalo con gente de confianza.
7. **Pruebas en dispositivos reales.** El SDK de inferencia solo está verificado por su autor
   en un OnePlus 13; por eso Tux fuerza la CPU. Hay que probar en el Redmi M1908C3JGG.
8. **HTTPS en el servidor.** Hoy el token viaja en claro. Falta un certificado propio que se
   genere en el primer arranque.
9. **Herramientas sin recompilar.** `tools/ToolRegistry.kt` está en Kotlin fijo; falta que
   lea una lista de herramientas de un JSON.

## Revisión del código

Una revisión externa (diciembre de 2026) aprobó la estructura y dejó cuatro fallos pequeños.
El detalle, con archivo y línea, está en [docs/auditoria.md](docs/auditoria.md).

Lo que destacó: el `Mutex` de `Brain`, la CPU fija para MediaTek, la copia del modelo por
partes, las rutas canónicas de la terminal, el límite de 220 nodos de accesibilidad y
Shizuku por reflexión.

Los cuatro fallos están **corregidos en la 0.8.2**:

1. `echo "hola > mundo" > a.txt` ya escribe `hola > mundo` y no corta en el `>` de las
   comillas. El comando usa las palabras que ya separa el intérprete.
2. La voz ya no corta en 1200 caracteres: parte el texto en bloques de 1200 y los lee
   seguidos, con tu voz o con la del sistema.
3. Los WAV temporales se borran siempre, aunque llegue otra orden mientras Tux habla.
4. Las respuestas de las herramientas se cortan a 2000 caracteres (antes 3000-6000), para
   que el historial quepa en el contexto de 4096.

## Distribución

Google Play **no admite** apps que usan la accesibilidad para iniciar, planear y ejecutar
acciones de forma autónoma. Un asistente que pulsa por ti entra en esa prohibición. La vía
correcta es APK propio (esta carpeta `dist/`, una web o GitHub Releases).

GitHub Actions compila el APK en cada push: `.github/workflows/build.yml`.

## Firmar el APK de release

El APK `dist/tux-0.8.2-release.apk` ya está firmado. La clave está en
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

No hace falta ningún modelo: el APK lleva el motor y la IA se elige en la app.

```bash
export ANDROID_HOME=/ruta/al/sdk
gradle :app:assembleDebug        # Gradle 8.13, JDK 17, compileSdk 37
gradle :app:testDebugUnitTest    # pruebas del motor de voz
```

Para una prueba con el modelo dentro del APK (solo desarrollo), baja el GGUF y compila con
la opción:

```bash
./tools/traer_modelo.sh
gradle :app:assembleRelease -Ptux.incluirModelo=true
```

Sin esa opción, `model/` se ignora aunque tenga archivos.

## Uso

1. Instala el APK y abre Tux. Si quieres la IA, elige tu archivo GGUF en Ajustes → Modelo local.
2. Ajustes → Abrir accesibilidad → activa **Tux: control del teléfono**.
3. Ajustes → Quitar ahorro de batería, para que el modelo no se descargue de memoria.
4. Opcional: Ajustes → Pantalla de bloqueo y servicio → activa el candado de Tux y el servicio.
5. Para el servidor: enciende el interruptor de Ajustes → Servidor en este teléfono, conecta
   el otro dispositivo a la misma red o al punto de acceso y abre `http://IP:8765`. Genera el
   código en la app y escríbelo en la web.
6. Para usarlo desde otra red: deja activado **Abrir al internet cuando haya** (viene activado).
   El router debe tener UPnP activo. Al apagar el servidor, Tux quita el puerto del router.

## Estructura

```
app/src/main/java/com/tux/assistant/
  core/       Brain (modelo y bucle de herramientas), ModelStore (tu GGUF) y personalidad
  tools/      Las 19 herramientas, accesibilidad, navegador, shell
  acc/        Servicio de accesibilidad
  launcher/   Lanzador: portada, apps, estado y cara
  terminal/   Terminal y sus comandos propios (Comandos.kt)
  lock/       Candado de Tux, servicio en marcha y arranque tras reinicio
  updates/    Actualizaciones y vuelta a la versión anterior
  voice/      Altavoz, micrófono y grabación de muestras
  voz/        Motor de voz propio: MotorVoz y dsp/ (FFT, WAV, análisis, procesado)
  server/     HTTP propio, vinculación y servicio en primer plano
  ui/         Cara animada y pantalla de chat
app/src/main/assets/voz/tux.wav   muestra de voz incluida
```

## Créditos

- `io.github.whyisitworking:llamabro` — Apache-2.0 (llama.cpp, MIT).
- Qwen3 1.7B — Apache-2.0 (el modelo lo pones tú; no viaja en el APK).
- El código de Tux es tuyo.
