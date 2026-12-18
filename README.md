# Offka_Ai — локальный ИИ-агент на Android (Этап 1: каркас)

Android-приложение (Kotlin + Jetpack Compose, Material 3), которое позже получит
локальную модель Alibaba MNN-LLM и станет офлайн-агентом телефона.

## Окружение сборки (эта машина)

| Компонент | Версия | Где |
|---|---|---|
| Gradle | 8.14 (кэш `D:\.gradle\wrapper\dists`) | обёртка в проекте |
| Android Gradle Plugin | 8.6.0 | кэш модулей `D:\.gradle` |
| Kotlin + Compose compiler | 2.0.20 | `gradle/libs.versions.toml` |
| JDK | 21 (Oracle), также Adoptium 17 в `D:\.gradle\jdks` | PATH / JAVA_HOME |
| Android SDK | compileSdk/targetSdk 35, build-tools 35.0.0 | `C:\Sdk` (`local.properties`) |
| NDK | r28c = 28.2.13676358 (зафиксирован в `app/build.gradle.kts`) | `C:\Sdk\ndk` |
| CMake | 3.22.1 | `C:\Sdk\cmake` |

Целевой ABI один: **arm64-v8a**.

## Запуск сборки (Windows, без WSL)

```bat
build_debug.bat        REM clean + assembleDebug, лог: Ai_files\build_log.txt
install_debug.bat      REM adb install -r app-debug.apk и запуск на телефоне
copy_apk_to_backup.bat REM APK + лог в Ai_backup
```

## Структура модуля `app`

```
app/src/main/java/com/dewiar/offkaai/
  MainActivity.kt
  ui/         MainScreen.kt, theme/      - три экрана: Chat / Model / Settings
  engine/     LlmBridge.kt (JNI facade), ModelManagerScreen.kt, SettingsScreen.kt
  agent/      AccessibilityMonitorService.kt, ScreenNodeParser.kt, SystemActionExecutor.kt
  downloader/ AppPaths.kt, DownloadState.kt, ModelDownloader.kt, ModelDownloadService.kt
app/src/main/cpp/       CMakeLists.txt + engine_stub.cpp (заготовка под libMNN.so / libllm.so)
```

## Ключевые настройки

- `android:largeHeap="true"` — модели в RAM занимают гигабайты.
- `ndk { abiFilters += ["arm64-v8a"] }` — один ABI в APK.
- `androidResources.noCompress = [mnn, weight, txt, json, gguf, safetensors, bin]` — веса не сжимаются (иначе MNN mmap читает битые данные).
- Модель лежит в `getExternalFilesDir("models")` = `/sdcard/Android/data/com.dewiar.offkaai/files/models`.

## Что уже работает сейчас

- Скачивание файла модели по HTTP(S) с VPS через foreground-сервис (`dataSync`) с прогрессом и проверкой SHA-256.
- Экран Model показывает список файлов в папке `models/` и статус загрузки.
- `LlmBridge.loadModel()` существует, но нативная часть — заглушка: реальный MNN подключается на этапе 2.

## Следующий шаг (этап 2)

Собрать/скачать `libMNN.so` + `libllm.so`, положить в `app/src/main/cpp/mnn/<abi>/`,
раскомментировать блок импорта в `app/src/main/cpp/CMakeLists.txt` и заменить
`engine_stub.cpp` на настоящий JNI-мост с потоковой генерацией.
