import { TournamentCover } from './TournamentCover';
import { Modal } from '../../components/ui/Modal';
import { api } from '../../api/client';
import { useRead, useDebounce, type Page } from '../../api/core';
import { tourError, templateModel, useTournamentWrite, type TemplateRow, type TemplateDetail, type SessionRow, type SessionDetail } from '../../api/tournaments';
import { ServerPageControls } from '../../components/ui/ServerPageControls';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Plus, Edit2, Trash2 } from 'lucide-react';
import { toast } from 'sonner';
import { useAuthStore } from '../../stores/authStore';
import type { TournamentTemplate } from '../../types/tournamentTemplate';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';
import { TourFormModal } from './TourFormModal';

const statuses = { CREATED: 'Chưa bắt đầu', PAUSED: 'Tạm dừng', RUNNING: 'Đang chạy', FINISHED: 'Đã chốt · FINISHED', COMPLETED: 'Đã kết thúc', CANCELLED: 'Đã lưu lịch sử' };
export const TourListPage = () => {
  const hasPermission = useAuthStore(s=>s.hasPermission);
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [templatePage,setTemplatePage] = useState(0);
  const [sessionPage,setSessionPage] = useState(0);
  const [retired,setRetired] = useState('');
  const [history,setHistory] = useState(false);
  const [sessionStatus,setSessionStatus]=useState('');
  const [viewing,setViewing]=useState('');
  const [editing, setEditing] = useState<TournamentTemplate | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [deleting, setDeleting] = useState<TemplateRow | null>(null);
  const q=useDebounce(query);
  const templates=useRead<Page<TemplateRow>>('/tournament-templates',{q,retired,page:String(templatePage)});
  const sessions=useRead<Page<SessionRow>>('/tournaments',{q,status:sessionStatus,
    archived:history && !sessionStatus?'true':history?'':'false',page:String(sessionPage)});
  const viewed=useRead<TemplateDetail>('/tournament-templates/'+viewing,{},!!viewing);
  const viewedTemplate=viewed.data ? templateModel(viewed.data) : undefined;
  const write=useTournamentWrite<SessionDetail>();
  const canManage = hasPermission('TOUR_MANAGE');
  const canCreateSession = canManage || hasPermission('TOUR_OPERATE');
  const loadError=templates.error || sessions.error;
  async function edit(id:string) {
    try {
      const template=await api<TemplateDetail>('/tournament-templates/'+id);
      setEditing(templateModel(template));
      setFormOpen(true);
    } catch (error) {toast.error(tourError(error));}
  }
  return <section className="space-y-[var(--section-gap)]">
    <div className="flex flex-wrap justify-between gap-[var(--component-gap)]">
      <div><h1 className="page-title text-2xl font-semibold text-content">Quản lý giải đấu</h1><p className="mt-2 text-sm text-muted">Mẫu giải lưu cấu hình cố định. Mỗi phiên giải có đồng hồ, người chơi và lịch sử riêng.</p></div>
      {canManage && <Button variant="gold" leftIcon={<Plus className="w-4 h-4" />} onClick={() => { setEditing(null); setFormOpen(true); }}>Tạo mẫu giải</Button>}
    </div>
    <Input label="Tìm mẫu hoặc phiên giải" value={query} onChange={(event) => {setQuery(event.target.value);setTemplatePage(0);setSessionPage(0);}} />
    {loadError && <p role="alert" className="rounded-xl border border-danger/30 bg-danger/10 p-4 text-danger">{tourError(loadError)}</p>}
    <div className="space-y-4"><h2 className="text-xl font-semibold text-content">Mẫu giải đấu</h2>
      <select aria-label="Trạng thái mẫu" value={retired} onChange={e=>{setRetired(e.target.value);setTemplatePage(0);}}>
        <option value="">Tất cả mẫu</option><option value="false">Đang sử dụng</option><option value="true">Đã ngừng</option>
      </select>
      <div className="tour-card-grid">
        {templates.data?.items.map(template=><article key={template.id} className="rounded-2xl border border-line bg-surface p-[var(--card-padding)] space-y-4">
          <h3 className="text-lg font-semibold text-content break-words">{template.name}</h3>
          <p className="text-sm text-muted">{template.code} · {template.retired?'Đã ngừng':'Đang sử dụng'}</p>
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" onClick={()=>setViewing(template.id)}>Xem mẫu</Button>
            {canCreateSession && !template.retired && <Button disabled={write.isPending} onClick={async()=>{
              try {
                const result=await write.mutateAsync({path:'/tournaments',method:'POST',body:{templateId:template.id}});
                navigate('/tours/clock/'+result.session.id);
              } catch (error) {toast.error(tourError(error));}
            }}>Tạo phiên mới</Button>}
            {canManage && <>
              <Button variant="outline" aria-label={`Chỉnh sửa mẫu ${template.name}`} leftIcon={<Edit2 className="w-4 h-4"/>} onClick={()=>edit(template.id)}>Chỉnh sửa mẫu</Button>
              <Button variant="outline" disabled={write.isPending} onClick={()=>write.mutate({path:'/tournament-templates/'+template.id+'/copy',method:'POST',body:{}},{onError:e=>toast.error(tourError(e))})}>Sao chép mẫu</Button>
              <Button variant="outline" disabled={write.isPending} onClick={()=>write.mutate({path:'/tournament-templates/'+template.id,method:'PATCH',body:{retired:!template.retired}},{onError:e=>toast.error(tourError(e))})}>{template.retired?'Khôi phục mẫu':'Ngừng sử dụng'}</Button>
              <Button variant="outline" aria-label={`Xóa mẫu ${template.name}`} onClick={()=>setDeleting(template)}><Trash2 className="w-4 h-4"/></Button>
            </>}
          </div>
        </article>)}
      </div>
      {templates.isPending && <p role="status">Đang tải mẫu giải…</p>}
      {templates.isSuccess && !templates.data.items.length && <p>Chưa có mẫu giải phù hợp.</p>}
      <ServerPageControls page={templatePage} total={templates.data?.totalElements ?? 0} onPage={setTemplatePage}/>
    </div>
    <div className="space-y-4">
      <h2 className="text-xl font-semibold text-content">{history?'Lịch sử giải đấu':'Các phiên giải hiện tại'}</h2>
      <Button variant="outline" onClick={()=>{setHistory(!history);setSessionStatus('');setSessionPage(0);}}>{history?'Phiên hiện tại':'Lịch sử giải đấu'}</Button>
      <select aria-label="Trạng thái phiên" value={sessionStatus} onChange={e=>{setSessionStatus(e.target.value);setSessionPage(0);}}>
        <option value="">{history?'Đã lưu trữ':'Mọi phiên chưa lưu trữ'}</option>
        {(history?['COMPLETED','CANCELLED']:['CREATED','RUNNING','PAUSED']).map(status=><option key={status} value={status}>{statuses[status as keyof typeof statuses]}</option>)}
      </select>
      <div className="tour-card-grid">{sessions.data?.items.filter(row=>history || row.status!=='CANCELLED').map(session=><article key={session.id} className="rounded-2xl border border-line bg-surface p-[var(--card-padding)] space-y-3">
        <h3 className="font-semibold text-content break-words">{session.name}</h3>
        <p className="text-sm text-muted">{session.code} · {statuses[session.status]}</p>
        <p className="text-sm text-secondary">Total Entries {session.entries} · Players Remaining / Unique Players {session.remaining} / {session.uniquePlayers}</p>
        <Link className="inline-flex min-h-[var(--button-height)] items-center text-success underline underline-offset-4" to={`/tours/clock/${session.id}`}>Mở phiên giải</Link>
      </article>)}</div>
      {sessions.isPending && <p role="status">Đang tải phiên giải…</p>}
      {sessions.isSuccess && !sessions.data.items.length && <p>Chưa có phiên giải phù hợp.</p>}
      <ServerPageControls page={sessionPage} total={sessions.data?.totalElements ?? 0} onPage={setSessionPage}/>
    </div>
    {viewing && <Modal isOpen onClose={()=>setViewing('')} title={viewedTemplate?.name ?? 'Mẫu giải'} maxWidth="2xl">
      {viewed.error && <p role="alert">{tourError(viewed.error)}</p>}
      {viewed.isPending && <p>Đang tải mẫu giải…</p>}
      {viewedTemplate && <div className="space-y-3">
        <TournamentCover title={viewedTemplate.name} config={viewedTemplate.tourBackground}/>
        <p>{viewedTemplate.description}</p><p>Starting Stack {viewedTemplate.startingChips.toLocaleString('vi-VN')}</p>
        <ul>{viewedTemplate.structure.stages.map(stage=><li key={stage.id}>{stage.name} · {stage.durationMinutes} phút{stage.stageType==='LEVEL'?' · '+stage.smallBlind+'/'+stage.bigBlind+' · Ante '+stage.ante:''}</li>)}</ul>
      </div>}
    </Modal>}
    {formOpen && <TourFormModal isOpen onClose={()=>{setFormOpen(false);setEditing(null);}} tourToEdit={editing}/>}
    <ConfirmDialog isOpen={!!deleting} onClose={()=>setDeleting(null)} title="Xóa mẫu giải?" message={`Xóa mẫu “${deleting?.name}”?`}
      confirmText="Xóa mẫu" variant="danger" onConfirm={()=>{if(deleting) write.mutate({path:'/tournament-templates/'+deleting.id,method:'DELETE'},{onError:e=>toast.error(tourError(e))});}}/>
  </section>;
};
