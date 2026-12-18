param([Parameter(Mandatory=$true)][string]$QaDirectory)
$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot)
$directory=(Resolve-Path -LiteralPath $QaDirectory).Path
$qaRoot=(Resolve-Path (Join-Path $workspace 'Backend/.local/phase8')).Path
if(!$directory.StartsWith($qaRoot+[IO.Path]::DirectorySeparatorChar)){throw 'QA output directory required'}
$project=Split-Path $directory -Leaf
if($project -notmatch '^pj8qa[0-9a-f]{8}$'){throw 'Isolated QA project required'}
$compose=@('compose','--env-file',(Join-Path $directory 'qa.env'),'-p',$project,'-f',(Join-Path $workspace 'Backend/docker-compose.production-qa.yml'))
$backup=Join-Path $directory ('backup-'+[guid]::NewGuid().ToString('N').Substring(0,8))
New-Item -ItemType Directory $backup | Out-Null
function Checked([string]$Executable,[string[]]$Arguments){
 & $Executable @Arguments
 if($LASTEXITCODE){throw "$Executable failed; retained QA artifacts for diagnosis"}
}
Checked docker ($compose+@('exec','-T','db','pg_dump','-U','pokercafe','-d','phase8qa','-Fc','-f','/tmp/phase8.dump'))
Checked docker ($compose+@('cp','db:/tmp/phase8.dump',(Join-Path $backup 'database.dump')))
# Certificate/private key are ephemeral drill credentials and remain in ignored QA output.
Checked openssl @('req','-x509','-newkey','rsa:3072','-nodes','-keyout',"$backup/recipient.key",'-out',"$backup/recipient.crt",'-days','2','-subj','/CN=PJ-Poker-QA-backup')
Checked openssl @('cms','-encrypt','-binary','-aes-256-gcm','-in',"$backup/database.dump",'-out',"$backup/database.dump.cms",'-outform','DER','-recip',"$backup/recipient.crt")
Checked openssl @('cms','-decrypt','-binary','-inform','DER','-in',"$backup/database.dump.cms",'-recip',"$backup/recipient.crt",'-inkey',"$backup/recipient.key",'-out',"$backup/restored.dump")
$before=(Get-FileHash "$backup/database.dump" -Algorithm SHA256).Hash
$after=(Get-FileHash "$backup/restored.dump" -Algorithm SHA256).Hash
if($before -ne $after){throw 'Backup digest mismatch'}
$target='phase8restore_'+[guid]::NewGuid().ToString('N').Substring(0,8)
# createdb fails if target exists; no --clean, DROP DATABASE or volume removal.
Checked docker ($compose+@('exec','-T','db','createdb','-U','pokercafe',$target))
Checked docker ($compose+@('cp',"$backup/restored.dump",'db:/tmp/phase8-restore.dump'))
Checked docker ($compose+@('exec','-T','db','pg_restore','-U','pokercafe','-d',$target,'--exit-on-error','--no-owner','/tmp/phase8-restore.dump'))
$sql=@'
SELECT json_build_object(
'orders',(SELECT count(*) FROM orders),'items',(SELECT count(*) FROM order_items),'payments',(SELECT count(*) FROM payments),
'participants',(SELECT count(*) FROM tournament_participants),'audit',(SELECT count(*) FROM audit_logs),
'balance',(SELECT sum(balance) FROM player_profiles),'stock',(SELECT sum(stock)FROM products),
'points',(SELECT count(*)FROM point_transactions),
'migrations',(SELECT md5(string_agg(version||':'||coalesce(checksum,0),',' ORDER BY installed_rank))FROM flyway_schema_history));
'@
$source=$sql | & docker @compose exec -T db psql -X -U pokercafe -d phase8qa -At -v ON_ERROR_STOP=1
if($LASTEXITCODE){throw 'Source integrity query failed'}
$restored=$sql | & docker @compose exec -T db psql -X -U pokercafe -d $target -At -v ON_ERROR_STOP=1
if($LASTEXITCODE -or $source -ne $restored){throw 'Restored database integrity differs'}
# Authenticated encryption must detect corruption; never pass corrupted bytes to pg_restore.
$bytes=[IO.File]::ReadAllBytes("$backup/database.dump.cms")
$bytes[[int]($bytes.Length/2)]=$bytes[[int]($bytes.Length/2)] -bxor 1
[IO.File]::WriteAllBytes("$backup/tampered.cms",$bytes)
$ErrorActionPreference='Continue'
& openssl cms -decrypt -binary -inform DER -in "$backup/tampered.cms" -recip "$backup/recipient.crt" -inkey "$backup/recipient.key" -out "$backup/tampered.dump" 2>$null
$tamperRejected=$LASTEXITCODE -ne 0
$ErrorActionPreference='Stop'
if(!$tamperRejected){throw 'Corrupted backup was accepted'}
@{targetDatabase=$target;sha256=$before;bytes=(Get-Item "$backup/database.dump.cms").Length;integrity=($source|ConvertFrom-Json);tamperRejected=$tamperRejected;backupDirectory=$backup} |
 ConvertTo-Json -Depth 6 | Set-Content -Encoding UTF8 (Join-Path $directory 'restore-drill.json')
Write-Output "Encrypted backup restored and verified in new QA database $target"
