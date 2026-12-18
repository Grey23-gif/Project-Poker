param(
 [ValidateSet('regression','pos','tournament','reports','all')][string]$Suite = 'all',
 [ValidateRange(0, 1000)][int]$ReportPortOffset = 0
)

$ErrorActionPreference='Stop'
# Each suite gets its own accounts and throttling state while Spring uses normal security.
if ($Suite -eq 'all') {
 & $PSCommandPath -Suite regression
 & $PSCommandPath -Suite pos
 & $PSCommandPath -Suite tournament
 & $PSCommandPath -Suite reports -ReportPortOffset $ReportPortOffset
 return
}
$testFiles = @(switch ($Suite) {
 'pos' { 'pos.spec.ts' }
 'tournament' { 'tournament.spec.ts' }
 'reports' { 'reports.spec.ts' }
 default { 'auth.spec.ts'; 'core.spec.ts' }
})
Push-Location (Join-Path $PSScriptRoot '../../Backend')
$env:COMPOSE_PROJECT_NAME='pj7qa'+[guid]::NewGuid().ToString('N').Substring(0,8)
$env:DB_PASSWORD=[guid]::NewGuid().ToString('N')
$bytes=New-Object byte[] 48
$rng=[Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$env:JWT_SECRET=[Convert]::ToBase64String($bytes)
$env:BOOTSTRAP_ENABLED='true'
$env:BOOTSTRAP_USERNAME='phase7admin'
$env:BOOTSTRAP_EMAIL='phase7@example.test'
$env:BOOTSTRAP_PASSWORD=[guid]::NewGuid().ToString('N')
$env:QA_USERNAME=$env:BOOTSTRAP_USERNAME
$env:QA_PASSWORD=$env:BOOTSTRAP_PASSWORD
$offset = if ($Suite -eq 'reports') { $ReportPortOffset } else { 0 }
$env:QA_FRONTEND_URL='http://127.0.0.1:'+(15173 + $offset)
$env:CORS_ORIGINS=$env:QA_FRONTEND_URL
$env:COOKIE_SECURE='false'
$env:PORT=[string](18079 + $offset)
$env:API_PROXY_TARGET='http://127.0.0.1:'+$env:PORT
$env:PLAYWRIGHT_CHANNEL='chrome'
$base="$env:API_PROXY_TARGET/api/v1"
try {
 docker compose up --build --wait
 if ($LASTEXITCODE) {throw 'compose startup failed'}
 if ($Suite -eq 'regression') {
  $spec=Invoke-RestMethod "$env:API_PROXY_TARGET/v3/api-docs"
  $actual=foreach($route in $spec.paths.PSObject.Properties) {
   foreach($method in $route.Value.PSObject.Properties.Name) {
    if($method -in 'get','post','put','patch','delete') { $method.ToUpper()+' '+$route.Name }
   }
  }
  $matrix=Get-Content -Encoding UTF8 ../docs/API-INTEGRATION-MATRIX.md | ForEach-Object {
   if($_ -match '^\| (GET|POST|PUT|PATCH|DELETE) \| (\S+) \|') {$matches[1]+' '+$matches[2]}
  }
  if(Compare-Object ($actual | Sort-Object) ($matrix | Sort-Object)) {throw 'API integration matrix differs from OpenAPI'}
  Write-Output ("API matrix matches {0} OpenAPI operations" -f $actual.Count)
  $csrf=Invoke-RestMethod "$base/auth/csrf" -SessionVariable jar
  $reply=Invoke-RestMethod "$base/auth/login" -Method Post -WebSession $jar -ContentType 'application/json' -Headers @{$csrf.headerName=$csrf.token} -Body (@{username=$env:QA_USERNAME;password=$env:QA_PASSWORD}|ConvertTo-Json)
  $headers=@{Authorization="Bearer "+$reply.accessToken}
  $stages=@(@{id='level1';stageType='LEVEL';level=1;durationMinutes=20;smallBlind=50;bigBlind=100;ante=0},@{id='break1';stageType='BREAK';durationMinutes=5;smallBlind=0;bigBlind=0;ante=0;label='Break'},@{id='level2';stageType='LEVEL';level=2;durationMinutes=20;smallBlind=100;bigBlind=200;ante=0})
  $body=@{code='QA7';name='Phase 7 restart';configuration=@{buyInPoints=100;maxPlayers=9;structure=@{startingChips=10000;rebuyLimit=1;lateRegistrationLevel=2;buyInCloseBreakId='break1';stages=$stages};prizeConfiguration=@{guaranteedPoints=100;entriesThreshold=5;additionalPointsPerEntry=10;positions=@(@{place=1;percentage=100})}}}
  $template=Invoke-RestMethod "$base/tournament-templates" -Method Post -Headers $headers -ContentType application/json -Body ($body|ConvertTo-Json -Depth 12)
  $tour=Invoke-RestMethod "$base/tournaments" -Method Post -Headers $headers -ContentType application/json -Body (@{templateId=$template.id}|ConvertTo-Json)
  $url="$base/tournaments/"+$tour.session.id+'/clock'
  $initial=Invoke-RestMethod $url -Headers $headers
  $before=Invoke-RestMethod "$url/start" -Method Post -Headers $headers -ContentType application/json -Body (@{version=$initial.version}|ConvertTo-Json)
  docker compose restart app
  if($LASTEXITCODE){throw 'restart failed'}
  for($i=0;$i -lt 90;$i++){try{if((Invoke-RestMethod "$env:API_PROXY_TARGET/actuator/health" -TimeoutSec 2).status -eq 'UP'){break}}catch{};Start-Sleep -Seconds 1}
  $after=Invoke-RestMethod $url -Headers $headers
  if($after.clockStatus -ne 'RUNNING' -or $after.version -ne $before.version -or $after.remainingSeconds -ge $before.remainingSeconds){throw 'clock persistence failed'}
  Write-Output ("Clock RUNNING version {0}: remaining {1} -> {2}" -f $after.version,$before.remainingSeconds,$after.remainingSeconds)
 }
 Push-Location ../Frontend
 try {
  $env:QA_OUTPUT_DIR = if ($Suite -eq 'reports') { Join-Path $PWD "../Backend/.local/$($env:COMPOSE_PROJECT_NAME)-reports" }
  & .\node_modules\.bin\playwright.cmd test @testFiles
  if ($LASTEXITCODE) {throw 'Playwright failed'}
 }finally{Pop-Location}
} finally {docker compose down
 Pop-Location
}
