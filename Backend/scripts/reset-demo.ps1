$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot
if ((Read-Host 'Type RESET pjpoker-demo to erase only the Demo database') -cne 'RESET pjpoker-demo') {
    Write-Output 'Reset cancelled'
    return
}
& "$PSScriptRoot/stop-demo.ps1"
$project = docker volume inspect pjpoker-demo_pgdata --format '{{index .Labels "com.docker.compose.project"}}'
if ($LASTEXITCODE -or $project -ne 'pjpoker-demo') { throw 'Demo volume identity check failed' }
docker volume rm pjpoker-demo_pgdata
if ($LASTEXITCODE) { throw 'Could not reset demo volume' }
& "$PSScriptRoot/start-demo.ps1"
