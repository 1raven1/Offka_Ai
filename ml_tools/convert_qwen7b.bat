@echo off
REM Offka_Ai : convert Qwen2.5-Coder-7B raw HF model to MNN via MNN llmexport.py
REM Keys below are real options of ml_tools\MNN\transformers\llm\export\llmexport.py (argparse, lines 1084-1153).
REM NOTE: llmexport.py needs extra deps: onnx, onnxruntime, MNN(pymnn), datasets, peft, Pillow, Requests, yaspin.

setlocal
set "MLTOOLS=F:\Dewiar\Projects\AI\Offka_Ai\ml_tools"
set "VENV=%MLTOOLS%\venv\Scripts"
set "RAW=L:/Model qwen/qwen2.5-coder-7b-raw"
set "OUT=L:/Model qwen/offka_qwen7b_mnn"
set "LOG=F:\Dewiar\Projects\AI\Ai_files\convert_log.txt"

if not exist "%MLTOOLS%\venv\Scripts\python.exe" (
  echo [ERROR] venv not found: %VENV% >&2
  exit /b 1
)

call "%VENV%\activate.bat"
cd /d "%MLTOOLS%\MNN\transformers\llm\export"

REM --- refuse to export LFS pointer stubs (135 bytes instead of gigabytes) ---
set "RAWD=L:\Model qwen\qwen2.5-coder-7b-raw"
for %%f in (model-00001-of-00004.safetensors model-00002-of-00004.safetensors model-00003-of-00004.safetensors model-00004-of-00004.safetensors) do (
  if not exist "%RAWD%\%%f" (
    echo [ERROR] missing %%f - run ml_tools\download_qwen_raw.ps1
    exit /b 1
  )
  for %%s in ("%RAWD%\%%f") do (
    if %%~zs LSS 1000000 (
      echo [ERROR] %%f is only %%~zs bytes - still an LFS pointer. Run ml_tools\download_qwen_raw.ps1
      exit /b 1
    )
  )
)

echo ===== convert start %date% %time% ===== >> "%LOG%"
"%VENV%\python.exe" llmexport.py --path "%RAW%" --dst_path "%OUT%" --export mnn --quant_bit 4 --quant_block 64 --lm_quant_bit 4 --low_memory --verbose >> "%LOG%" 2>&1
set "RC=%ERRORLEVEL%"
echo ===== convert end rc=%RC% %date% %time% ===== >> "%LOG%"

echo Exit code: %RC%
echo Log: %LOG%
endlocal
exit /b %RC%

REM Optional real keys (add to the command line if needed):
REM   --tokenizer_path <dir>     separate tokenizer directory
REM   --type <arch>              force model type when auto-detection fails
REM   --low_memory               lower RAM usage during export
REM   --skip_weight              dry run: build pipeline without loading weights
REM   --mnnconvert <path>        local MNNConvert binary, otherwise pymnn is used
REM   --lm_quant_bit / --quant_block 0 (channel-wise)
REM   --test "your prompt"       quick inference check after export
