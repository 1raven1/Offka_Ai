# ml_tools — инфраструктура MNN для Offka_Ai

Создано 2026-12-18. Git-операций в репозитории Offka_Ai не выполнялось (изменён только `.gitignore` как файл).

## Каталоги и пути

| Что | Путь |
|---|---|
| Рабочая папка tooling | `F:\Dewiar\Projects\AI\Offka_Ai\ml_tools` |
| Исходники MNN (клон, depth 1) | `F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\MNN` |
| Python venv | `F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\venv` |
| Модели — ссылка (junction) | `F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\models` → `L:\Model qwen` |
| Модели — физическое расположение | `L:\Model qwen` (диск L:, ~1.7 ТБ свободно) |
| Raw-модель (HF, пока без весов) | `L:\Model qwen\qwen2.5-coder-7b-raw` |
| Каталог экспорта MNN | `L:\Model qwen\offka_qwen7b_mnn` = в проекте `ml_tools\models\offka_qwen7b_mnn` |
| Python-интерпретатор системы | `C:\Users\xXxRaven1xXx\AppData\Local\Programs\Python\Python310\python.exe` (3.10.8) |
| cmake / ninja | `C:\Sdk\cmake\3.22.1\bin` |

Junction работает в обе стороны: файл, записанный в `ml_tools\models\...`, физически лежит на `L:\Model qwen\...`. Удалять junction только так: `cmd /c rmdir "F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\models"` (не `Remove-Item -Recurse` — иначе удалятся данные на L:).

## Активация venv

```powershell
cd F:\Dewiar\Projects\AI\Offka_Ai\ml_tools
.\venv\Scripts\Activate.ps1        # PowerShell
python -V                          # 3.10.8 (из venv)
deactivate                         # по завершении
```

Без активации — полный путь: `F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\venv\Scripts\python.exe`.

## Установленные Python-пакеты (venv)

`pip 26.3.1`, `torch 2.5.1+cu121 (cuda True)`, **`transformers 4.57.6`**, `accelerate 1.15.0`,
`sentencepiece 0.2.3`, `tokenizers 0.22.2`, `numpy 2.2.6`, `tqdm 4.70.2`, `safetensors 0.8.0`,
`huggingface_hub 0.36.2`, `protobuf 7.37.0`, `onnx 1.23.2`, `onnxruntime 1.23.2`, `MNN 3.6.2 (pymnn/mnnconvert)`,
`einops`, `Pillow`, `yaspin`.

Проверка CUDA после установки torch:

```powershell
.\venv\Scripts\python.exe -c "import torch;print(torch.__version__, torch.cuda.is_available(), torch.version.cuda, torch.cuda.get_device_name(0))"
```

Важно: transformers 5.x требует torch >= 2.6 — с torch 2.5.1 он отключает PyTorch-бэкенд и `llmexport.py` падает
(`ImportError: LlmModel requires the PyTorch library`). Рабочая пара: torch 2.5.1+cu121 + transformers 4.x.
Консоль cp1251 ломает вывод `yaspin` (UnicodeEncodeError) — перед запуском ставить `$env:PYTHONUTF8='1'`.

## Конвертация модели в MNN (llmexport)

Скрипт: `ml_tools\MNN\transformers\llm\export\llmexport.py`. Дополнительные зависимости из
`ml_tools\MNN\transformers\llm\export\requirements.txt` (`MNN`, `onnx`, `onnxslim`, `onnxruntime`,
`datasets`, `peft`, `Pillow`, `Requests`, `yaspin`) — по необходимости, версии не зафиксированы.

```powershell
cd F:\Dewiar\Projects\AI\Offka_Ai\ml_tools
.\venv\Scripts\Activate.ps1

# плейсхолдеры: <RAW_DIR> = L:\Model qwen\qwen2.5-coder-7b-raw, <OUT_DIR> = L:\Model qwen\offka_qwen7b_mnn
python .\MNN\transformers\llm\export\llmexport.py --path <RAW_DIR> --dst_path <OUT_DIR> --export mnn --quant_bit 4 --quant_block 64

# опции (реальные из llmexport.py, строки ~1084-1153):
#   --type <arch>            архитектура, если не определилась автоматически
#   --tokenizer_path <dir>   отдельный tokenizer
#   --export onnx|mnn        формат экспорта
#   --quant_bit 2|3|4|8|16   квантизация весов (16 = FP16)
#   --lm_quant_bit / --visual_quant_bit
#   --mnnconvert <path>      путь к локальному MNNConvert, иначе используется pymnn
#   --test "запрос"          быстрая проверка инференса после экспорта
#   --skip_weight            проверка конвейера без загрузки весов
```

Полный список: `python .\MNN\transformers\llm\export\llmexport.py --help`.

## Сборка Android-библиотек MNN (готово)

Свой скрипт: `ml_tools\build_mnn_android.ps1` — он же используется для обновления движка.

```powershell
# обычная сборка (результат в app\src\main\cpp\mnn\arm64-v8a\)
powershell -ExecutionPolicy Bypass -File F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\build_mnn_android.ps1

# экспериментальный вариант в отдельный каталог (не трогает рабочий libMNN.so)
powershell -ExecutionPolicy Bypass -File F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\build_mnn_android.ps1 `
  -Arm82 OFF -BuildDir F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\build_arm64_noarm82 `
  -JniLibsOut F:\Dewiar\Projects\AI\Offka_Ai\app\src\main\cpp\mnn_noarm82\arm64-v8a
```

Параметры скрипта: `-DequantGemm ON|OFF`, `-Arm82 ON|OFF`, `-BuildDir <каталог cmake>`, `-JniLibsOut <куда положить .so>`.

- Исходники `ml_tools\MNN`, NDK `C:\Sdk\ndk\28.2.13676358`, CMake+Ninja `C:\Sdk\cmake\3.22.1\bin`.
- Ключи (как в `MNN\project\android\build_64.sh`): `-DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26
  -DANDROID_STL=c++_static -DMNN_BUILD_LLM=ON -DMNN_LOW_MEMORY=ON -DMNN_CPU_WEIGHT_DEQUANT_GEMM=ON
  -DMNN_SUPPORT_TRANSFORMER_FUSE=ON -DMNN_ARM82=ON -DMNN_OPENCL=ON -DMNN_SEP_BUILD=OFF
  -DMNN_BUILD_FOR_ANDROID_COMMAND=true -DNATIVE_LIBRARY_OUTPUT=. -DNATIVE_INCLUDE_OUTPUT=.`.
- Замечание 2026-12-18: `MNN_CPU_WEIGHT_DEQUANT_GEMM` в MNN 3.6.2 **удалена** (`MNN\CMakeLists.txt:111`) — OFF/ON даёт побайтово одинаковый `libMNN.so`. Из флага сборки реально меняется только `-DMNN_ARM82` (7 666 776 B → 7 488 760 B).
- Результат копируется в `app\src\main\cpp\mnn\arm64-v8a\libMNN.so` (7.67 МБ; Express и `Transformer::Llm` внутри).
  Проверка: `llvm-nm -D libMNN.so | Select-String Transformer3Llm`.
- Логи: `Ai_files\mnn_configure_log.txt`, `Ai_files\mnn_build_log.txt`.

Конвертация модели (готовый скрипт): `ml_tools\convert_qwen7b.bat` — `llmexport.py --quant_bit 4 --quant_block 64
--lm_quant_bit 4 --low_memory`; перед запуском проверяет, что safetensors не остались LFS-заглушками.
Скачивание модели: `ml_tools\download_qwen_raw.ps1` (Range-докачка; размеры из HF tree API).

## Готовые MNN-пакеты и проверка на ПК

Скачать готовый пакет (быстрее своей конвертации 15 ГБ raw):

```powershell
powershell -ExecutionPolicy Bypass -File F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\download_mnn_model.ps1 `
  -Repo taobao-mnn/Qwen2.5-Coder-7B-Instruct-MNN -Dst L:\Model qwen\offka_qwen7b_mnn
```

Проверить пакет тем же MNN 3.6.2 на ПК, прежде чем нести его на телефон:

```powershell
$env:PYTHONUTF8 = '1'
.\venv\Scripts\python.exe .\test_llm_pc.py "L:\Model qwen\offka_qwen7b_mnn" 32 "What is 2+2? Answer with a single number."
```

Важно: `set_config()` вызывается **после** `load()` (значения, заданные до загрузки, перезаписываются конфигом модели),
`max_new_tokens` передаётся только через `set_config`, у `response()` такого аргумента нет.

## Что требует приложение на телефоне

- В каталоге модели обязателен **`config.json`** (не `llm_config.json`) — иначе `Llm::load()` возвращает false молча.
- Модель должна лежать во внутреннем каталоге приложения. Файлы после `adb push` в
  `Android/data/com.dewiar.offkaai/files` помечены `media_rw_data_file` и приложением не читаются:
  `adb shell run-as com.dewiar.offkaai sh -c 'mkdir -p files/models && cp /storage/emulated/0/Android/data/com.dewiar.offkaai/files/models/* files/models/'`.
- Кэш mmap движка изолирован на модель: `files/engine_cache/<имя модели>_<размер llm.mnn.weight>`. Общий кэш для
  двух моделей даёт мусорный вывод («HHH…») и падение скорости — MNN называет кэш-файлы весов по precision/memory/power
  без идентификатора модели. Если кэш испорчен: `adb shell run-as com.dewiar.offkaai rm -rf files/engine_cache`.
- Тест из консоли (лог в logcat-теге `OffkaAi`, экран должен гореть):
  `adb shell am start -n com.dewiar.offkaai/.MainActivity --es offka_autoload 1 --es offka_internal 1 --es offka_subdir models7b --es offka_prompt 'Name three planets' --es offka_tokens 24`
  (`--es offka_nommap 1` — без mmap, `--es offka_cached_mmap 1` — разрешить переиспользование кэша,
  `--es offka_cfg precision=normal,memory=high` — override конфига движка).

## Статус (обновлено 2026-12-18, этап 2)

- `libMNN.so` собрана и подключена к приложению: APK содержит `lib/arm64-v8a/libMNN.so` + `liboffka_llm_jni.so`.
- Git-операции в Offka_Ai не выполнялись (правило AGENTS.md): ни commit, ни push. `git clone` MNN — разрешённое стороннее клонирование.
- safetensors в `L:\Model qwen\qwen2.5-coder-7b-raw`: LFS-заглушки удалены, веса докачиваются (`download_qwen_raw.ps1`).
- Пробный прогон `llmexport.py --skip_weight` проходит загрузку модели и экспорт ONNX; полная конвертация — после завершения докачки весов.

## Статус (обновлено 2026-12-18, этап 2c)

- Движок на SM-A736B отвечает корректно: `Qwen2.5-0.5B-Instruct-MNN` — prefill ≈45–50 tok/s, decode ≈12–14 tok/s;
  `Qwen2.5-Coder-7B-Instruct-MNN` после изоляции mmap-кэша — правильный ответ, но prefill ≈1.9 tok/s и decode ≈0.6 tok/s
  (RSS ≈3.07 ГБ): 4.4 ГБ весов не умещаются в RAM телефона. Практичный размер модели для этого аппарата — 0.5–1.5 Б.
- Скачанный raw 0.5B (`L:\Model qwen\qwen2.5-0.5b-raw`, `model.safetensors` = 988 097 824 B) сконвертирован
  `llmexport.py --quant_block 64`, но экспорт оборвался на шаге «convert onnx → MNN» (на выходе только 244 КБ `llm.mnn`) —
  требуется повтор с бо́льшим количеством свободной RAM.
- Качается `taobao-mnn/Qwen2.5-Coder-1.5B-Instruct-MNN` → `L:\Model qwen\offka_qwen15b_mnn`.
