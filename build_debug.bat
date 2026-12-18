@echo off
REM ============================================================================
REM build_debug.bat - Offka_Ai: clean + assembleDebug
REM Log : F:\Dewiar\Projects\AI\Ai_files\build_log.txt
REM APK : app\build\outputs\apk\debug\app-debug.apk
==============================================================================

cd /d "%~dp0"

set "GRADLE_USER_HOME=D:\.gradle"
set "LOG_FILE=F:\Dewiar\Projects\AI\Ai_files\build_log.txt"

echo [build_debug] start %date% %time%> "%LOG_FILE%"

call gradlew.bat --no-daemon clean assembleDebug --console=plain --stacktrace 1>> "%LOG_FILE%" 2>&1

if %ERRORLEVEL% NEQ 0 (
    echo BUILD FAILED. See F:\Dewiar\Projects\AI\Ai_files\build_log.txt
    exit /b 1
)

echo ============ BUILD OK =============
dir "app\build\outputs\apk\debug\app-debug.apk"
exit /b 0
