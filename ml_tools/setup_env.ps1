# ml_tools/setup_env.ps1
# Creates the Python environment used to convert Qwen2.5-Coder-7B-Instruct into an MNN package.
# Run:  powershell -ExecutionPolicy Bypass -File "F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\setup_env.ps1"

$ErrorActionPreference = 'Stop'

$Python = 'C:\Users\xXxRaven1xXx\AppData\Local\Programs\Python\Python310\python.exe'
$Venv   = 'F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\venv'
$Log    = 'F:\Dewiar\Projects\AI\Ai_files\setup_env_log.txt'

if (-not (Test-Path $Python)) { throw "Python 3.10 not found at $Python" }

Write-Host "== creating venv: $Venv"
& $Python -m venv $Venv

$Pip = Join-Path $Venv 'Scripts\pip.exe'

# torch must be >= 2.6 because the MNN llmexport scripts in this checkout target transformers 5.x.
Write-Host "== installing torch (CUDA wheels, toolkit not required - driver 591.74 is enough)"
& $Pip install --upgrade pip
& $Pip install "torch>=2.6" --index-url https://download.pytorch.org/whl/cu124
& $Pip install transformers accelerate sentencepiece tokenizers numpy tqdm safetensors huggingface_hub protobuf

# MNN python wheel provides MNNConvert, which llmexport.py uses when no local build exists.
Write-Host "== installing MNN (MNNConvert)"
& $Pip install MNN

& (Join-Path $Venv 'Scripts\python.exe') -c "import torch, transformers; print('torch', torch.__version__, 'cuda', torch.cuda.is_available(), 'transformers', transformers.__version__)" *>&1 |
    Tee-Object -FilePath $Log

Write-Host "== done. Log: $Log"
