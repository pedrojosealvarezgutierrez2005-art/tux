# Revisión del código de Tux

Esta página resume una revisión externa del código (diciembre de 2026) y las respuestas
del proyecto. Las líneas son las de ese momento; pueden moverse con los cambios.

## Lo que está bien

| Punto | Dónde | Por qué |
|---|---|---|
| `Mutex` en la carga y en cada pregunta | `core/Brain.kt:45` | Evita dos cargas del modelo a la vez y fugas de memoria. |
| Solo CPU para la IA | `core/Brain.kt:81` | Las GPU MediaTek (Helio P22 del Redmi 9) no están probadas con llama.cpp; la CPU no se bloquea. |
| Copia del modelo empaquetado | `core/Brain.kt:96` | Búfer de 1 MB, cuenta el porcentaje y escribe un `.part` antes de renombrar: un corte no deja un modelo roto. |
| Sin comprimir los `.gguf` | `app/build.gradle.kts` | El APK pesa más, pero el modelo se lee directo y no hay que descomprimirlo. |
| Rutas canónicas | `terminal/Comandos.kt:133` (`ruta`) | `canonicalFile` impide salir de la carpeta de la app con `../..`. |
| Límite del árbol de accesibilidad | `tools/AccessibilityBridge.kt:35` y `:39` | Corta a 220 nodos y 4000 caracteres: una pantalla grande no agota la memoria. |
| Shizuku por reflexión | `tools/Shell.kt:45` | La app compila sin la dependencia y el APK sigue ligero. |
| Token y JSON del servidor | `server/TuxServer.kt:220` y `:232` | Comprueba `x-tux-token` y protege el JSON con `runCatching`. |

## Errores confirmados y corregidos en la 0.8.2

1. **`echo` con `>` dentro de comillas.** `terminal/Comandos.kt`. Antes buscaba
   `" > "` en el texto completo, así que `echo "hola > mundo" > a.txt` cortaba en el `>` de
   dentro de las comillas. Ahora usa los argumentos que ya devuelve `partir` y busca el `>`
   como palabra suelta.
2. **La voz cortaba el texto en 1200 caracteres sin avisar.**
   `voz/MotorVoz.kt` y `voice/Speaker.kt`. Ahora `trocearTexto` parte el texto en bloques de
   1200 sin cortar palabras y se leen seguidos: con tu voz, bloque a bloque, y con la voz del
   sistema, en cola.
3. **Archivos temporales de la voz.** Si llegaba otra orden de hablar mientras sintetizaba,
   el trabajo se cancelaba y podía quedar un `tux_tts_*.wav` en la caché. Ahora se borran en
   un bloque `finally`, con cualquier salida.
4. **Contexto justo.** `core/Brain.kt` sigue con 4096 tokens y `autoCompact = true`, pero las
   herramientas devuelven como mucho 2000 caracteres (antes hasta 6000), así que el historial
   tiene sitio. Si el Redmi 9 va lento, se puede bajar a 2048 o usar un modelo 0.5B.

El APK de esta versión se compiló, pero los cuatro arreglos no se han probado todavía en un
Redmi 9 real.

## Ideas que se anotan (no están hechas)

- **Wake word local** ("Hey Tux"): con Porcupine (Picovoice) o un modelo pequeño de
  TensorFlow Lite que escuche un búfer de un segundo. Ya figura en "Qué falta todavía".
- **Daemon para la PC**: un programa en Rust o Python que hable con el servidor 8765 del
  teléfono con el mismo token. Es el primer paso de la sincronización con PC.
- **Herramientas sin recompilar**: que `tools/ToolRegistry.kt` lea un JSON de la tarjeta SD.
- **HTTPS con certificado propio** en el servidor, para que el token no viaje en claro.
