# Accompanies a server through the update from Minecraft 1.21 to 26.1 or newer.
# Run it in the server's folder while the server is stopped. See docs/UPGRADE-26.3.md.
#
#   migrate-worlds.ps1 prepare   before the update: back up everything, list all worlds
#   migrate-worlds.ps1 verify    after the update: compare all worlds to the newest backup
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('prepare', 'verify')]
    [string]$Step
)

$jar = Get-ChildItem 'plugins/build-lite*-all.jar' -ErrorAction SilentlyContinue |
    Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) {
    Write-Host "No plugins/build-lite-*-all.jar found. Are you in the server's folder?"
    exit 2
}

if ($Step -eq 'prepare') {
    java -jar $jar.FullName backup
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    java -jar $jar.FullName check
    exit $LASTEXITCODE
}

$backup = Get-ChildItem '../build-lite-backup-*' -Directory | Sort-Object Name | Select-Object -Last 1
if ($backup) {
    java -jar $jar.FullName verify --backup $backup.FullName
} else {
    Write-Host 'No backup found next to the server, only checking the worlds.'
    java -jar $jar.FullName verify
}
exit $LASTEXITCODE
