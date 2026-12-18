param([switch]$KeepRunning)
$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot)
$project='pj8qa'+[guid]::NewGuid().ToString('N').Substring(0,8)
$directory=Join-Path $workspace "Backend/.local/phase8/$project"
New-Item -ItemType Directory -Force $directory | Out-Null
$random=[Security.Cryptography.RandomNumberGenerator]::Create()
$bytes=New-Object byte[] 48
$random.GetBytes($bytes)
$env:JWT_SECRET=[Convert]::ToBase64String($bytes)
$random.GetBytes($bytes)
$env:PROXY_SHARED_SECRET=[Convert]::ToBase64String($bytes)
$random.Dispose()
$env:DB_PASSWORD=[guid]::NewGuid().ToString('N')
$env:QA_PASSWORD=[guid]::NewGuid().ToString('N')
$env:COMPOSE_PROJECT_NAME=$project
$env:QA_OUTPUT_DIR=$directory
$env:QA_TLS_KEY=Join-Path $directory 'localhost.key'
$env:QA_TLS_CERT=Join-Path $directory 'localhost.crt'
@("DB_PASSWORD=$env:DB_PASSWORD","JWT_SECRET=$env:JWT_SECRET","PROXY_SHARED_SECRET=$env:PROXY_SHARED_SECRET",
  "QA_PASSWORD=$env:QA_PASSWORD","COMPOSE_PROJECT_NAME=$project") | Set-Content -Encoding ASCII (Join-Path $directory 'qa.env')
$cert=Start-Process -FilePath (Get-Command openssl.exe).Source -ArgumentList @('req','-x509','-newkey','rsa:2048','-nodes','-keyout',$env:QA_TLS_KEY,'-out',$env:QA_TLS_CERT,'-days','2','-subj','/CN=localhost','-addext','subjectAltName=DNS:localhost,IP:127.0.0.1') -Wait -PassThru -WindowStyle Hidden -RedirectStandardError (Join-Path $directory 'openssl.log')
if($cert.ExitCode){throw 'Local TLS certificate generation failed'}
$gateway=$null
Push-Location (Join-Path $workspace 'Backend')
try {
  $watch=[Diagnostics.Stopwatch]::StartNew()
  docker compose -f docker-compose.production-qa.yml up -d --wait
  if($LASTEXITCODE){throw 'Production QA startup failed'}
  $watch.Stop()
  $watch.Elapsed.TotalSeconds | Set-Content (Join-Path $directory 'stack-startup-seconds.txt')
  Push-Location ../Frontend
  try {
    $gateway=Start-Process node.exe -ArgumentList '--experimental-strip-types scripts/production-gateway.mjs' -PassThru -WindowStyle Hidden -WorkingDirectory $PWD -RedirectStandardOutput (Join-Path $directory 'gateway.log') -RedirectStandardError (Join-Path $directory 'gateway-error.log')
    $gateway.Id | Set-Content (Join-Path $directory 'gateway.pid')
    node --experimental-strip-types scripts/production-smoke.mjs
    if($LASTEXITCODE){throw 'Production smoke failed'}
  } finally {Pop-Location}
  Write-Output "Production QA evidence $directory"
} finally {
  if(!$KeepRunning){
    if($gateway -and !$gateway.HasExited){Stop-Process -Id $gateway.Id}
    docker compose -f docker-compose.production-qa.yml down
  }
  Pop-Location
}
