# ml_tools/download_mnn_model.ps1  (v2)
# Downloads the ready-made MNN model package taobao-mnn/Qwen2.5-Coder-7B-Instruct-MNN into
# L:\Model qwen\offka_qwen7b_mnn in fixed HTTP Range pieces, then joins the pieces with "copy /b".
# Interrupted runs continue from the pieces that are already on disk (no re-download).
# Run: powershell -ExecutionPolicy Bypass -File "F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\download_mnn_model.ps1"

param(
    [string]$Repo = 'taobao-mnn/Qwen2.5-Coder-7B-Instruct-MNN',
    [string]$Dst  = 'L:\Model qwen\offka_qwen7b_mnn'
)

$ErrorActionPreference = 'Continue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$PartsRoot = Join-Path $Dst '.parts'
$Mirrors   = @('https://hf-mirror.com', 'https://huggingface.co')
$ChunkBytes = 128MB
$MaxAttemptsPerPiece = 40

New-Item -ItemType Directory -Force -Path $Dst | Out-Null
New-Item -ItemType Directory -Force -Path $PartsRoot | Out-Null

Write-Host "== listing files of $Repo"
$files = Invoke-RestMethod -Uri "https://huggingface.co/api/models/$Repo/tree/main?recursive=true" -TimeoutSec 40 |
    Where-Object { $_.type -eq 'file' -and $_.name -notmatch '^\.|README' } |
    Sort-Object { [int64]$_.size }
if (-not $files) { Write-Host 'no files listed'; exit 1 }

function Fetch-Piece([string]$url, [int64]$from, [int64]$to, [string]$outFile) {
    if (Test-Path $outFile) { Remove-Item $outFile -Force }
    $code = & curl.exe -sSL --connect-timeout 20 --retry 3 --retry-all-errors `
        --speed-limit 50000 --speed-time 180 `
        -H ("Range: bytes={0}-{1}" -f $from, $to) `
        -o $outFile -w '%{http_code}' $url 2>$null | Select-Object -Last 1
    if (-not (Test-Path $outFile)) { return 0 }
    $written = (Get-Item $outFile).Length
    if ($code -ne '206') { Remove-Item $outFile -Force; return 0 }   # 200/3xx means Range was ignored
    return $written
}

function Join-Pieces([string[]]$pieces, [string]$target) {
    # Joins binary pieces with cmd's "copy /b", in batches so the command line stays short.
    if ($pieces.Count -eq 0) { return }
    $i = 0
    while ($i -lt $pieces.Count) {
        $end = [Math]::Min($i + 23, $pieces.Count - 1)
        $batch = @($pieces[$i..$end])
        if ($i -gt 0) { $batch = @($target) + $batch }          # keep what is already joined
        $list = ($batch | ForEach-Object { '"' + $_ + '"' }) -join '+'
        cmd /c ('copy /b ' + $list + ' "' + $target + '.joined" >NUL') | Out-Null
        if (-not (Test-Path ($target + '.joined'))) { Write-Host '  JOIN FAILED'; return }
        Move-Item -LiteralPath ($target + '.joined') -Destination $target -Force
        foreach ($p in $batch) { if ($p -ne $target) { Remove-Item $p -Force -ErrorAction SilentlyContinue } }
        $i = $end + 1
    }
}

foreach ($entry in $files) {
    $name   = $entry.path
    $size   = [int64]$entry.size
    $target = Join-Path $Dst $name
    $partDir = Join-Path $PartsRoot ($name -replace '.*/', '')
    New-Item -ItemType Directory -Force -Path $partDir | Out-Null

    Write-Host ("== {0}  ({1:N0} bytes)" -f $name, $size)
    if ((Test-Path $target) -and (Get-Item $target).Length -eq $size) { Write-Host '   already complete'; continue }

    $pieceCount = [Math]::Ceiling($size / $ChunkBytes)
    $pieces = @()
    $ok = $true
    for ($p = 0; $p -lt $pieceCount; $p++) {
        $piecePath = Join-Path $partDir ('{0:D4}.bin' -f $p)
        $from = [int64]$p * $ChunkBytes
        $to   = [Math]::Min($from + $ChunkBytes, $size) - 1
        $want = $to - $from + 1

        if ((Test-Path $piecePath) -and (Get-Item $piecePath).Length -eq $want) {
            $pieces += $piecePath
            continue
        }
        $attempt = 0
        while ($true) {
            $attempt++
            if ($attempt -gt $MaxAttemptsPerPiece) { Write-Host ("   piece {0}: GIVE UP" -f $p); $ok = $false; break }
            $mirror = $Mirrors[($attempt - 1) % $Mirrors.Count]
            $url = "$mirror/$Repo/resolve/main/$name"
            $got = Fetch-Piece -url $url -from $from -to $to -outFile $piecePath
            if ($got -eq $want) { $pieces += $piecePath; break }
            Write-Host ("   piece {0}: got {1} of {2} from {3}, retrying" -f $p, $got, $want, $mirror)
            Start-Sleep -Seconds 5
        }
        if (-not $ok) { break }
    }

    if ($ok -and $pieces.Count -eq $pieceCount) {
        Join-Pieces -pieces $pieces -target $target
        Remove-Item $partDir -Recurse -Force -ErrorAction SilentlyContinue
        $final = if (Test-Path $target) { (Get-Item $target).Length } else { 0 }
        Write-Host ("   joined -> {0:N0} / {1:N0}" -f $final, $size)
    }
}

Write-Host '== result =='
Get-ChildItem $Dst -File | ForEach-Object { "  {0}  {1:N0}" -f $_.Name, $_.Length }
$missing = @()
foreach ($entry in $files) {
    $target = Join-Path $Dst $entry.path
    if (-not (Test-Path $target) -or (Get-Item $target).Length -ne [int64]$entry.size) { $missing += $entry.path }
}
if ($missing) { Write-Host ('INCOMPLETE: ' + ($missing -join ', ')); exit 1 }
Write-Host 'OK: model package is complete'
exit 0
