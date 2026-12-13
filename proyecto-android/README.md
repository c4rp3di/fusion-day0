# Day0 — conciencia situacional y supervivencia (Android nativo, offline-first)

Proyecto Gradle estándar (Kotlin + Jetpack Compose, MVVM, Room, DataStore, Coroutines).
Compatible con Fusion: AGP 8.5.0 · Kotlin 1.9.24 · KSP · Gradle 8.7 · compileSdk 34 · minSdk 26.
Paquete: `com.day0.survival`.

## Módulos
- Panel con modos Normal / Senderismo / Crisis / Largo plazo, alertas proactivas y estado de energía/suministros.
- Navegación: brújula con declinación, GPS + navegación inercial (pasos + rumbo), puntos, tracks, "volver por aquí", GPX, cielo (sol/luna).
- Altímetro híbrido (GPS Kalman + barómetro si existe) y meteorología (pronóstico descargado + manual + sensor).
- IA local: RAG sobre guías offline (siempre disponible) + LLM local: MediaPipe (.task/.bin) y llama.cpp (GGUF, opcional).
- Guías offline (94), catálogo de especies con fichas (Wikipedia, GBIF, Duke) con búsqueda BM25, modo guiado por voz (TTS + comandos de voz), metrónomo RCP, triaje START.
- Recursos: inventario con caducidades, autonomía agua/comida, listas, plantillas, calculadoras, huerto.
- Visión: OCR y códigos de barras (ML Kit offline), clasificador TFLite importable, pulso por cámara (PPG).
- Comunicaciones: malla BLE (24 bytes, TTL), malla UDP LAN, puente Meshtastic (TCP y BLE), SMS/webhook "señal fantasma", SOS completo.
- Biblioteca offline de manuales en PDF (supervivencia, salud, oficios, conservas) con visor integrado y opción de añadir los tuyos.
- Energía, Bóveda cifrada (PBKDF2 + AES-GCM), Bitácora, Ajustes, copia de seguridad JSON.

## Activar llama.cpp (GGUF)
En `gradle.properties` cambia `day0.llama=false` a `true` SOLO cuando el proyecto base ya compile.
Descarga llama.cpp (etiqueta `b5000`, ver `app/src/main/jni/CMakeLists.txt`) durante la compilación.
Si la API de esa versión no coincide, cambia el `GIT_TAG` o desactívalo: el resto de la app no depende de ello.

## Modelos
Importa o descarga en IA → Gestor de modelos. Ejemplos: Gemma 2B/3 cuantizado (.task) para MediaPipe,
Qwen2.5 1.5B / Llama 3.2 en GGUF Q4_K_M para llama.cpp.
