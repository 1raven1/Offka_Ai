@echo off
REM ============================================================
REM  push_model_test.bat - put an MNN model package onto the phone
REM  where the app can actually read it.
REM
REM  Usage:  push_model_test.bat [model_dir] [device_subdir]
REM          push_model_test.bat L:\Model qwen\offka_qwen15b_mnn models15b
REM  Default model dir : L:\Model qwen\offka_qwen15b_mnn
REM  Default subdir    : models15b   (app reads files/<subdir>)
REM
REM  Why two steps: files pushed into /sdcard/Android/data/... get the
REM  media_rw_data_file label and the app cannot read them, so they are
REM  copied into the app-private folder with run-as afterwards.
REM ============================================================
setlocal EnableExtensions EnableDelayedExpansion

set "ADB=C:\Sdk\platform-tools\adb.exe"
set "PKG=com.dewiar.offkaai"
set "MODEL_SRC=L:\Model qwen\offka_qwen15b_mnn"
set "SUBDIR=models15b"
if not "%~1"=="" set "MODEL_SRC=%~1"
if not "%~2"=="" set "SUBDIR=%~2"
set "STAGE=/storage/emulated/0/Android/data/%PKG%/files/_stage_%SUBDIR%"

if not exist "%ADB%" (
    echo [ERROR] adb not found: %ADB%
    exit /b 1
)
for %%n in (config.json llm.mnn llm.mnn.weight tokenizer.mtok) do (
    if not exist "%MODEL_SRC%\%%n" (
        echo [ERROR] missing %%n in "%MODEL_SRC%" - download or convert the package first.
        exit /b 1
    )
)

echo == connected devices ==
"%ADB%" devices -l
set /a DEV_COUNT=0
for /f "skip=1 tokens=1,2" %%d in ('"%ADB%" devices') do (
    if /I "%%e"=="device" set /a DEV_COUNT+=1
)
if "%DEV_COUNT%"=="0" (
    echo [ERROR] no authorized device. Connect the phone and accept the RSA prompt.
    exit /b 1
)

echo == push to staging folder ==
"%ADB%" shell "mkdir -p %STAGE%"
for %%f in ("%MODEL_SRC%\*") do (
    set "FNAME=%%~nxf"
    echo   --^> !FNAME!  (%%~zf bytes)
    "%ADB%" push "%%f" "%STAGE%/!FNAME!" || (
        echo [ERROR] adb push failed for !FNAME!
        exit /b 1
    )
)

echo == copy into the app-private folder ^(readable by the app^) ==
"%ADB%" shell "run-as %PKG% sh -c 'mkdir -p files/%SUBDIR% && cp %STAGE%/* files/%SUBDIR%/ && rm -rf %STAGE%'" || (
    echo [ERROR] run-as copy failed
    exit /b 1
)

echo == files in files/%SUBDIR% ==
"%ADB%" shell "run-as %PKG% ls -l files/%SUBDIR%"

echo.
echo ============================================================
echo  Model is in %PKG%:files/%SUBDIR%
echo  Quick engine test ^(keep the screen on, log tag OffkaAi^):
echo    "%ADB%" shell svc power stayon true
echo    "%ADB%" shell "am start -n %PKG/.MainActivity --es offka_autoload 1 --es offka_internal 1 --es offka_subdir %SUBDIR% --es offka_prompt 'Name three planets' --es offka_tokens 24"
echo    "%ADB%" logcat -s OffkaAi
echo  Or open the app, tab "Model", folder "%SUBDIR%", press Load.
echo ============================================================
endlocal
exit /b 0
