@echo off
REM ============================================================
REM copy_apk_to_backup.bat - APK + build log -> F:\Dewiar\Projects\AI\Ai_backup
=====================================================================

cd /d "%~dp0"

set "APK=app\build\outputs\apk\debug\app-debug.apk"
set "LOG_FILE=F:\Dewiar\Projects\AI\Ai_files\build_log.txt"
set "BACKUP_FOLDER=F:\Dewiar\Projects\AI\Ai_backup"

if not exist "%BACKUP_FOLDER%" mkdir "%BACKUP_FOLDER%"

if not exist "%APK%" (
    echo APK not found: %APK%
    exit /b 1
)

copy /y "%APK%" "%BACKUP_FOLDER%\app-debug.apk"
copy /y "%LOG_FILE%" "%BACKUP_FOLDER%\build_log.txt"

echo Copied to %BACKUP_FOLDER%
exit /b 0
