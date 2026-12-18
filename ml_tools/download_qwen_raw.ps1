# ml_tools/download_qwen_raw.ps1
# Downloads / resumes Qwen2.5-Coder-7B-Instruct into the raw model folder with HTTP Range resume.
# File sizes come from the Hugging Face tree API (no token needed); each file is retried until its
# real size is reached, so an interrupted run continues where it stopped.
# Run: powershell -ExecutionPolicy Bypass -File "F:\Dewiar\Projects\AI\Offka_Ai\ml_tools\download_qwen_raw.ps1"
# Other models: ... -File download_qwen_raw.ps1 -Repo Qwen/Qwen2.5-0.5B-Instruct -Dst L:\Model qwen\qwen2.5-0.5b-raw

param(
    [string] $Repo = 'Qwen/Qwen2.5-Coder-7B-Instruct',
    [string] $Dst  = 'L:\Model qwen\qwen2.5-coder-7b-raw',
    [string] $LogFile = 'F:\Dewiar\Projects\AI\Ai_files\model_download_log.txt'
)

$ErrorActionPreference = 'Continue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Mirror = 'https://huggingface.co'
$Log    = $LogFile
$Mirror = 'https://huggingface.co'

New-Item -ItemType Directory -Force -Path $Dst | Out-Null

Write-Host "== reading the file list and sizes from the HF tree API"
try {
    $tree = Invoke-RestMethod -Uri "$Mirror/api/models/$Repo/tree/main?recursive=true" -TimeoutSec 40
} catch {
    Write-Host "API error: $($_.Exception.Message)"
    exit 1
}

$wanted = @($tree | Where-Object { $_.path -notmatch '(^\.|README|LICENSE)' } | ForEach-Object {
    [pscustomobject]@{ Name = $_.path; Size = [int64]$_.size }
})
if ($wanted.Count -eq 0) { Write-Host 'no files listed'; exit 1 }

$curl = if (Get-Command curl.exe -ErrorAction SilentlyContinue) { 'curl.exe' } else { "$env:SystemRoot\System32\curl.exe" }

foreach ($entry in $wanted) {
    $name  = $entry.Name
    $size  = $entry.Size
    $local = Join-Path $Dst $name
    New-Item -ItemType Directory -Force -Path (Split-Path $local) | Out-Null

    for ($attempt = 1; $attempt -le 40; $attempt++) {
        $have = if (Test-Path $local) { (Get-Item $local).Length } else { 0 }
        if ($size -gt 0 -and $have -ge $size) { break }

        Write-Host ("[{0,2}/40] {1}: {2} / {3} bytes" -f $attempt, $name, $have, $size)
        # -C - continues from the current file size; --speed-limit aborts a dead connection.
        & $curl -sSL --fail --retry 6 --retry-all-errors --connect-timeout 20 `
            --speed-limit 120000 --speed-time 90 -C - `
            --user-agent "offka-download/1.0" `
            -o $local "$Mirror/$Repo/resolve/main/$name" 2>&1 |
            ForEach-Object { "$(Get-Date -Format s) $name : $_" } | Tee-Object -FilePath $Log -Append

        Start-Sleep -Seconds 4
    }

    $final = if (Test-Path $local) { (Get-Item $local).Length } else { 0 }
    Write-Host ("{0}: {1} / {2} bytes" -f $name, $final, $size)
}

Write-Host "== verification"
$rows = foreach ($entry in $wanted) {
    $local = Join-Path $Dst $entry.Name
    $actual = if (Test-Path $local) { (Get-Item $local).Length } else { 0 }
    [pscustomobject]@{ Name = $entry.Name; Expected = $entry.Size; Actual = $actual; Ok = ($actual -ge $entry.Size) }
}
$rows | Format-Table -AutoSize

$missing = @($rows | Where-Object { -not $_.Ok })
if ($missing.Count -gt 0) {
    Write-Host ('INCOMPLETE: ' + ($missing.Name -join ', '))
    exit 1
}

Write-Host "OK: raw model is complete in $Dst"
exit 0
