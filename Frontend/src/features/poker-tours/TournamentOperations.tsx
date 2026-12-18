import { TournamentSeating } from './TournamentSeating';
import { usePointWrite } from '../../api/points';
import { queryClient } from '../../api/client';
import { useState } from 'react';
import { useRead } from '../../api/core';
import { terminal,tourError,pointsText,useTournamentWrite,type SessionDetail,type ClockState,type Participant,type HistoryEvent } from '../../api/tournaments';
import { useAuthStore } from '../../stores/authStore';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { Modal } from '../../components/ui/Modal';
import { formatDateTime } from '../../utils/formatters';

export function TournamentOperations({detail,clock}:{detail:SessionDetail;clock:ClockState}) {
  const {session,finalResults,rewardRequest}=detail;
  const auth=useAuthStore();
  const editable=auth.hasPermission('TOUR_OPERATE') && !terminal(clock.sessionStatus) && !session.archivedAt;
  const base='/tournaments/'+session.id;
  const players=useRead<Participant[]>(base+'/participants',{},true,editable?5000:undefined);
  const [history,setHistory]=useState(false);
  const events=useRead<HistoryEvent[]>(base+'/history',{},history);
  const [operation,setOperation]=useState('');
  const [reason,setReason]=useState('');
  const [rank,setRank]=useState<Record<number,string>>({});
  const [totals,setTotals]=useState({entries:'',uniquePlayers:'',remaining:'',issuedChips:''});
  const [error,setError]=useState('');
  const write=useTournamentWrite<unknown>();
  const reward=usePointWrite();
  const canPropose=!!finalResults?.winners.length && !session.archivedAt &&
    (!rewardRequest || rewardRequest.status==='REJECTED') && auth.hasPermission('POINT_REQUEST');
  async function submit(path:string,method:'POST'|'PATCH'|'DELETE',body?:object) {
    setError('');
    try {await write.mutateAsync({path:base+path,method,body});return true;}
    catch(cause) {
      setError(tourError(cause));
      await queryClient.invalidateQueries({queryKey:['core',auth.currentUser?.id,base]});
      await players.refetch();
      return false;
    }
  }
  const list=players.isSuccess?players.data:[];
  const winners=[...new Map(list.map(entry=>[entry.playerId,entry])).values()];

  return <article className="rounded-2xl border border-line bg-surface p-[var(--card-padding)] space-y-4">
    <TournamentSeating detail={detail} clock={clock} list={list}/>
    {error && <p role="alert" className="text-danger">{error}</p>}
    {players.isPending && <p role="status">Đang tải người tham gia…</p>}
    <div className="flex flex-wrap gap-2">
      <Button variant="outline" onClick={()=>setHistory(!history)}>Lịch sử phiên</Button>
      {editable && Object.entries({'statistics-adjustments':'Chỉnh sửa thống kê','close-buy-in':'Đóng Buy-in',reset:'Reset phiên giải',cancel:'Hủy giải',end:'Kết thúc giải'}).map(([key,label])=>
        <Button key={key} variant="outline" disabled={write.isPending || (key==='close-buy-in' && clock.buyInClosed)} onClick={()=>{
          setOperation(key);setReason('');setRank({});setError('');
          setTotals({entries:String(session.entries),uniquePlayers:String(session.uniquePlayers),remaining:String(session.remaining),issuedChips:String(session.issuedChips)});
        }}>{label}</Button>)}
    </div>
    {history && <ul className="space-y-2">{events.error && <li>{tourError(events.error)}</li>}{events.data?.map(event=><li key={event.id}>{formatDateTime(event.occurredAt)} · {event.action} · {event.actorName}</li>)}</ul>}
    {finalResults && <section className="space-y-2 rounded-xl bg-field p-4">
      <h3 className="font-semibold">Kết quả giải đấu</h3><p>Tổng thưởng {pointsText(finalResults.totalPrizePoints)} PTS</p>
      <ol>{finalResults.winners.map(w=><li key={w.place}>TOP {w.place} · {w.fullName} · {pointsText(w.points)} PTS</li>)}</ol>
      {rewardRequest && <p>Yêu cầu {rewardRequest.code} · {rewardRequest.status} · {pointsText(rewardRequest.totalPoints)} PTS</p>}
      {canPropose && <Button disabled={reward.isPending} onClick={()=>reward.mutate({
        path:'/point-requests',method:'POST',body:{kind:'TOUR_REWARD',reason:'Đề nghị thưởng theo kết quả đã chốt',sessionId:session.id,
          tourRewards:finalResults.winners.map(winner=>({topRank:winner.place,playerId:winner.playerId}))},
      })}>Đề nghị thưởng theo kết quả</Button>}
      {reward.error && <p role="alert">{tourError(reward.error)}</p>}
    </section>}
    {operation && <Modal isOpen title={operation==='end'?'Xác nhận kết thúc giải':'Xác nhận thao tác phiên'} onClose={()=>{if(!write.isPending)setOperation('');}}>
      <form className="space-y-3" onSubmit={async e=>{
        e.preventDefault();
        const body:Record<string,unknown>={reason:reason.trim() || undefined};
        if(operation==='statistics-adjustments') Object.assign(body,Object.fromEntries(Object.entries(totals).map(([k,v])=>[k,Number(v)])));
        if(operation==='end') body.rankAssignments=Object.entries(rank).filter(([,id])=>id).map(([place,playerId])=>({place:Number(place),playerId}));
        if(await submit('/'+operation,'POST',body))setOperation('');
      }}>
        {operation==='reset' && <p>Máy chủ lưu phiên cũ vào lịch sử rồi đặt lại phiên hiện tại.</p>}
        {operation==='end' && <p>Kết quả và đề nghị thưởng do máy chủ tạo khi chốt giải. Điểm được ghi sổ sau khi duyệt.</p>}
        {operation==='statistics-adjustments' && Object.entries(totals).map(([key,value])=><Input key={key} label={({entries:'Tổng lượt',uniquePlayers:'Hội viên duy nhất',remaining:'Còn lại',issuedChips:'Chip đã cấp'})[key]} required type="number" min={0} step={1} value={value} onChange={e=>setTotals({...totals,[key]:e.target.value})}/>)}
        {operation==='end' && detail.templateSnapshot.prizeConfiguration.positions.map(({place})=><Select key={place} label={'TOP '+place} value={rank[place] || ''} onChange={e=>setRank({...rank,[place]:e.target.value})}>
          <option value="">Theo thứ hạng đã ghi</option>{winners.map(p=><option key={p.playerId} value={p.playerId}>{p.fullName}</option>)}
        </Select>)}
        <Input label="Lý do" value={reason} maxLength={500} required={['reset','cancel','statistics-adjustments'].includes(operation)} onChange={e=>setReason(e.target.value)}/>
        {error && <p role="alert">{error}</p>}
        <Button type="submit" disabled={write.isPending || !editable}>Xác nhận</Button>
      </form>
    </Modal>}
  </article>;
}
