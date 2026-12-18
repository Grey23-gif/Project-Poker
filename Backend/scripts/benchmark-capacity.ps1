param([Parameter(Mandatory=$true)][string]$QaDirectory,[ValidatePattern('^phase8(qa|capacity_[a-f0-9]{8})$')][string]$QaDatabase='phase8qa')
$ErrorActionPreference='Stop'
$workspace=Split-Path (Split-Path $PSScriptRoot)
$resolved=(Resolve-Path -LiteralPath $QaDirectory).Path
$qaRoot=Join-Path $workspace 'Backend/.local/phase8'
if(!$resolved.StartsWith((Resolve-Path $qaRoot).Path+[IO.Path]::DirectorySeparatorChar)){throw 'Evidence directory must be in ignored Phase 8 QA root'}
$project=Split-Path $resolved -Leaf
if($project -notmatch '^pj8qa[0-9a-f]{8}$'){throw 'QA project required'}
$argsCompose=@('compose','--env-file',(Join-Path $resolved 'qa.env'),'-p',$project,'-f',(Join-Path $workspace 'Backend/docker-compose.production-qa.yml'))
function Sql([string]$Query) {
 $result=$Query | & docker @argsCompose exec -T db psql -X -U pokercafe -d $QaDatabase -At -v ON_ERROR_STOP=1
 if($LASTEXITCODE){throw 'QA SQL failed'}
 return $result
}
$base=Get-Content -Raw (Join-Path $PSScriptRoot 'capacity-base.sql')
Sql $base | Out-Null
$cohorts=@()
for($month=1;$month -le 36;$month++){
 $query=Get-Content -Raw (Join-Path $PSScriptRoot 'capacity-month.sql')
 $query | & docker @argsCompose exec -T db psql -X -U pokercafe -d $QaDatabase -q -v ON_ERROR_STOP=1 -v "month=$month"
 if($LASTEXITCODE){throw "Month $month failed; transaction rolled back, no automatic reset"}
 if($month -in @(1,6,12,24,36)){
  Sql 'ANALYZE;' | Out-Null
  $metrics=Sql @'
SELECT json_build_object('databaseBytes',pg_database_size(current_database()),'tables',(
 SELECT json_agg(row_to_json(s)) FROM (
 SELECT relname name,pg_relation_size(c.oid) heap,pg_indexes_size(c.oid) indexes,
 CASE WHEN reltoastrelid=0 THEN 0 ELSE pg_total_relation_size(reltoastrelid) END toast,
 pg_total_relation_size(c.oid) total FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
 WHERE n.nspname='public' AND relkind='r' ORDER BY pg_total_relation_size(c.oid) DESC)s),
 'orders',(SELECT count(*) FROM orders WHERE number LIKE 'CAP-O-%'),
 'participants',(SELECT count(*) FROM tournament_participants WHERE session_id IN(SELECT id FROM tournament_sessions WHERE code LIKE 'CAP-T-%')),
 'auditRows',(SELECT count(*) FROM audit_logs),'authRows',(SELECT count(*) FROM auth_sessions));
'@
  $cohorts+=@{months=$month;metrics=($metrics | ConvertFrom-Json)}
  $cohorts | ConvertTo-Json -Depth 10 | Set-Content -Encoding UTF8 (Join-Path $resolved 'capacity.json')
  Write-Output "Cohort $month months recorded"
 }
}
Sql @'
SELECT json_build_object(
 'badOrders',(SELECT count(*) FROM orders o WHERE number LIKE 'CAP-O-%' AND subtotal<>(SELECT sum(unit_price*quantity)FROM order_items i WHERE i.order_id=o.id)),
 'badPayments',(SELECT count(*)FROM orders o JOIN payments p ON p.order_id=o.id WHERE number LIKE 'CAP-O-%' AND o.total<>p.amount_received-p.change_amount),
 'badBalances',(SELECT count(*)FROM player_profiles p WHERE balance<>coalesce((SELECT sum(i.amount)FROM point_request_items i JOIN point_transactions t ON t.request_item_id=i.id WHERE i.player_id=p.user_id),0)),
 'badInventory',(SELECT count(*)FROM products p WHERE code LIKE 'CAP-P%' AND stock<>(SELECT sum(quantity_delta) FROM inventory_transactions t WHERE t.product_id=p.id)),
 'badParticipants',(SELECT count(*)FROM tournament_sessions s WHERE code LIKE 'CAP-T-%' AND (entries<>(SELECT count(*) FROM tournament_participants p WHERE p.session_id=s.id AND cancelled_at IS NULL) OR unique_players<>(SELECT count(DISTINCT player_id)FROM tournament_participants p WHERE p.session_id=s.id AND cancelled_at IS NULL))),
 'overlappingSeats',(SELECT count(*)FROM(SELECT created_at,lag(released_at)OVER(PARTITION BY table_id,seat_number ORDER BY created_at,id) previous_release FROM table_assignments)x WHERE previous_release>created_at));
'@ | Set-Content -Encoding UTF8 (Join-Path $resolved 'capacity-integrity.json')
