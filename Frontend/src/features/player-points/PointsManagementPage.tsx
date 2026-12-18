import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useAuthStore } from '../../stores/authStore';
import { useDebounce,useRead,type Page } from '../../api/core';
import { tourError,pointsText } from '../../api/tournaments';
import { usePointWrite,type PlayerPoints,type PointDetail,type PointRequest,type Transaction } from '../../api/points';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Modal } from '../../components/ui/Modal';
import { Tabs } from '../../components/ui/Tabs';
import { StatusBadge } from '../../components/ui/Badge';
import { ServerPageControls } from '../../components/ui/ServerPageControls';
import { PointAdjustmentModal } from './PointAdjustmentModal';
import { formatDateTime } from '../../utils/formatters';

export function PointsManagementPage() {
  const auth=useAuthStore();
  const isPlayer=auth.currentUser?.role==='PLAYER';
  const [params,setParams]=useSearchParams();
  const tab=isPlayer?'transactions':params.get('tab') || 'pending';
  const ledgerOpen=tab==='transactions';
  const [page,setPage]=useState(0);
  const [search,setSearch]=useState('');
  const [status,setStatus]=useState('');
  const [creating,setCreating]=useState(false);
  const [selected,setSelected]=useState('');
  const [notes,setNotes]=useState('');
  const q=useDebounce(search);
  const requests=useRead<Page<PointRequest>>('/point-requests',{q,page:String(page),
    status:tab==='pending'?'PENDING':status,kind:tab==='top-tour'?'TOUR_REWARD':''},!isPlayer && !ledgerOpen);
  const ledger=useRead<Page<Transaction>>(isPlayer?'/me/point-transactions':'/point-transactions',isPlayer?
    {page:String(page)}:{page:String(page),q},ledgerOpen);
  const balance=useRead<PlayerPoints>('/players/'+auth.currentUser?.id+'/points',{},isPlayer);
  const detail=useRead<PointDetail>('/point-requests/'+selected,{},!!selected && !isPlayer);
  const write=usePointWrite();
  const selectedRequest=detail.isSuccess?detail.data.request:null;
  const canReview=selectedRequest?.status==='PENDING' && auth.hasPermission('POINT_APPROVE') &&
    (selectedRequest.systemGenerated || selectedRequest.requesterId!==auth.currentUser?.id);
  const error=requests.error || ledger.error || balance.error;
  function review(action:'approve'|'reject') {
    write.mutate({path:'/point-requests/'+selected+'/'+action, method:'POST',body:{reviewNotes:notes}},{onError:()=>{void detail.refetch();}});
  }
  return <section className="space-y-[var(--section-gap)]">
    <div className="flex flex-wrap justify-between gap-3">
      <h1 className="page-title text-2xl font-semibold">{isPlayer?'Điểm hội viên của tôi':'Quản Lý & Duyệt Điểm Thưởng Hội Viên'}</h1>
      <div className="flex gap-2">
        <Link to="/leaderboard"><Button variant="outline">Xem Bảng Xếp Hạng</Button></Link>
        {!isPlayer && auth.hasPermission('POINT_REQUEST') && auth.hasPermission('ACCOUNT_VIEW') && <Button variant="gold" onClick={()=>setCreating(true)}>Tạo Yêu Cầu Điều Chỉnh Điểm</Button>}
      </div>
    </div>
    <p className="rounded-xl border border-line bg-field p-3 text-sm text-muted">Điểm hội viên (PTS) dùng để ghi nhận thành tích và xếp hạng trong câu lạc bộ.</p>
    {balance.isSuccess && <p>Số dư <strong>{pointsText(balance.data.balance)} PTS</strong> · {balance.data.tier}</p>}
    {!isPlayer && <Tabs tabs={[{id:'pending',label:'Yêu Cầu Chờ Duyệt'},{id:'history',label:'Lịch Sử Tất Cả Yêu Cầu'},
      {id:'top-tour',label:'Top Tour'},{id:'transactions',label:'Nhật Ký Biến Động Điểm'}]}
      activeTab={tab} onChange={id=>{setPage(0);setParams({tab:id});}}/>}
    {!isPlayer && <Input label="Tìm yêu cầu hoặc giao dịch" value={search} onChange={e=>{setSearch(e.target.value);setPage(0);}}/>}
    {!isPlayer && !ledgerOpen && tab!=='pending' && <select aria-label="Trạng thái yêu cầu" value={status} onChange={e=>{setStatus(e.target.value);setPage(0);}}>
      <option value="">Tất cả</option><option value="PENDING">Chờ duyệt</option><option value="APPROVED">Đã duyệt</option><option value="REJECTED">Đã từ chối</option>
    </select>}
    {error && <p role="alert">{tourError(error)}</p>}
    {(ledgerOpen?ledger.isPending:requests.isPending) && <p role="status">Đang tải dữ liệu điểm…</p>}
    <div className="overflow-x-auto rounded-xl border border-line bg-surface"><table className="w-full text-left text-sm">
      <thead><tr>{(ledgerOpen?['Giao dịch','Hội viên','Điểm','Số dư','Người duyệt','Thời gian']:
        ['Yêu cầu','Loại','Lý do','Điểm','Trạng thái','Người gửi']).map(label=><th key={label} className="p-3">{label}</th>)}</tr></thead>
      <tbody>{ledgerOpen ? ledger.isSuccess && ledger.data.items.map(row=><tr key={row.requestItemId} className="border-t border-line">
        <td className="p-3">{row.requestCode}</td><td>{row.playerName}</td><td>{pointsText(row.amount)}</td>
        <td>{pointsText(row.balanceAfter)}</td><td>{row.reviewerName}</td><td>{formatDateTime(row.createdAt)}</td>
      </tr>) : requests.isSuccess && requests.data.items.map(row=><tr key={row.id} className="border-t border-line">
        <td className="p-3"><button onClick={()=>{setSelected(row.id);setNotes('');write.reset();}} className="text-success underline">{row.code}</button></td>
        <td>{row.systemGenerated?'Thưởng tự sinh từ giải':row.kind}</td><td>{row.reason}</td>
        <td>{pointsText(row.totalAmount)}</td><td><StatusBadge status={row.status}/></td><td>{row.requesterName}</td>
      </tr>)}</tbody>
    </table></div>
    {(ledgerOpen?ledger.isSuccess && !ledger.data.items.length:requests.isSuccess && !requests.data.items.length) && <p>Chưa có dữ liệu phù hợp.</p>}
    <ServerPageControls page={page} total={(ledgerOpen?ledger.data:requests.data)?.totalElements ?? 0} onPage={setPage}/>
    {creating && <PointAdjustmentModal isOpen onClose={()=>setCreating(false)}/>}
    <Modal isOpen={!!selected} title="Chi tiết yêu cầu điểm" onClose={()=>{if(!write.isPending)setSelected('');}}>
      {detail.error && <p role="alert">{tourError(detail.error)}</p>}
      {detail.isPending && <p>Đang tải…</p>}
      {selectedRequest && detail.data && <div className="space-y-3">
        <p>{selectedRequest.code} · {selectedRequest.status}</p><p>{selectedRequest.reason}</p>
        {selectedRequest.sessionName && <p>Giải đấu {selectedRequest.sessionName}</p>}
        <ul>{detail.data.items.map(item=><li key={item.id}>{item.topRank ? 'TOP '+item.topRank+' · ' : ''}{item.fullName} · {pointsText(item.amount)} PTS</li>)}</ul>
        {selectedRequest.reviewerName && <p>Người xử lý {selectedRequest.reviewerName} · {detail.data.reviewNotes}</p>}
        {canReview && <>
          <Input label="Ghi chú duyệt hoặc lý do từ chối" value={notes} maxLength={500} onChange={e=>setNotes(e.target.value)}/>
          <div className="flex gap-2"><Button disabled={write.isPending} onClick={()=>review('approve')}>Phê duyệt</Button>
            <Button variant="danger" disabled={write.isPending || !notes.trim()} onClick={()=>review('reject')}>Từ chối</Button></div>
        </>}
        {write.error && <p role="alert">{tourError(write.error)}</p>}
      </div>}
    </Modal>
  </section>;
}
