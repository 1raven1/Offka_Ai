# pull_model_rsync.ps1 - download an Offka model package from the VPS with rsync over SSH.
# Uses the WSL Ubuntu rsync client (it is already installed there) and the SSH key that already
# exists in WSL, so no password is typed and nothing new has to be installed on Windows.
#
#   .\pull_model_rsync.ps1 -SubDir qwen25-coder-7b
#   .\pull_model_rsync.ps1 -SubDir qwen25-coder-15b -Dest 'L:\Model qwen\from_vps'
#   .\pull_model_rsync.ps1 -SubDir qwen25-coder-7b -Files 'llm.mnn.weight'   # only one file
#
# Interrupted downloads continue from where they stopped (--partial --append-verify).

param(
    [string]$SubDir = 'qwen25-coder-15b',
    [string]$Dest = 'L:\Model qwen\from_vps',
    [string]$VpsHost = '2.26.10.70',
    [string]$VpsUser = 'root',
    [string]$RemoteBase = '/var/www/offka_models/models',
    [string[]]$Files = @(),
    [switch]$Compress,
    [switch]$ListOnly
)

$ErrorActionPreference = 'Stop'

function Convert-ToWslPath([string]$windowsPath) {
    # L:\Model qwen\from_vps  ->  /mnt/l/Model qwen/from_vps
    $p = $windowsPath.Replace('\', '/')
    if ($p.Length -ge 2 -and $p[1] -eq ':') {
        $drive = $p.Substring(0, 1).ToLower()
        return '/mnt/' + $drive + $p.Substring(2)
    }
    return $p
}

$remoteDir = $RemoteBase.TrimEnd('/') + '/' + $SubDir
$localWsl = Convert-ToWslPath $Dest
if (-not (Test-Path -LiteralPath $Dest)) { New-Item -ItemType Directory -Force -Path $Dest | Out-Null }
$wslLocal = ($localWsl.TrimEnd('/') + '/' + $SubDir + '/')

# The remote path must end with a slash, otherwise rsync copies the directory itself instead of its content.
if ($Files.Count -gt 0) {
    # Multiple -e style file list: rsync reads names from --files-from, paths stay relative to the package dir.
    $fileList = $Files -join ' '
    $remoteSource = $VpsUser + '@' + $VpsHost + ':' + $remoteDir + '/'
    $command = "rsync -avh --partial --append-verify --info=progress2"
    if ($Compress) { $command += ' -z' }
    $command += " --files-from <(printf '" + ($Files -join "\n") + "') -e 'ssh -o BatchMode=yes -o ConnectTimeout=15' " +
                $remoteSource + " '" + $wslLocal + "'"
} else {
    $flags = '-avh --partial --append-verify --info=progress2'
    if ($Compress) { $flags += ' -z' }
    $command = "rsync " + $flags + " -e 'ssh -o BatchMode=yes -o ConnectTimeout=15' " +
               $VpsUser + '@' + $VpsHost + ':' + $remoteDir + '/ ' + "'" + $wslLocal + "'"
}

if ($ListOnly) {
    Write-Host "== listing remote package: $remoteDir"
    & wsl.exe -e bash -lc ("ssh -o BatchMode=yes " + $VpsUser + "@" + $VpsHost + " 'ls -l " + $remoteDir + "; du -sh " + $remoteDir + "'")
    exit $LASTEXITCODE
}

Write-Host "== rsync from $remoteDir"
Write-Host "   to Windows folder: $Dest\$SubDir"
Write-Host '   interrupted runs continue automatically on the next start'
Write-Host ''

$startedAt = Get-Date
& wsl.exe -e bash -lc $command
$code = $LASTEXITCODE
$elapsed = (Get-Date) - $startedAt

Write-Host ''
if ($code -eq 0) {
    $localDir = Join-Path $Dest $SubDir
    # Never name this variable $files: PowerShell names are case-insensitive, so it would collide with
    # the typed parameter $Files ([string[]]) and silently turn FileInfo objects into file-name strings -
    # that is why the size line once printed 0.00 GB while listing 12 downloaded files.
    $downloaded = @(Get-ChildItem -LiteralPath $localDir -File -Recurse -ErrorAction SilentlyContinue)
    $totalBytes = 0L
    foreach ($item in $downloaded) { $totalBytes += $item.Length }
    $mbps = 0
    if ($elapsed.TotalSeconds -gt 1) { $mbps = ($totalBytes / 1MB) / $elapsed.TotalSeconds }
    Write-Host ('done in ' + $elapsed.ToString('hh\:mm\:ss') + ', files=' + $downloaded.Count +
                ', total=' + ($totalBytes / 1GB).ToString('0.00') + ' GB, average speed=' + $mbps.ToString('0.0') + ' MB/s')
    Write-Host "local package: $localDir"
} else {
    Write-Host ("rsync returned code $code - run the same command again, it continues from the partial files")
}
exit $code
