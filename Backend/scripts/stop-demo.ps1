$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot
$pidFile = "$backend/.local/demo-vite.pid"
if (Test-Path $pidFile) {
    $viteId = [int](Get-Content $pidFile)
    $process = Get-CimInstance Win32_Process -Filter "ProcessId=$viteId"
    if ($process -and $process.Name -eq 'node.exe' -and
        $process.CommandLine -match 'node_modules/vite/bin/vite\.js --host localhost --port 15188 --strictPort' -and
        (Get-NetTCPConnection -LocalPort 15188 -State Listen -ErrorAction SilentlyContinue).OwningProcess -contains $viteId) {
        Stop-Process -Id $viteId
    }
}
docker compose -f "$backend/docker-compose.yml" -p pjpoker-demo --env-file "$backend/.local/demo.env" down
if ($LASTEXITCODE) { throw 'Demo stop failed' }
