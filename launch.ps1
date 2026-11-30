$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (-not (Get-Command java -ErrorAction SilentlyContinue)) { throw 'Install JDK 17 or later, then run again.' }
if (-not (Test-Path 'data/admissions.mv.db') -and -not $env:GDAS_ADMIN_PASSWORD) {
    $secret = Read-Host 'Choose the first admin password (12+ characters)' -AsSecureString
    $env:GDAS_ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('', $secret).Password
}
& java -jar target/ua-gdas-0.1.0.jar @args
exit $LASTEXITCODE
