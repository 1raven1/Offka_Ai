@echo off
setlocal EnableExtensions
REM ============================================================
REM  pull_model_rsync.bat - download an Offka model package from the VPS with rsync.
REM  Double-click it. It uses WSL's rsync and the SSH key that already exists in WSL,
REM  so nothing is asked for and no new program has to be installed on Windows.
REM
REM  A broken or interrupted download continues from where it stopped: just run it again.
REM  Files land in L:\Model qwen\from_vps\<package>   (then push_model_to_phone.bat moves them
REM  into the phone, which is much faster than downloading 4 GB over HTTPS on the phone).
REM ============================================================

set "HERE=%~dp0"
set "DEST=L:\Model qwen\from_vps"

echo ============================================================
echo  Model download from offagent.online VPS via rsync over SSH
echo  Local folder: %DEST%
echo ============================================================
echo.
echo   [Y] Qwen2.5-Coder 1.5B  - about 0.9 GB, good for this phone
echo   [L] Qwen2.5-Coder 7B    - about 5.3 GB, slow on the phone but correct
echo   [N] cancel
choice /c YLN /m "Which model package?"
if errorlevel 3 exit /b 0
if errorlevel 2 (
    set "SUB=qwen25-coder-7b"
) else (
    set "SUB=qwen25-coder-15b"
)

echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%HERE%pull_model_rsync.ps1" -SubDir %SUB% -Dest "%DEST%"
set "RC=%ERRORLEVEL%"

echo.
if "%RC%"=="0" (
    echo Package is in: %DEST%\%SUB%
    echo Next step on the phone: push_model_to_phone.bat  "%DEST%\%SUB%"  models15b   (or models7b)
) else (
    echo rsync code %RC% - run the same choice again, it resumes from the partial files.
)
pause
endlocal
exit /b %RC%
