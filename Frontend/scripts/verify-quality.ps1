param([ValidateSet('before','after','interaction')][string]$Stage='after')
$ErrorActionPreference='Stop'
Push-Location (Join-Path $PSScriptRoot '../../Backend')
$env:COMPOSE_PROJECT_NAME='pj7qa'+[guid]::NewGuid().ToString('N').Substring(0,8)
$env:DB_PASSWORD=[guid]::NewGuid().ToString('N')
$random=[Security.Cryptography.RandomNumberGenerator]::Create()
$signingBytes=New-Object byte[] 48
try {$random.GetBytes($signingBytes)} finally {$random.Dispose()}
$env:JWT_SECRET=[Convert]::ToBase64String($signingBytes)
$env:BOOTSTRAP_ENABLED='true'
$env:BOOTSTRAP_USERNAME='visualadmin'
$env:BOOTSTRAP_PASSWORD=[guid]::NewGuid().ToString('N')
$env:BOOTSTRAP_EMAIL='visual@example.test'
$env:COOKIE_SECURE='true'
$env:CORS_ORIGINS='http://127.0.0.1:15191'
$env:PORT='18191'
$env:API_PROXY_TARGET='http://127.0.0.1:18191'
$env:SPRING_PROFILES_ACTIVE='prod'
try {
 docker compose up --build --wait
 if ($LASTEXITCODE) {throw 'Compose failed'}
 $appImage=docker compose images -q app
 $metadata=(docker image inspect $appImage) + (docker history --no-trunc $appImage)
 if ($LASTEXITCODE) {throw 'Image inspection failed'}
 foreach($secret in $env:JWT_SECRET,$env:DB_PASSWORD,$env:BOOTSTRAP_PASSWORD) {
   if($metadata | Select-String -SimpleMatch $secret -Quiet) {throw 'QA credential found in image metadata'}
 }
 foreach ($path in '/v3/api-docs','/swagger-ui/index.html','/actuator/env') {
   $code=curl.exe -s -o NUL -w '%{http_code}' "$env:API_PROXY_TARGET$path"
   if ($code -notin '401','403','404') {throw "Unexpected $path status $code"}
   Write-Output "$path $code"
 }
 Push-Location ../Frontend
 try {
   node scripts/quality-browser.mjs $Stage
   if ($LASTEXITCODE) {throw 'Browser verification failed'}
 } finally {Pop-Location}
 Get-Content ../Frontend/scripts/quality-plans.sql | docker compose exec -T db psql -X -U pokercafe -d pokercafe > ".local/7f-visual/$Stage/plans.txt"
 if ($LASTEXITCODE) {throw 'PostgreSQL plan review failed'}
} finally {
 docker compose down
 Pop-Location
}
