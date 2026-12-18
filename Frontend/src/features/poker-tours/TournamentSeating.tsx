import { Trash2, GripVertical } from 'lucide-react';
import { toast } from 'sonner';
import { PokerTableDiagram, type DragPlayer } from './PokerTableDiagram';
import { useState, useRef, type PointerEvent } from 'react';
import { useQueries } from '@tanstack/react-query';
import { api, queryClient, ApiError } from '../../api/client';
import { useDebounce, useRead, useWrite, type Page } from '../../api/core';
import { type Participant, type Member, type SessionDetail, type ClockState, terminal } from '../../api/tournaments';
import { useAuthStore } from '../../stores/authStore';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { Modal } from '../../components/ui/Modal';
import { ServerPageControls } from '../../components/ui/ServerPageControls';

interface Table { id:string; label:string; capacity:number; active:boolean; occupied:number }
interface Seat { id:string; tableId:string; playerId:string; playerName:string; seatNumber:number }
export function TournamentSeating({detail,clock,list}:{detail:SessionDetail;clock:ClockState;list:Participant[]}) {
  const user=useAuthStore(s=>s.currentUser);
  const permissions=useAuthStore(s=>s.permissions);
  const editable=permissions.includes('TOUR_OPERATE') && !terminal(clock.sessionStatus) && !detail.session.archivedAt;
  const tables=useRead<Page<Table>>('/tables',{size:'100'},true,4000);
  const tableList=tables.data?.items ?? [];
  const seats=useQueries({queries:tableList.map(table=>({
    queryKey:['core',user?.id,'/tables/'+table.id+'/assignments',{}],
    queryFn:({signal}:{signal:AbortSignal})=>api<Seat[]>('/tables/'+table.id+'/assignments',{signal}),
    enabled:!!user,refetchInterval:4000,
  }))});
  const [selectedTable,setSelectedTable]=useState('');
  const [dialog,setDialog]=useState<{kind:'add'|'rebuy'|'transfer'|'seat'|'eliminate'|'release'|'cancel';player?:Participant;seat?:Seat}|null>(null);
  const [target,setTarget]=useState('');
  const [position,setPosition]=useState('');
  const [search,setSearch]=useState('');
  const [page,setPage]=useState(0);
  const [member,setMember]=useState<Member>();
  const [unseated,setUnseated]=useState('');
  const [cancelEntry,setCancelEntry]=useState('');
  const [reason,setReason]=useState('');
  const [drag,setDrag]=useState<{player:DragPlayer;x:number;y:number}|null>(null);
  const dragStart=useRef<{player:DragPlayer;x:number;y:number}|null>(null);
  const dragged=useRef(false);
  const [error,setError]=useState('');
  const members=useRead<Page<Member>>('/players',{q:useDebounce(search),active:'true',page:String(page)},dialog?.kind==='add');
  const write=useWrite(['/tables','/assignments','/tournaments','/players'],true);
  const grouped=new Map<string,Participant[]>();
  for(const entry of list)grouped.set(entry.playerId,[...(grouped.get(entry.playerId) ?? []),entry]);
  for(const entries of grouped.values())entries.sort((a,b)=>Date.parse(a.createdAt ?? '')-Date.parse(b.createdAt ?? ''));
  const rows=[...grouped.values()].map(entries=>({entries,player:entries.find(p=>!p.eliminatedAt) ?? entries[entries.length-1]}));
  const seatRows=(id:string)=>seats[tableList.findIndex(t=>t.id===id)]?.data ?? [];
  const assignmentsReady=seats.every(s=>s.isSuccess) && tables.isSuccess;
  function open(kind:NonNullable<typeof dialog>['kind'],player?:Participant,seat?:Seat,tableId='') {
    setDialog({kind,player,seat});setTarget(tableId);setPosition('');setMember(undefined);setSearch('');setPage(0);setError('');setCancelEntry(player?.id ?? '');setReason('');
  }
  async function mutate(path:string,method:'POST'|'PATCH'|'DELETE',body:object) {
    setError('');
    try {
      await write.mutateAsync({path,method,body});
      await queryClient.invalidateQueries({queryKey:['core',user?.id]});
      toast.success('Đã cập nhật dữ liệu.');
      return true;
    } catch (cause) {
      const message=cause instanceof ApiError ? cause.message : '';
      setError(cause instanceof ApiError && cause.status===403 ? 'Bạn không có quyền thực hiện thao tác này.' :
        /never played/.test(message) ? 'Lượt này đã check-in hoặc chỉnh chip. Không thể xác minh đủ điều kiện hủy khi giải đang diễn ra.' :
        /eliminated participant/.test(message) ? 'Lượt đã bị loại có lịch sử thi đấu và không thể hủy.' :
        /reward requests|finished|cancelled|not active|terminal/i.test(message) ? 'Giải đã chốt, đã hủy hoặc có yêu cầu thưởng. Không thể hủy đăng ký.' :
        'Thao tác chưa thành công. Ghế có thể vừa được sử dụng hoặc điều kiện giải đã thay đổi. Hãy kiểm tra lại quyền, bàn và ghế trống.');
      await queryClient.invalidateQueries({queryKey:['core',user?.id]});
      return false;
    }
  }
  const rebuyLimit=detail.templateSnapshot.structure.rebuyLimit;
  const canBuy=editable && !clock.buyInClosed;
  const selected=tableList.find(t=>t.id===selectedTable);
  const activeTables=tableList.filter(t=>t.active);
  function beginDrag(event:PointerEvent,player:DragPlayer) {
    if(!editable || write.isPending || event.button!==0)return;
    event.currentTarget.setPointerCapture(event.pointerId);
    dragged.current=false;
    dragStart.current={player,x:event.clientX,y:event.clientY};
  }
  function moveDrag(event:PointerEvent) {
    const start=dragStart.current;
    if(start && Math.hypot(event.clientX-start.x,event.clientY-start.y)>8) {
      dragged.current=true;
      setDrag({player:start.player,x:event.clientX,y:event.clientY});
      if(event.clientY<64)window.scrollBy(0,-24);
      else if(event.clientY>window.innerHeight-64)window.scrollBy(0,24);
    }
  }
  async function dropDrag(event:PointerEvent) {
    const start=dragStart.current;dragStart.current=null;
    if(!start || !drag)return;
    setDrag(null);
    const element=document.elementFromPoint(event.clientX,event.clientY);
    const seat=element?.closest<HTMLElement>('[data-seat-table]');
    if(seat) {
      const body=start.player.assignmentId ? {targetTableId:seat.dataset.seatTable,seatNumber:Number(seat.dataset.seatNumber)} :
        {playerId:start.player.playerId,seatNumber:Number(seat.dataset.seatNumber)};
      await mutate(start.player.assignmentId?'/assignments/'+start.player.assignmentId+'/transfer':'/tables/'+seat.dataset.seatTable+'/assignments','POST',body);
    } else if(element?.closest('[data-unseated]') && start.player.assignmentId) {
      await mutate('/assignments/'+start.player.assignmentId+'/release','POST',{});
    }
  }
  return <section className="space-y-4" onPointerMove={moveDrag} onPointerUp={dropDrag}
    onPointerCancel={()=>{dragStart.current=null;setDrag(null);}}>
    {drag && <div className="fixed pointer-events-none z-[100] rounded-xl border border-emerald-500 bg-surface p-3 shadow-xl" style={{left:drag.x+14,top:drag.y+14}}>{drag.player.name}</div>}

    <h3 className="font-semibold">Quản lý bàn và người tham gia</h3>
    <p className="text-sm">Hội viên duy nhất {grouped.size} · Tổng lượt Buy {list.length} · Re-buy {list.filter(p=>p.entryType==='RE_ENTRY').length} · Còn lại {rows.filter(r=>!r.player.eliminatedAt).length} · Bàn hoạt động {activeTables.length} · Ghế trống {assignmentsReady?activeTables.reduce((n,t)=>n+t.capacity-seatRows(t.id).length,0):'Đang tải…'}</p>
    <p className="text-xs text-muted">Trạng thái bàn vật lý áp dụng chung tại quán. Danh sách ghế bao gồm người chơi ở mọi phiên.</p>
    {(error || tables.error || seats.some(s=>s.error)) && <p role="alert" className="text-danger">{error || 'Chưa tải được bàn và ghế. Vui lòng thử lại.'}</p>}
    <div className="grid gap-4 xl:grid-cols-2 2xl:grid-cols-3">{tableList.map(table=><section key={table.id} className="rounded-xl border border-line bg-field p-3 space-y-3">
      <button className="font-semibold text-left" onClick={()=>setSelectedTable(table.id)}>{table.label} · {table.active?'Đang hoạt động':'Chưa mở'}</button>
      <p className="text-sm">Sức chứa {table.capacity} · Đang chơi {seatRows(table.id).length} · Trống {assignmentsReady?table.capacity-seatRows(table.id).length:'…'}</p>
      <PokerTableDiagram label={table.label} capacity={table.capacity} active={table.active} seats={seatRows(table.id)}
        dragging={!!drag} busy={!editable || write.isPending || !assignmentsReady} tableId={table.id}
        onDrag={beginDrag} onSelect={()=>setSelectedTable(table.id)} buyCount={id=>grouped.get(id)?.length ?? 0}/>
      <div className="flex flex-wrap gap-2">
        {canBuy && table.active && <Button size="sm" disabled={write.isPending || !assignmentsReady || seatRows(table.id).length>=table.capacity} onClick={()=>open('add',undefined,undefined,table.id)}>+ Thêm người chơi</Button>}
        {user?.role==='ADMIN' && <Button size="sm" variant="outline" disabled={write.isPending || !assignmentsReady || (table.active && seatRows(table.id).length>0)} onClick={()=>mutate('/tables/'+table.id,'PATCH',{active:!table.active})}>{table.active?'Đóng bàn':'Mở bàn'}</Button>}
      </div>
    </section>)}</div>
    <section data-unseated className={'rounded-xl border-2 border-dashed p-4 space-y-3 '+(drag?'border-emerald-500 bg-emerald-700/10':'border-line')}>
      <h4 className="font-semibold">Chưa xếp bàn · {rows.filter(r=>!r.player.eliminatedAt && !r.player.tableId).length}</h4>
      <div className="flex flex-wrap gap-2">{rows.filter(r=>!r.player.eliminatedAt && !r.player.tableId).map(({player,entries})=>
        <button type="button" key={player.id} className="flex items-center gap-2 rounded-xl border border-line bg-surface p-3 text-sm"
          style={{touchAction:'none'}} onPointerDown={event=>beginDrag(event,{playerId:player.playerId,name:player.fullName})}
          onClick={()=>{if(editable && !dragged.current)open('seat',player);}}>
          <GripVertical size={16}/>{player.fullName} · Buy {entries.length}
        </button>)}</div>
    </section>
    {selected && <section className="rounded-xl border border-line p-3 space-y-2"><h4>{selected.label} · Vị trí người chơi</h4>
      {seatRows(selected.id).map(seat=><div key={seat.id} className="flex flex-wrap items-center gap-3"><span>Ghế {seat.seatNumber} · {seat.playerName}</span>
        {editable && <><Button size="sm" variant="outline" disabled={write.isPending} onClick={()=>open('transfer',undefined,seat)}>Chuyển bàn / ghế</Button><Button size="sm" variant="outline" disabled={write.isPending} onClick={()=>open('release',undefined,seat)}>Giải phóng ghế</Button></>}
      </div>)}
      {!seatRows(selected.id).length && <p>Chưa có người chơi.</p>}
      {editable && selected.active && <div className="flex flex-wrap items-end gap-2">
        <Select label="Hội viên đang chơi chưa có ghế" value={unseated} onChange={e=>setUnseated(e.target.value)}>
          <option value="">Chọn hội viên</option>
          {rows.filter(r=>!r.player.eliminatedAt && !r.player.tableId).map(({player})=><option key={player.id} value={player.id}>{player.fullName}</option>)}
        </Select>
        <Button size="sm" disabled={!unseated} onClick={()=>{
          const player=rows.find(r=>r.player.id===unseated)?.player;
          if(player)open('seat',player,undefined,selected.id);
        }}>Xếp ghế</Button>
      </div>}
    </section>}
    {canBuy && <Button disabled={write.isPending} onClick={()=>open('add')}>+ Thêm người chơi</Button>}
    <div className="overflow-x-auto"><table className="w-full text-sm text-left"><thead><tr>{['STT','Tên hội viên','Bàn','Ghế','Số Buy','Trạng thái','Thao tác'].map(t=><th className="p-2" key={t}>{t}</th>)}</tr></thead>
      <tbody>{rows.map(({entries,player},i)=><tr key={player.playerId} className="border-t border-line">
        <td className="p-2">{i+1}</td><td>{player.fullName}</td><td>{player.tableLabel ?? 'Chưa xếp bàn'}</td><td>{player.seatNumber ?? '—'}</td><td>{entries.length}</td><td>{player.eliminatedAt?'Đã loại':'Đang chơi'}</td>
        <td className="flex flex-wrap gap-2 p-2">{editable && !player.eliminatedAt && <Button variant="outline" size="sm" className="text-red-500 border-red-300" disabled={write.isPending} onClick={()=>open('eliminate',player)}>Loại</Button>}
          {editable && <Button size="sm" variant="ghost" title="Xóa đăng ký nhầm" aria-label={'Xóa đăng ký nhầm '+player.fullName} disabled={write.isPending} onClick={()=>open('cancel',player)}><Trash2 size={16}/></Button>}
          {canBuy && player.eliminatedAt && (rebuyLimit==null || entries.filter(e=>e.entryType==='RE_ENTRY').length<rebuyLimit) && <Button size="sm" disabled={write.isPending} onClick={()=>open('rebuy',player)}>Re-buy</Button>}
        </td></tr>)}</tbody></table></div>
    {dialog && <Modal isOpen title={dialog.kind==='cancel'?'Xóa đăng ký nhầm':dialog.kind==='eliminate'?'Xác nhận loại người chơi':dialog.kind==='release'?'Giải phóng ghế':dialog.kind==='rebuy'?'Re-buy':dialog.kind==='transfer'?'Chuyển bàn / ghế':dialog.kind==='seat'?'Xếp ghế':'+ Thêm người chơi'} onClose={()=>{if(!write.isPending)setDialog(null);}}>
      <form className="space-y-3" onSubmit={async event=>{
        event.preventDefault();
        let path='',body:object={};
        if(dialog.kind==='cancel'){path='/tournaments/'+detail.session.id+'/participants/'+cancelEntry;body={reason};}
        else if(dialog.kind==='eliminate')path='/tournaments/'+detail.session.id+'/participants/'+dialog.player!.id+'/eliminate';
        else if(dialog.kind==='release')path='/assignments/'+dialog.seat!.id+'/release';
        else if(dialog.kind==='transfer'){path='/assignments/'+dialog.seat!.id+'/transfer';body={targetTableId:target,seatNumber:Number(position)};}
        else if(dialog.kind==='seat'){path='/tables/'+target+'/assignments';body={playerId:dialog.player!.playerId,seatNumber:Number(position)};}
        else {path='/tournaments/'+detail.session.id+'/participants';body={playerId:dialog.player?.playerId ?? member?.id,entryType:dialog.kind==='rebuy'?'RE_ENTRY':'BUY_IN',tableId:target,seatNumber:Number(position),checkInNow:true};}
        if(await mutate(path,dialog.kind==='cancel'?'DELETE':'POST',body))setDialog(null);
      }}>
        {dialog.player && <p>{dialog.player.fullName} · Số Buy {grouped.get(dialog.player.playerId)?.length}</p>}
        {dialog.kind==='cancel' && dialog.player && <>
          <p>Bàn {dialog.player.tableLabel ?? 'Chưa xếp bàn'} · Ghế {dialog.player.seatNumber ?? '—'}</p>
          <p className="text-warning">Hủy lượt đăng ký sẽ thay đổi số Buy, số người và chip của giải. Lượt đã thi đấu hoặc có kết quả, điểm thưởng sẽ bị chặn.</p>
          <Select label="Lượt đăng ký cần hủy" value={cancelEntry} onChange={e=>setCancelEntry(e.target.value)}>
            {grouped.get(dialog.player.playerId)?.map((p,i)=><option key={p.id} value={p.id}>Lượt {i+1} · {p.entryType==='BUY_IN'?'Buy-in':'Re-buy'} · {p.eliminatedAt?'Đã loại':p.checkedInAt?'Đang chơi':'Chưa check-in'}</option>)}
          </Select>
          <Input label="Lý do xóa đăng ký" required maxLength={500} value={reason} onChange={e=>setReason(e.target.value)}/>
        </>}
        {dialog.seat && <p>{dialog.seat.playerName} · Ghế {dialog.seat.seatNumber}</p>}
        {dialog.kind==='add' && <>
          <Input label="Tìm hội viên" value={search} onChange={e=>{setSearch(e.target.value);setPage(0);setMember(undefined);}}/>
          <Select label="Chọn hội viên" value={member?.id ?? ''} onChange={e=>setMember(members.data?.items.find(m=>m.id===e.target.value))}><option value="">Chọn hội viên</option>{members.data?.items.filter(m=>!grouped.has(m.id)).map(m=><option key={m.id} value={m.id}>{m.fullName}</option>)}</Select>
          <ServerPageControls page={page} total={members.data?.totalElements ?? 0} onPage={setPage}/>
        </>}
        {!['eliminate','release','cancel'].includes(dialog.kind) && <>
          <Select label="Bàn đang hoạt động" value={target} onChange={e=>{setTarget(e.target.value);setPosition('');}}><option value="">Chọn bàn</option>{activeTables.map(t=><option key={t.id} value={t.id}>{t.label}</option>)}</Select>
          <Select label="Ghế trống" value={position} onChange={e=>setPosition(e.target.value)}><option value="">Chọn ghế</option>{Array.from({length:activeTables.find(t=>t.id===target)?.capacity ?? 0},(_,i)=>i+1).filter(n=>!seatRows(target).some(s=>s.seatNumber===n)).map(n=><option key={n} value={n}>Ghế {n}</option>)}</Select>
        </>}
        {error && <p role="alert" className="text-danger">{error}</p>}
        <Button type="submit" disabled={write.isPending || !assignmentsReady || (!['eliminate','release','cancel'].includes(dialog.kind) && (!target || !position || (dialog.kind==='add' && !member)))}>Xác nhận</Button>
      </form>
    </Modal>}
  </section>;
}
