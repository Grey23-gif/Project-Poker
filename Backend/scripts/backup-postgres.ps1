param([Parameter(Mandatory=$true)][string]$RecipientCertificate)
$ErrorActionPreference='Stop'
# Preparation only: no schedule, remote upload or cloud resource is created.
foreach($name in @('PGHOST','PGDATABASE','PGUSER','PGPASSWORD')){
 if(![Environment]::GetEnvironmentVariable($name)){throw "Required environment variable $name is missing"}
}
if($env:PGSSLMODE -ne 'verify-full'){throw 'PGSSLMODE=verify-full and a trusted provider CA are required'}
$certificate=(Resolve-Path -LiteralPath $RecipientCertificate).Path
$workspace=Split-Path (Split-Path $PSScriptRoot)
$root=Join-Path $workspace 'Backend/.local/backups'
New-Item -ItemType Directory -Force $root | Out-Null
$root=(Resolve-Path -LiteralPath $root).Path
$stem=Join-Path $root ('pg-'+[DateTime]::UtcNow.ToString('yyyyMMddTHHmmssZ')+'-'+[guid]::NewGuid().ToString('N').Substring(0,8))
$plain=$stem+'.dump'
if(Test-Path -LiteralPath $plain){throw 'Backup path already exists'}
$dump=Start-Process -FilePath (Get-Command pg_dump.exe).Source -ArgumentList @('--format=custom','--no-owner',"--file=`"$plain`"") -WindowStyle Hidden -Wait -PassThru -RedirectStandardError ($stem+'.log')
if($dump.ExitCode){throw 'pg_dump failed; ignored evidence retained locally'}
& openssl cms -encrypt -binary -aes-256-gcm -in $plain -out ($stem+'.cms') -outform DER -recip $certificate
if($LASTEXITCODE){throw 'Encryption failed; plaintext retained in ignored backup directory for recovery'}
& openssl cms -cmsout -inform DER -in ($stem+'.cms') -noout
if($LASTEXITCODE){throw 'Encrypted CMS structure is invalid'}
@{format='pg_dump custom + CMS AES-256-GCM';utc=[DateTime]::UtcNow.ToString('o');
 plaintextSha256=(Get-FileHash -LiteralPath $plain -Algorithm SHA256).Hash;
 ciphertextSha256=(Get-FileHash -LiteralPath ($stem+'.cms') -Algorithm SHA256).Hash} |
 ConvertTo-Json | Set-Content -Encoding UTF8 ($stem+'.json')
# Delete only this newly created plaintext after successful encryption; no directory/DB deletion.
if(!( [IO.Path]::GetFullPath($plain).StartsWith($root+[IO.Path]::DirectorySeparatorChar))){throw 'Unsafe backup path'}
Remove-Item -LiteralPath $plain
Write-Output "Encrypted backup created: $stem.cms"
