$ErrorActionPreference = 'Stop'
$backend = Split-Path $PSScriptRoot
Push-Location $backend
try {
    $file = '.local/demo.env'
    New-Item -ItemType Directory -Force .local | Out-Null
    if (!(Test-Path $file)) {
        $volume = docker volume ls -q --filter 'label=com.docker.compose.project=pjpoker-demo'
        if ($LASTEXITCODE -or $volume) { throw 'Cannot initialize credentials for the demo volume' }
        $bytes = New-Object byte[] 48
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
        @(
            "DB_PASSWORD=$([guid]::NewGuid().ToString('N'))"
            "JWT_SECRET=$([Convert]::ToBase64String($bytes))"
            'SPRING_PROFILES_ACTIVE=dev'
            'DB_NAME=pjpoker_demo'
            'PORT=18088'
            'COOKIE_SECURE=false'
            'BOOTSTRAP_ENABLED=true'
            'BOOTSTRAP_USERNAME=admin'
            'BOOTSTRAP_EMAIL=admin@example.test'
            'BOOTSTRAP_PASSWORD=Admin@123-Demo'
            'CORS_ORIGINS=http://localhost:15188'
        ) | Set-Content -Encoding ASCII $file
    }
    foreach ($line in Get-Content $file) {
        $key, $value = $line -split '=', 2
        Set-Item "Env:$key" $value
    }
    docker compose -p pjpoker-demo --env-file $file up --build -d --wait
    if ($LASTEXITCODE) { throw 'Demo Compose startup failed' }
    & "$PSScriptRoot/seed-demo.ps1"
    if (!(Get-NetTCPConnection -State Listen -LocalPort 15188 -ErrorAction SilentlyContinue)) {
        $env:API_PROXY_TARGET = 'http://127.0.0.1:18088'
        $vite = Start-Process node.exe -ArgumentList 'node_modules/vite/bin/vite.js --host localhost --port 15188 --strictPort' -WorkingDirectory "$backend/../Frontend" -WindowStyle Hidden -PassThru -RedirectStandardOutput "$backend/.local/demo-vite.log" -RedirectStandardError "$backend/.local/demo-vite-error.log"
        $vite.Id | Set-Content .local/demo-vite.pid
    }
    for ($attempt=0; $attempt -lt 20; $attempt++) {
        try {
            Invoke-RestMethod 'http://localhost:15188/api/v1/auth/csrf' | Out-Null
            Write-Output 'Demo: http://localhost:15188'
            return
        } catch { Start-Sleep -Seconds 1 }
    }
    throw 'Demo frontend proxy did not respond'
} finally { Pop-Location }
