@echo off
REM =============================================================================
REM install_debug.bat - установка app-debug.apk на смартфон (USB / WiFi adb)
REM Требует: собранный APK (сначала build_debug.bat) и включённый ADB на телефоне
==============================================================================

cd /d "%~dp0"

set "ADB=C:\Sdk\platform-tools\adb.exe"
set "APK=app\build\outputs\apk\debug\app-debug.apk"
set "PACKAGE=com.dewiar.offkaai"

if not exist "%ADB%" (
    echo adb.exe not found: %ADB%
    exit /b 1
)

if not exist "%APK%" (
    echo APK not found. Run build_debug.bat first.
    exit /b 2
)

echo Connected devices:
"%ADB%" devices

"%ADB%" install -r "%APK%"
if %ERRORLEVEL% NEQ 0 (
    echo INSTALL FAILED
    exit /b 3
)

echo Launching %PACKAGE% ...
"%ADB%" shell monkey -p com.dewiar.offkaai -c android.intent.category.LAUNCHER 1
exit /b 0
