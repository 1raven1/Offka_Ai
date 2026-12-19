# push_model_to_phone.ps1 - copy a model package from the PC into the Offka app private folder.
# The phone is not rooted, so files go in through `run-as` of the debug build.
#
# Two things that cost hours to find out and are handled here:
#  1) Writing binary straight into `adb shell` corrupts it (the terminal eats 0x1A and rewrites line
#     breaks), which produced truncated model files before. So the file is encoded to base64, piped
#     through one adb call, decoded on the phone with toybox base64, and then the MD5 of the local file
#     and of the file inside the app are compared - a broken copy can never pass unnoticed.
#  2) `run-as <package> sh -c ...` starts in the application HOME directory (/data/user/0/<package>),
#     not in its files folder. The engine reads models from <home>/files/<subDir>, so every path here
#     carries the explicit "files/" prefix; without it the model lands next to `files` and the app
#     answers "model folder incomplete". A misplaced folder from an older run is removed.
#
#   .\push_model_to_phone.ps1 -SrcDir 'L:\Model qwen\from_vps\qwen25-coder-7b'  -PhoneSubDir models7b
#   .\push_model_to_phone.ps1 -SrcDir 'L:\Model qwen\from_vps\qwen25-coder-15b' -PhoneSubDir models15b

param(
    [string]$SrcDir = 'L:\Model qwen\from_vps\qwen25-coder-15b',
    [string]$PhoneSubDir = 'models15b',
    [string]$Adb = 'C:\Sdk\platform-tools\adb.exe',
    [string]$Package = 'com.agent.offkaai',
    [string[]]$Files = @('config.json', 'llm.mnn', 'llm.mnn.weight', 'tokenizer.mtok'),
    [string]$TempDir = 'L:\Model qwen\_push_tmp'
)

$ErrorActionPreference = 'Continue'

# The engine needs llm.mnn + llm.mnn.weight + (config.json or the legacy llm_config.json);
# tokenizer.mtok is needed to actually generate text, so it is pushed as well.
$remoteBase = 'files/' + $PhoneSubDir

function Encode-ToBase64File([string]$sourceFile, [string]$targetFile) {
    # Streaming encoder: 3 MB blocks (a multiple of 3, so every block encodes independently),
    # one base64 line per block. No padding characters appear in the middle of the stream.
    $in = [System.IO.File]::OpenRead($sourceFile)
    $out = [System.IO.StreamWriter]::new($targetFile, $false, (New-Object System.Text.UTF8Encoding $false))
    try {
        $blockSize = 3145728
        $block = New-Object byte[] $blockSize
        while ($true) {
            $read = $in.Read($block, 0, $blockSize)
            if ($read -le 0) { break }
            $part = New-Object byte[] $read
            [Array]::Copy($block, $part, $read)
            $out.Write([Convert]::ToBase64String($part))
            $out.Write("`n")
        }
    } finally {
        $in.Close()
        $out.Close()
    }
}

if (-not (Test-Path -LiteralPath $Adb)) { Write-Host "[ERROR] adb not found: $Adb"; exit 2 }
if (-not (Test-Path -LiteralPath $SrcDir)) { Write-Host "[ERROR] source folder not found: $SrcDir"; exit 2 }
if (-not (Test-Path -LiteralPath $TempDir)) { New-Item -ItemType Directory -Force -Path $TempDir | Out-Null }

Write-Host '== devices seen by adb'
& $Adb devices

$probe = (& $Adb shell "which base64" 2>&1 | Out-String).Trim()
if ($probe -notmatch '/base64') { Write-Host '[ERROR] the phone has no base64 tool, this method cannot work'; exit 3 }

Write-Host ''
Write-Host ("== target inside the app: " + $remoteBase)

# Clean up a folder that an older version of this script put into the home directory by mistake.
$misplaced = (& $Adb shell ("run-as " + $Package + " sh -c 'ls -d " + $PhoneSubDir + " 2>/dev/null'") 2>&1 | Out-String).Trim()
if ($misplaced -match ('^' + [regex]::Escape($PhoneSubDir) + '$')) {
    Write-Host ('   removing the misplaced folder in the home directory: ' + $PhoneSubDir + ' (a copy of every file is on this PC and on the VPS)')
    & $Adb shell ("run-as " + $Package + " sh -c 'rm -rf " + $PhoneSubDir + "'") 2>&1 | Out-Null
}

& $Adb shell ("run-as " + $Package + " mkdir -p " + $remoteBase) 2>&1 | Out-Null
# Leftovers from interrupted in-app downloads and old test probes only waste space.
& $Adb shell ("run-as " + $Package + " sh -c 'rm -f " + $remoteBase + "/*.part " + $remoteBase + "/_*'") 2>&1 | Out-Null

$totalBytes = 0L
$startedAt = Get-Date
$failedNames = @()

foreach ($name in $Files) {
    $local = Join-Path $SrcDir $name
    if (-not (Test-Path -LiteralPath $local)) {
        Write-Host ("[skip] " + $name + " is not present in " + $SrcDir)
        continue
    }

    $size = (Get-Item -LiteralPath $local).Length
    $totalBytes += $size
    $remote = $remoteBase + '/' + $name
    Write-Host ('pushing ' + $name + '   ' + ($size / 1MB).ToString('0.0') + ' MB ...')

    $b64File = Join-Path $TempDir ($name + '.b64')
    Encode-ToBase64File $local $b64File

    & $Adb shell ("run-as " + $Package + " sh -c 'rm -f " + $remote + "'") 2>&1 | Out-Null
    $command = '"' + $Adb + '" shell "run-as ' + $Package + ' sh -c ''base64 -d > ' + $remote + '''" < "' + $b64File + '"'
    & cmd /c $command
    $adbCode = $LASTEXITCODE
    Remove-Item -LiteralPath $b64File -Force -ErrorAction SilentlyContinue

    if ($adbCode -ne 0) {
        Write-Host ('[ERROR] adb failed for ' + $name + ' (exit code ' + $adbCode + ')')
        $failedNames += $name
        continue
    }

    # Verify the copy through MD5: a truncated file must never look like success.
    $deviceLine = (& $Adb shell ("run-as " + $Package + " md5sum " + $remote) 2>&1 | Select-Object -First 1 | Out-String).Trim()
    $localHash = (Get-FileHash -LiteralPath $local -Algorithm MD5).Hash.ToLower()
    if ($deviceLine -notmatch [regex]::Escape($localHash)) {
        Write-Host ('[ERROR] MD5 mismatch for ' + $name)
        Write-Host ('        device: ' + $deviceLine)
        Write-Host ('        local : ' + $localHash +  '  ' + $name)
        $failedNames += $name
        continue
    }
    Write-Host ('   ok, md5 matches: ' + $localHash)
}

$elapsed = (Get-Date) - $startedAt
$speedMb = 0
if ($elapsed.TotalSeconds -gt 1) { $speedMb = ($totalBytes / 1MB) / $elapsed.TotalSeconds }
Write-Host ''
Write-Host ('transferred ' + ($totalBytes / 1GB).ToString('0.00') + ' GB in ' + $elapsed.ToString('hh\:mm\:ss') +
            ', average speed of real model data=' + $speedMb.ToString('0.0') + ' MB/s')

Write-Host ''
Write-Host ('== files now inside the app (' + $remoteBase + '):')
& $Adb shell ("run-as " + $Package + " ls -l " + $remoteBase) 2>&1

if ($failedNames.Count -gt 0) {
    Write-Host ''
    Write-Host ('[FAILED] these files did not arrive intact: ' + ($failedNames -join ', '))
    exit 1
}

Write-Host ''
Write-Host 'Open the app, Model tab and press "Load into engine" - no download is needed anymore.'
exit 0
