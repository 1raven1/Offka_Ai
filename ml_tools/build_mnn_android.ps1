# ml_tools/build_mnn_android.ps1
# Builds MNN 3.x + the LLM engine for Android arm64-v8a and copies the .so files into
# Offka_Ai\app\src\main\cpp\mnn\arm64-v8a so that the app CMakeLists.txt links them.
# Flag set follows MNN\project\android\build_64.sh (MNN_BUILD_FOR_ANDROID_COMMAND + NATIVE_*_OUTPUT).
# Run: powershell -ExecutionPolicy Bypass -File "F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\build_mnn_android.ps1"
# Experiment switches (defaults keep the known-good build):
#   ... -File build_mnn_android.ps1 -DequantGemm OFF          -> drop MNN_CPU_WEIGHT_DEQUANT_GEMM
#   ... -File build_mnn_android.ps1 -Arm82 OFF                -> drop ARMv8.2 (fp16) kernels
#   ... -File build_mnn_android.ps1 -BuildDir F:\...\build_arm64_nodequant -JniLibsOut F:\...\cpp\mnn_nodequant

param(
    [ValidateSet('ON', 'OFF')] [string] $DequantGemm = 'ON',
    [ValidateSet('ON', 'OFF')] [string] $Arm82 = 'ON',
    [string] $BuildDir = 'F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\build_arm64',
    [string] $JniLibsOut = 'F:\Dewiar\Projects\AI\Offka_Ai\app\src\main\cpp\mnn\arm64-v8a'
)

$ErrorActionPreference = 'Stop'

$Mnn     = 'F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\MNN'
$Build   = $BuildDir
$JniLibs = $JniLibsOut
$AiFiles = 'F:\Dewiar\Projects\AI\Ai_files'
$suffix  = if ($DequantGemm -eq 'ON' -and $Arm82 -eq 'ON') { '' } else { '_dg' + $DequantGemm.ToLower() + '_a82' + $Arm82.ToLower() }
$CfgLog  = Join-Path $AiFiles ("mnn_configure_log{0}.txt" -f $suffix)
$BuildLog = Join-Path $AiFiles ("mnn_build_log{0}.txt" -f $suffix)

$Ndk   = if ($env:ANDROID_NDK_HOME) { $env:ANDROID_NDK_HOME } else { 'C:\Sdk\ndk\28.2.13676358' }
$CMake = 'C:\Sdk\cmake\3.22.1\bin\cmake.exe'
$Ninja = 'C:\Sdk\cmake\3.22.1\bin\ninja.exe'

if (-not (Test-Path $Mnn))   { throw "MNN source not found: $Mnn" }
if (-not (Test-Path $Ndk))   { throw "NDK not found: $Ndk" }
if (-not (Test-Path $CMake)) { throw "cmake not found: $CMake" }
if (-not (Test-Path $Ninja)) {
    $Ninja = Get-ChildItem -Path (Join-Path $Ndk 'prebuilt') -Filter ninja.exe -Recurse -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty FullName
    if (-not $Ninja) { throw "ninja.exe not found" }
}

New-Item -ItemType Directory -Force -Path $Build, $JniLibs | Out-Null

function Show-Tail([string]$path) {
    if (Test-Path $path) {
        Write-Host "---- last 25 lines of $path ----"
        Get-Content $path -Tail 25 | ForEach-Object { Write-Host $_ }
    }
}

$flags = @(
    '-DCMAKE_TOOLCHAIN_FILE=' + (Join-Path $Ndk 'build\cmake\android.toolchain.cmake'),
    '-DCMAKE_BUILD_TYPE=Release',
    '-DANDROID_ABI=arm64-v8a',
    '-DANDROID_PLATFORM=android-26',
    '-DANDROID_STL=c++_static',
    '-DCMAKE_MAKE_PROGRAM=' + $Ninja,
    '-DMNN_BUILD_LLM=ON',
    '-DMNN_LOW_MEMORY=ON',
    '-DMNN_CPU_WEIGHT_DEQUANT_GEMM=' + $DequantGemm,
    '-DMNN_SUPPORT_TRANSFORMER_FUSE=ON',
    '-DMNN_ARM82=' + $Arm82,
    '-DMNN_OPENCL=ON',
    '-DMNN_VULKAN=OFF',
    '-DMNN_METAL=OFF',
    '-DMNN_BUILD_OPENCV=OFF',
    '-DMNN_BUILD_AUDIO=OFF',
    '-DMNN_SEP_BUILD=OFF',
    '-DMNN_BUILD_SHARED_LIBS=ON',
    '-DMNN_BUILD_TEST=OFF',
    '-DMNN_BUILD_BENCHMARK=OFF',
    # MNN's own error lines ("Cannot read model resource", "Load module failed") are what explains a load failure;
    # with logcat off they never reach the phone log and every failed load looks like a silent crash.
    '-DMNN_USE_LOGCAT=true',
    '-DMNN_USE_SSE=OFF',
    '-DMNN_BUILD_FOR_ANDROID_COMMAND=true',
    '-DNATIVE_LIBRARY_OUTPUT=.',
    '-DNATIVE_INCLUDE_OUTPUT=.',
    '-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384'
)

Write-Host "== configure (log: $CfgLog)"
$cfgCmd = '"' + $CMake + '" -S ' + $Mnn + ' -B ' + $Build + ' -G Ninja ' + ($flags -join ' ')
$cfgLine = $cfgCmd + ' > "' + $CfgLog + '" 2>&1'
cmd /c $cfgLine
if ($LASTEXITCODE -ne 0) { Show-Tail $CfgLog; throw "cmake configure failed (exit $LASTEXITCODE)" }

Write-Host "== build (log: $BuildLog)"
cmd /c ('"' + $CMake + '" --build ' + $Build + ' --config Release > "' + $BuildLog + '" 2>&1')
if ($LASTEXITCODE -ne 0) { Show-Tail $BuildLog; throw "MNN build failed (exit $LASTEXITCODE)" }

Write-Host "== collecting shared libraries"
$libs = Get-ChildItem -Path $Build -Filter '*.so' -Recurse | Where-Object { $_.FullName -notmatch 'CMakeFiles' }
foreach ($lib in $libs) { Copy-Item $lib.FullName -Destination (Join-Path $JniLibs $lib.Name) -Force }

# The official script also drops the libraries into NATIVE_LIBRARY_OUTPUT (= build dir).
Get-ChildItem $JniLibs -Filter '*.so' | ForEach-Object { Write-Host ("  {0}  {1:N1} MB" -f $_.Name, ($_.Length / 1MB)) }
Write-Host "libraries copied to $JniLibs"
