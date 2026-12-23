# Tux

Asistente personal nativo para Android. Corre un modelo de IA **dentro del teléfono**, controla
el teléfono por accesibilidad, tiene su propio navegador, habla y escucha, muestra una cara
animada y se puede usar como servidor desde otro dispositivo, con vinculación por código.

APKs: `dist/tux-0.2.0-release.apk` (firmado, arm64, Android 10 o superior) y
`dist/tux-0.2.0-debug.apk` (para probar).

## Qué hace hoy

| Área | Estado |
|---|---|
| Modelo local | Qwen3 1.7B Q4 vía llama.cpp (SDK `llamabro`), CPU, contexto 4096. Se descarga en el primer arranque. |
| Herramientas | 19: buscar en web, leer páginas, navegador propio (abrir, leer, pulsar, escribir), abrir apps, leer pantalla, pulsar por texto o coordenadas, escribir, deslizar, teclas del sistema, volumen, linterna, alarma, memoria y shell. |
| Control del teléfono | Servicio de accesibilidad propio. Sin root. Shizuku opcional por reflexión. |
| Voz | Reconocimiento de voz en español (prefiere el modo sin conexión) y voz del sistema. La cara mueve la boca mientras habla. |
| Cara animada | Pingüino dibujado con Canvas: respira, parpadea, brilla al escuchar y al pensar. |
| Servidor | HTTP embebido en el puerto 8765, página web propia, servicio en primer plano. |
| Vinculación | Código de 6 dígitos válido 2 minutos y token por dispositivo. Se pueden revocar dispositivos. |
| Personalidad | Prompt en español: breve, sin inventar datos, usa herramientas antes de responder. |

## Licencias de venta

Cada copia de Tux tiene una prueba gratis de 14 días. El servidor y la vinculación de
dispositivos necesitan una licencia activa. La licencia es un texto firmado con la clave
privada del vendedor: la app comprueba la firma con la clave pública que lleva dentro, así
que nadie puede inventar ni editar una licencia.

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

Límite: la firma no necesita internet, pero la app no puede contar dispositivos de otros
teléfonos sin un servidor. Para vender por suscripción y limitar el número total de
dispositivos hace falta un backend que emita las licencias.

## Qué falta todavía

1. **Clon de voz real.** La app graba 4 muestras de 20 segundos (24 kHz, mono) en
   `filesDir/voz/`, cada una con su texto en un `.txt` al lado. Hoy no hay motor de clonación
   libre que hable bien en español y corra en este teléfono: ZipVoice y PocketTTS de
   sherpa-onnx solo traen chino e inglés. Por eso Tux habla con la voz española del sistema.
   El siguiente paso es integrar sherpa-onnx cuando publique un modelo español de clonación.
2. **Acceso desde otra red.** Solo red local. Para internet hace falta un túnel (Tailscale,
   Cloudflare) o un relay propio.
3. **Servidor de licencias en la nube.** La firma de licencias es local. Un backend
   (por ejemplo Convex o Cloudflare Workers) daría suscripciones, límite por cuenta y
   revocación a distancia.
4. **Pruebas en dispositivos reales.** El SDK de inferencia solo está verificado por su autor en
   un OnePlus 13; por eso Tux fuerza la CPU. Hay que probar en el Redmi M1908C3JGG.

## Distribución

Google Play **no admite** apps que usan la accesibilidad para iniciar, planear y ejecutar
acciones de forma autónoma. Un asistente que pulsa por ti entra en esa prohibición. La vía
correcta es APK propio (esta carpeta `dist/`, una web o GitHub Releases).

GitHub Actions compila el APK en cada push: `.github/workflows/build.yml`.

## Firmar el APK de release

El APK `dist/tux-0.2.0-release.apk` ya está firmado. La clave está en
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

```bash
export ANDROID_HOME=/ruta/al/sdk
gradle :app:assembleDebug    # Gradle 8.13, JDK 17, compileSdk 37
```

El primer arranque descarga el modelo (unos 1.1 GB). Después funciona sin internet.

## Uso

1. Instala el APK y abre Tux. Espera la descarga del modelo.
2. Ajustes → Abrir accesibilidad → activa **Tux: control del teléfono**.
3. Ajustes → Quitar ahorro de batería, para que el modelo no se descargue de memoria.
4. Para el servidor: activa una licencia (Ajustes → Licencia), enciende el interruptor,
   conecta el otro dispositivo a la misma red y abre
   `http://IP:8765`. Genera el código en la app y escríbelo en la web.

## Estructura

```
app/src/main/java/com/tux/assistant/
  core/       Brain (modelo y bucle de herramientas) y personalidad
  tools/      Las 19 herramientas, accesibilidad, navegador, shell
  acc/        Servicio de accesibilidad
  voice/      Voz del sistema, micrófono y grabación de muestras
  license/    Licencias firmadas, prueba de 14 días e id del teléfono
  server/     HTTP propio, vinculación y servicio en primer plano
  ui/         Cara animada y pantalla de chat
```

## Licencias

- `io.github.whyisitworking:llamabro` — Apache-2.0 (llama.cpp, MIT).
- Qwen3 1.7B — Apache-2.0.
- El código de Tux es tuyo.
