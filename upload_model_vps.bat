@echo off
REM ============================================================
REM  upload_model_vps.bat - put an MNN model package on the VPS
REM
REM  Usage:  upload_model_vps.bat [model_dir] [subdir]
REM          upload_model_vps.bat L:\Model qwen\offka_qwen15b_mnn qwen25-coder-15b
REM  Default model dir : L:\Model qwen\offka_qwen7b_mnn
REM  Default subdir    : (empty = flat /models/)
REM
REM  Target : root@2.26.10.70:/var/www/offka_models/models/[subdir]/
REM  Download URL: https://offagent.online/models/[subdir]/<file>
REM  (nginx serves only the host name offagent.online; the raw IP returns 404)
REM  The real work is done by upload_model_vps.ps1 - Posh-SSH/SFTP, files with a
REM  matching size on the server are skipped, then sha256 of every file is compared.
REM ============================================================
setlocal EnableExtensions

set "SRC=L:\Model qwen\offka_qwen7b_mnn"
set "SUB="
if not "%~1"=="" set "SRC=%~1"
if not "%~2"=="" set "SUB=%~2"

if "%SUB%"=="" (
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0upload_model_vps.ps1" -SrcDir "%SRC%"
) else (
    powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0upload_model_vps.ps1" -SrcDir "%SRC%" -SubDir "%SUB%"
)
set "RC=%ERRORLEVEL%"

echo.
if "%RC%"=="0" (
    echo Upload finished. Test in a browser or with curl:
    if "%SUB%"=="" (
        echo    https://offagent.online/models/config.json
    ) else (
        echo    https://offagent.online/models/%SUB%/config.json
    )
) else (
    echo Upload failed with code %RC%. Credentials live in Ai_files\vps_credentials.ps1
)
endlocal
exit /b %RC%
