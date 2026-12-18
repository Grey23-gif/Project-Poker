Push-Location (Split-Path $PSScriptRoot)
try {
docker compose -p pjpoker-demo --env-file .local/demo.env exec -T db psql -X -U pokercafe -d pjpoker_demo -Atc 'select current_database()'
if ($LASTEXITCODE) { throw 'Demo database unavailable' }
python "$PSScriptRoot/seed_demo.py"
if ($LASTEXITCODE) { throw 'Demo seed failed' }
Get-Content "$PSScriptRoot/demo-history.sql" | docker compose -p pjpoker-demo --env-file .local/demo.env exec -T db psql -X -U pokercafe -d pjpoker_demo
if ($LASTEXITCODE) { throw 'Demo history seed failed' }
Get-Content "$PSScriptRoot/demo-verify.sql" | docker compose -p pjpoker-demo --env-file .local/demo.env exec -T db psql -X -U pokercafe -d pjpoker_demo
if ($LASTEXITCODE) { throw 'Demo integrity verification failed' }
} finally { Pop-Location }
