param([Parameter(Mandatory=$true)][string]$QaDirectory)
$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot)
$directory=(Resolve-Path -LiteralPath $QaDirectory).Path
$root=(Resolve-Path (Join-Path $workspace 'Backend/.local/phase8')).Path
if(!$directory.StartsWith($root+[IO.Path]::DirectorySeparatorChar)){throw 'QA evidence root required'}
$project=Split-Path $directory -Leaf
if($project -notmatch '^pj8qa[0-9a-f]{8}$'){throw 'QA project required'}
Get-Content (Join-Path $directory 'qa.env') | ForEach-Object {
 $pair=$_.Split('=',2);[Environment]::SetEnvironmentVariable($pair[0],$pair[1],'Process')
}
$env:QA_OUTPUT_DIR=$directory
$env:QA_TLS_KEY=Join-Path $directory 'localhost.key'
$env:QA_TLS_CERT=Join-Path $directory 'localhost.crt'
$env:QA_SINGLE_INSTANCE='1'
$gatewayId=[int](Get-Content (Join-Path $directory 'gateway.pid'))
$existing=Get-CimInstance Win32_Process -Filter "ProcessId=$gatewayId"
if($existing -and $existing.Name -eq 'node.exe' -and $existing.CommandLine -like '*production-gateway.mjs*'){Stop-Process -Id $gatewayId}
$frontend=Join-Path $workspace 'Frontend'
$gateway=Start-Process node.exe -ArgumentList '--experimental-strip-types scripts/production-gateway.mjs' -WorkingDirectory $frontend -PassThru -WindowStyle Hidden -RedirectStandardOutput (Join-Path $directory 'gateway-single.log') -RedirectStandardError (Join-Path $directory 'gateway-single-error.log')
$gateway.Id | Set-Content (Join-Path $directory 'gateway.pid')
$probeName=$project+'-probe'
$arguments=@('run','--rm','--name',$probeName,"--pid=container:$project-app-1","--network=container:$project-app-1",'--user','10001:999','-v',"${project}_diagnostics:/tmp",'-v',"${workspace}\Backend\scripts:/probe:ro",'eclipse-temurin:21-jdk','java','--add-modules','jdk.attach','/probe/RuntimeProbe.java')
$probe=Start-Process docker.exe -ArgumentList $arguments -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $directory 'jvm.jsonl') -RedirectStandardError (Join-Path $directory 'jvm-error.log')
$job=Start-Job -ArgumentList $project,$directory -ScriptBlock {
 param($project,$directory)
 while($true){
  $stats=& docker stats --no-stream --format '{{json .}}' "$project-app-1"
  if($LASTEXITCODE -eq 0){$stats | Add-Content -Encoding UTF8 (Join-Path $directory 'container-stats.jsonl')}
  $native=& docker exec "$project-app-1" sh -c 'cat /sys/fs/cgroup/memory.current /sys/fs/cgroup/memory.peak; grep VmRSS /proc/1/status; cat /sys/fs/cgroup/cpu.stat'
  @{time=[DateTime]::UtcNow.ToString('o');values=$native} | ConvertTo-Json -Compress | Add-Content -Encoding UTF8 (Join-Path $directory 'native.jsonl')
  Start-Sleep -Seconds 3
 }
}
try{
 Push-Location $frontend
 try {node --experimental-strip-types scripts/benchmark-runtime.mjs;if($LASTEXITCODE){throw 'Load test failed; inspect evidence'}}finally{Pop-Location}
}finally{
 Stop-Job $job
 Remove-Job $job
 docker stop $probeName | Out-Null
 $ErrorActionPreference='Continue'
 docker logs "$project-app-1" 2>&1 | Set-Content -Encoding UTF8 (Join-Path $directory 'runtime-startup.log')
}
