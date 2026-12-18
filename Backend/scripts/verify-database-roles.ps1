param([Parameter(Mandatory=$true)][string]$QaDirectory)
$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot)
$directory=(Resolve-Path -LiteralPath $QaDirectory).Path
$root=(Resolve-Path (Join-Path $workspace 'Backend/.local/phase8')).Path
$project=Split-Path $directory -Leaf
if(!$directory.StartsWith($root+[IO.Path]::DirectorySeparatorChar) -or $project -notmatch '^pj8qa[0-9a-f]{8}$'){throw 'Isolated QA directory required'}
$drill=Get-Content -Raw (Join-Path $directory 'restore-drill.json') | ConvertFrom-Json
$target=$drill.targetDatabase
if($target -notmatch '^phase8restore_[a-f0-9]{8}$'){throw 'Fresh QA restore target required'}
$dbContainer="$project-db-1"
$grants=Get-Content -Raw (Join-Path $workspace 'deploy/database-runtime-grants.sql')
$grants | docker exec -i $dbContainer psql -X -U pokercafe -d $target -v ON_ERROR_STOP=1
if($LASTEXITCODE){throw 'Runtime grants failed'}
$password=[guid]::NewGuid().ToString('N')
"CREATE ROLE phase8runtime LOGIN INHERIT NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '$password'; GRANT pj_runtime TO phase8runtime;" |
 docker exec -i $dbContainer psql -X -U pokercafe -d $target -v ON_ERROR_STOP=1
if($LASTEXITCODE){throw 'QA runtime identity already exists or provisioning failed; no automatic replacement'}
@'
SET ROLE pj_runtime;
SELECT count(*) FROM users;
DO $$ BEGIN
 BEGIN CREATE TABLE public.qa_forbidden(id int); RAISE EXCEPTION 'Unexpected DDL permission'; EXCEPTION WHEN insufficient_privilege THEN NULL; END;
 BEGIN PERFORM count(*) FROM flyway_schema_history; RAISE EXCEPTION 'Unexpected Flyway read permission'; EXCEPTION WHEN insufficient_privilege THEN NULL; END;
 BEGIN UPDATE inventory_transactions SET reason=reason WHERE false; RAISE EXCEPTION 'Unexpected ledger update permission'; EXCEPTION WHEN insufficient_privilege THEN NULL; END;
END $$;
'@ | docker exec -i $dbContainer psql -X -U pokercafe -d $target -v ON_ERROR_STOP=1
if($LASTEXITCODE){throw 'Least privilege assertion failed'}
$values=@{}
Get-Content (Join-Path $directory 'qa.env') | ForEach-Object {$pair=$_.Split('=',2);$values[$pair[0]]=$pair[1]}
$runtimeEnv=Join-Path $directory 'restore-runtime.env'
@('SPRING_PROFILES_ACTIVE=prod',"DB_URL=jdbc:postgresql://db:5432/$target",'DB_USER=phase8runtime',"DB_PASSWORD=$password",
 'MIGRATION_DB_USER=pokercafe',"MIGRATION_DB_PASSWORD=$($values['DB_PASSWORD'])",'FLYWAY_ENABLED=true',
 "JWT_SECRET=$($values['JWT_SECRET'])",'DB_POOL_SIZE=5','BOOTSTRAP_ENABLED=false',
 'PROXY_AUTH_ENABLED=true',"PROXY_SHARED_SECRET=$($values['PROXY_SHARED_SECRET'])") | Set-Content -Encoding ASCII $runtimeEnv
$name=$project+'-restore-check'
try {
 docker run -d --name $name --network "${project}_default" --memory 1g --cpus 1 --env-file $runtimeEnv pj-poker:phase8 | Out-Null
 if($LASTEXITCODE){throw 'Restore app startup failed'}
 $timer=[Diagnostics.Stopwatch]::StartNew()
 do {
  $state=docker inspect --format '{{.State.Health.Status}}' $name
  if($state -eq 'healthy'){break}
  Start-Sleep -Seconds 3
 } while($timer.Elapsed.TotalSeconds -lt 180)
 if($state -ne 'healthy'){throw 'Restore app did not validate and become healthy'}
 @{runtimeRole='phase8runtime';ddlDenied=$true;flywayReadDenied=$true;ledgerUpdateDenied=$true;
   restoredAppHealthy=$true;flywayValidated=$true;startupToHealthySeconds=$timer.Elapsed.TotalSeconds;database=$target} |
  ConvertTo-Json | Set-Content -Encoding UTF8 (Join-Path $directory 'database-role-check.json')
 Write-Output 'Restored app healthy with separate runtime and migration identities'
} finally {
 docker stop $name | Out-Null
 # Keep the stopped diagnostic container and all volumes for review.
}
