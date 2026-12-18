import React, { useState } from 'react';
import { Modal } from '../../components/ui/Modal';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { useRead, useDebounce, type Page } from '../../api/core';
import { tourError, type Member } from '../../api/tournaments';
import { usePointWrite } from '../../api/points';
import { ServerPageControls } from '../../components/ui/ServerPageControls';

export function PointAdjustmentModal({isOpen,onClose}:{isOpen:boolean;onClose:()=>void}) {
  const [search,setSearch]=useState('');
  const [page,setPage]=useState(0);
  const [selection,setSelection]=useState<Member>();
  const playerId=selection?.id ?? '';
  const [kind,setKind]=useState('MANUAL_BONUS');
  const [amount,setAmount]=useState('');
  const [reason,setReason]=useState('');
  const list=useRead<Page<Member>>('/players',{q:useDebounce(search),active:'true',page:String(page)},isOpen);
  const write=usePointWrite();

  return <Modal isOpen={isOpen} title="Tạo Yêu Cầu Điều Chỉnh Điểm Hội Viên" onClose={()=>{if(!write.isPending)onClose();}}>
    <form className="space-y-4" onSubmit={e=>{
      e.preventDefault();
      const points=Number(amount);
      write.mutate({path:'/point-requests',method:'POST',body:{kind,playerId,amount:kind==='PENALTY'?-points:points,reason}},
        {onSuccess:onClose});
    }}>
      <Input label="Tìm hội viên" value={search} onChange={e=>{setSearch(e.target.value);setPage(0);setSelection(undefined);}}/>
      <Select label="Hội viên" required value={playerId} onChange={e=>setSelection(list.data?.items.find(player=>player.id===e.target.value))}>
        <option value="">Chọn hội viên</option>
        {selection && !list.data?.items.some(player=>player.id===selection.id) && <option value={selection.id}>{selection.fullName}</option>}
        {list.data?.items.map(player=><option key={player.id} value={player.id}>{player.fullName} · {player.memberCode}</option>)}
      </Select>
      <ServerPageControls page={page} total={list.data?.totalElements ?? 0} onPage={setPage}/>
      <Select label="Loại điều chỉnh" value={kind} onChange={e=>setKind(e.target.value)}>
        <option value="MANUAL_BONUS">Cộng điểm</option><option value="EVENT">Điểm sự kiện</option><option value="PENALTY">Trừ điểm</option>
      </Select>
      <Input label="Số điểm (PTS)" required type="number" min="0.01" step="0.01" value={amount} onChange={e=>setAmount(e.target.value)}/>
      <Input label="Lý do" required maxLength={500} value={reason} onChange={e=>setReason(e.target.value)}/>
      {(list.error || write.error) && <p role="alert">{tourError(list.error || write.error)}</p>}
      <Button type="submit" disabled={!playerId || write.isPending}>Gửi yêu cầu</Button>
    </form>
  </Modal>;
}
