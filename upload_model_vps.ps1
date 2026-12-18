# upload_model_vps.ps1
# Loads the converted MNN model set onto the Offka VPS (2.26.10.70) over SFTP and verifies checksums.
# Files already present on the server with the same size are skipped, so re-running is cheap.
# Run:  powershell -ExecutionPolicy Bypass -File "F:\Dewiar\Projects\AI\Offka_Ai\upload_model_vps.ps1"

param(
    [string]$SrcDir   = 'L:\Model qwen\offka_qwen7b_mnn',
    [string]$VpsHost  = '2.26.10.70',
    [string]$VpsUser  = 'root',
    [string]$RemoteBase = '/var/www/offka_models/models',
    # SubDir keeps several models side by side: https://offagent.online/models/<SubDir>/<file>
    [string]$SubDir   = ''
)

if ($SubDir -ne '') { $RemoteDir = "$RemoteBase/$SubDir" } else { $RemoteDir = $RemoteBase }

$ErrorActionPreference = 'Stop'
Import-Module Posh-SSH

# Credentials live outside the repository (Ai_files\vps_credentials.ps1) so this script is safe to commit.
$CredFile = Join-Path (Split-Path -Parent $PSScriptRoot) 'Ai_files\vps_credentials.ps1'
if (-not (Test-Path $CredFile)) {
    Write-Host "credentials file not found: $CredFile"
    exit 1
}
. $CredFile

# llm_config.json and embeddings_bf16.bin are optional: exported packages may keep the weights inside
# llm.mnn.weight only, and some packs ship just config.json + llm.mnn(.weight) + tokenizer.mtok.
$Required  = @('config.json', 'llm.mnn', 'llm.mnn.weight', 'tokenizer.mtok')

Write-Host "== local files: $SrcDir"
if (-not (Test-Path $SrcDir)) { Write-Host "source directory not found"; exit 1 }
foreach ($name in $Required) {
    $p = Join-Path $SrcDir $name
    if (-not (Test-Path $p)) { Write-Host "MISSING: $name - convert the model first (ml_tools\convert_qwen7b.bat)"; exit 1 }
}

$files = Get-ChildItem $SrcDir -File | Where-Object { $_.Name -ne 'upload.log' }
foreach ($f in $files) { Write-Host ("  {0}  {1:N0} bytes" -f $f.Name, $f.Length) }

$sec  = ConvertTo-SecureString $VpsPassword -AsPlainText -Force
$cred = New-Object System.Management.Automation.PSCredential($VpsUser, $sec)

Write-Host "== connecting to $VpsUser@$VpsHost"
$ssh = New-SSHSession -ComputerName $VpsHost -Port 22 -Credential $cred -AcceptKey -ConnectionTimeout 30
$sftp = New-SFTPSession -ComputerName $VpsHost -Port 22 -Credential $cred -AcceptKey

try {
    Invoke-SSHCommand -SessionId $ssh.SessionId -Command "mkdir -p $RemoteDir; chmod 755 $RemoteDir" | Out-Null

    if ($SubDir -ne '') {
        # Move only the loose FILES of an old flat upload into the new subfolder.
        # Never move directories: that would drag other model folders inside this one (seen on the VPS).
        Invoke-SSHCommand -SessionId $ssh.SessionId -Command "find $RemoteBase -maxdepth 1 -type f ! -name '.*' -exec mv -f {} $RemoteDir/ \;" | Out-Null
    }

    foreach ($f in $files) {
        $remote = "$RemoteDir/$($f.Name)"
        $sizeOut = (Invoke-SSHCommand -SessionId $ssh.SessionId -Command "test -f $remote && stat -c %s $remote || echo 0").Output
        $remoteSize = [long](($sizeOut | Select-Object -Last 1))
        if ($remoteSize -eq $f.Length) {
            Write-Host ("  skip (same size): {0}" -f $f.Name)
            continue
        }
        Write-Host ("  uploading: {0} ({1:N0} bytes)" -f $f.Name, $f.Length)
        Set-SFTPItem -SessionId $sftp.SessionId -Path $f.FullName -Destination $RemoteDir -Force | Out-Null
    }

    Write-Host '== server side check =='
    (Invoke-SSHCommand -SessionId $ssh.SessionId -Command "ls -l $RemoteDir; du -sh $RemoteDir; df -h /var | tail -2" -TimeOut 120).Output

    Write-Host '== sha256 compare =='
    $names = ($files | ForEach-Object { "'$RemoteDir/$($_.Name)'" }) -join ' '
    $remoteHashes = (Invoke-SSHCommand -SessionId $ssh.SessionId -Command "sha256sum $names" -TimeOut 900).Output
    foreach ($line in $remoteHashes) {
        $parts = $line -split '\s+'
        $rname = ($parts[1] -replace '.*/', '')
        $localFile = Join-Path $SrcDir $rname
        if (-not (Test-Path $localFile)) { Write-Host "  unexpected remote file: $rname"; continue }
        $localHash = (Get-FileHash -Algorithm SHA256 -LiteralPath $localFile).Hash.ToLower()
        $status = if ($localHash -eq $parts[0].ToLower()) { 'OK' } else { 'MISMATCH' }
        Write-Host ("  {0}  {1}" -f $rname, $status)
    }

    Write-Host ''
    Write-Host 'Download URLs (nginx root is /var/www/offka_models):'
    $urlPart = if ($SubDir -ne '') { "$SubDir/" } else { '' }
    foreach ($f in $files) { Write-Host ("  https://offagent.online/models/{0}{1}" -f $urlPart, $f.Name) }
}
finally {
    Remove-SFTPSession -SessionId $sftp.SessionId | Out-Null
    Remove-SSHSession -SessionId $ssh.SessionId | Out-Null
}
