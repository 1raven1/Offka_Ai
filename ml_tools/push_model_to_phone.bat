@echo off
setlocal EnableExtensions
REM ============================================================
REM  push_model_to_phone.bat - put a downloaded model package into the phone app.
REM  Double-click it, or pass the folder and the in-app directory as arguments:
REM      push_model_to_phone.bat "L:\Model qwen\from_vps\qwen25-coder-7b" models7b
REM  The phone must be connected by USB with debugging enabled (adb is at C:\Sdk\platform-tools).
REM ============================================================

set "HERE=%~dp0"
set "SRC=%~1"
if "%SRC%"=="" set "SRC=L:\Model qwen\from_vps\qwen25-coder-15b"
set "PHONE_DIR=%~2"
if "%PHONE_DIR%"=="" (
    echo.
    echo   [Y] models15b  - for the 1.5B package
    echo   [L] models7b   - for the 7B package
    echo   [N] cancel
    choice /c YLN /m "Which in-app model folder?"
    if errorlevel 3 exit /b 0
    if errorlevel 2 (set "PHONE_DIR=models7b") else (set "PHONE_DIR=models15b")
)

echo Pushing from: %SRC%   into files\%PHONE_DIR% of com.agent.offkaai
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%HERE%push_model_to_phone.ps1" -SrcDir "%SRC%" -PhoneSubDir "%PHONE_DIR%"
set "RC=%ERRORLEVEL%"
echo.
pause
endlocal
exit /b %RC%
