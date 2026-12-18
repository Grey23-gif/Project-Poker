import { useRead, useDebounce, type Page } from '../../api/core';
import { displayTournament, terminal, tourError, useTournamentWrite, type SessionDetail, type SessionRow } from '../../api/tournaments';
import { useTournamentClock } from './useTournamentClock';
import { TournamentOperations } from './TournamentOperations';
import { useState } from 'react';
import { Clock, ExternalLink } from 'lucide-react';
import { useAuthStore } from '../../stores/authStore';
import { Button } from '../../components/ui/Button';
import { toast } from 'sonner';
import { Select } from '../../components/ui/Select';
import { Input } from '../../components/ui/Input';
import { TournamentCover } from './TournamentCover';
import { clockStageName, registrationEndDisplay } from '../../utils/tournamentRegistration';
import { ClockReadout } from './ClockReadout';

const statusLabels = { CREATED: 'Chưa bắt đầu', RUNNING: 'Đang diễn ra', PAUSED: 'Tạm dừng', FINISHED: 'Đã chốt · FINISHED', COMPLETED: 'Đã kết thúc', CANCELLED: 'Đã hủy' };
const number = (value: number) => new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 1 }).format(value);

export function TournamentOverview({detail,onSelect}:{detail:SessionDetail;onSelect:(id:string)=>void}) {
  const {hasPermission}=useAuthStore();
  const clock=useTournamentClock(detail.session.id,detail.clock);
  const state=clock.state ?? detail.clock;
  const tour=displayTournament(detail,state);
  const [sessionSearch,setSessionSearch]=useState('');
  const sessions=useRead<Page<SessionRow>>('/tournaments',{q:useDebounce(sessionSearch),archived:'false'});
  const matchingSessions=[detail.session,...(sessions.data?.items ?? []).filter(item=>item.id!==tour.id && !terminal(item.status))];
  const statistics=tour.statistics!;
  const stage=tour.structure.stages[state.stageIndex];
  const [editing,setEditing]=useState(false);
  const [name,setName]=useState(tour.name);
  const write=useTournamentWrite<SessionDetail>();
  const canEdit=tour.status==='CREATED' && !tour.archivedAt && (hasPermission('TOUR_OPERATE') || hasPermission('TOUR_MANAGE'));
  const metrics = [
    ['Players Remaining / Unique Players', `${number(statistics.playersRemaining)} / ${number(statistics.uniquePlayers)}`],
    ['Total Entries', number(statistics.entries)],
    ['Total Stack', number(statistics.totalStack)],
    ['Average Stack', number(detail.session.averageStack)],
  ];
  return <section className="space-y-[var(--section-gap)]" aria-labelledby="tournament-page-title" lang="vi">
    <div className="rounded-2xl border border-line bg-surface p-[var(--card-padding)] sm:p-[var(--card-padding)] space-y-4">
      <div><h1 id="tournament-page-title" className="page-title text-2xl font-semibold text-content">Giải đấu</h1>
        <p className="mt-2 text-sm text-muted">Chọn phiên giải, kiểm tra thông số rồi mở đồng hồ hiển thị.</p></div>
      {<div className="grid grid-cols-1 md:grid-cols-2 gap-3"><Input label="Tìm phiên theo tên hoặc mã" value={sessionSearch} onChange={(event) => setSessionSearch(event.target.value)} /><Select label="Chọn phiên giải" value={tour.id} onChange={(event) => onSelect(event.target.value)}>
        {matchingSessions.map((item) => <option key={item.id} value={item.id}>{item.name} · {new Date(item.createdAt).toLocaleString('vi-VN')} · {item.code}</option>)}
      </Select></div>}
    </div>

    <article className="rounded-2xl border border-line bg-surface p-[var(--card-padding)] sm:p-[var(--card-padding)] space-y-[var(--section-gap)]" aria-labelledby="selected-tournament-title">
      <TournamentCover config={tour.tourBackground} title={tour.name} />
      <div className="flex flex-wrap items-start justify-between gap-[var(--component-gap)]">
        <div className="min-w-0"><p className="text-xs font-mono text-muted">{tour.code}</p>
          <h2 id="selected-tournament-title" className="mt-2 text-xl font-semibold text-content break-words">{tour.name}</h2>
          {tour.description && <p className="mt-2 text-sm text-secondary">{tour.description}</p>}</div>
        <span className="rounded-lg border border-line bg-field px-3 py-2 text-sm text-secondary">{tour.archivedAt ? 'Đã lưu trữ · FINISHED' : tour.rewardStatus === 'TOP_REWARD_PENDING' ? 'FINISHED · Chờ duyệt TOP' : statusLabels[tour.status]}</span>
      </div>

      <div><h3 className="text-base font-semibold text-content mb-3">Thông số giải đấu</h3>
        <dl className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-3">{metrics.map(([label, value]) => <div key={label} className="rounded-xl border border-line bg-field p-4">
          <dt className="text-sm text-muted">{label}</dt><dd className="mt-2 text-2xl font-semibold tabular-nums text-content break-words">{value}</dd>
        </div>)}</dl>
      </div>

      <dl className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-[var(--component-gap)] text-sm">
        <div><dt className="text-muted">Giai đoạn hiện tại</dt><dd className="mt-1 font-semibold text-content">{stage ? clockStageName(stage, tour.structure.stages) : 'Chưa có cấu trúc'}</dd></div>
        <div><dt className="text-muted">Thời gian còn lại</dt><dd className="mt-1 font-mono font-semibold text-content"><ClockReadout plain sample={clock.sample} initial={state.remainingSeconds} isBreak={false}/></dd></div>
        <div><dt className="text-muted">Buy-in Status</dt><dd role="status" className={`mt-1 font-semibold ${state.buyInClosed ? 'text-warning' : 'text-success'}`}>{state.buyInClosed ? 'Buy-in Closed' : 'Buy-in Open'}</dd></div>
        <div><dt className="text-muted">Starting Stack</dt><dd className="mt-1 font-semibold text-content">{number(tour.startingChips)}</dd></div>
        <div><dt className="text-muted">Giới hạn người chơi</dt><dd className="mt-1 font-semibold text-content">{number(tour.maxPlayers)}</dd></div>
        <div><dt className="text-muted">Reg End</dt><dd className="mt-1 font-semibold text-content">{registrationEndDisplay(tour)}</dd></div>
      </dl>
      {!tour.buyInCloseBreakId && !tour.registrationEndStageId && !state.buyInClosed && <p role="status" className="rounded-xl border border-warning/30 bg-warning/10 p-3 text-sm text-warning">Phiên này chưa có mốc tự đóng Buy-in. Chọn “Tự động đóng Buy-in sau Break” trong mẫu giải rồi tạo phiên mới để áp dụng.</p>}
      {tour.statisticsNeedsReview && <p className="text-sm text-warning">Số liệu cũ cần đối soát.</p>}

      <details className="rounded-xl border border-line bg-field">
        <summary className="cursor-pointer min-h-[var(--button-height)] px-4 py-2.5 font-medium text-content focus-visible:outline focus-visible:outline-2 focus-visible:outline-emerald-500">Cấu trúc cược và Break · {tour.structure.stages.length} giai đoạn</summary>
        <div tabIndex={0} role="region" aria-label="Cấu trúc Level và Break có thể cuộn" className="overflow-x-auto"><table className="w-full text-sm text-left">
          <caption className="sr-only">Các Level cược và Break của {tour.name}</caption>
          <thead className="text-muted"><tr><th scope="col" className="px-4 py-3">Stage</th><th scope="col" className="px-4 py-3">Blinds</th><th scope="col" className="px-4 py-3">Ante</th><th scope="col" className="px-4 py-3">Duration</th></tr></thead>
          <tbody>{tour.structure.stages.map((item) => <tr key={item.id} className="border-t border-line text-content">
            <th scope="row" className="px-4 py-3 font-medium">{clockStageName(item, tour.structure.stages)}</th>
            <td className="px-4 py-3 tabular-nums">{item.stageType === 'BREAK' ? '—' : `${number(item.smallBlind || 0)} / ${number(item.bigBlind || 0)}`}</td>
            <td className="px-4 py-3 tabular-nums">{item.stageType === 'BREAK' ? '—' : number(item.ante || 0)}</td>
            <td className="px-4 py-3 whitespace-nowrap">{item.durationMinutes} phút</td>
          </tr>)}</tbody>
        </table></div>
      </details>
      <div className="flex flex-wrap items-center justify-between gap-[var(--component-gap)] border-t border-line pt-5">
        {canEdit && <Button variant="outline" onClick={()=>setEditing(!editing)}>Chỉnh sửa phiên</Button>}
        {editing && canEdit && <form className="flex gap-2" onSubmit={e=>{
          e.preventDefault();
          write.mutate({path:'/tournaments/'+tour.id,method:'PATCH',body:{name}},
            {onSuccess:()=>setEditing(false),onError:error=>toast.error(tourError(error))});
        }}><Input label="Tên phiên giải" value={name} required maxLength={150} onChange={e=>setName(e.target.value)}/><Button type="submit" disabled={write.isPending}>Lưu tên phiên</Button></form>}
        <a href={`/tours/clock/${tour.id}?view=clock`} target="_blank" rel="noopener noreferrer" aria-label={`Mở đồng hồ giải đấu ${tour.name} trong tab mới`} className="inline-flex min-h-[var(--button-height)] items-center justify-center gap-2 rounded-[10px] border border-transparent bg-poker-green px-3.5 py-2 text-sm leading-5 font-semibold text-[#06291e] transition-colors duration-150 hover:bg-poker-green-light focus-visible:ring-2 focus-visible:ring-emerald-300">
          <Clock className="w-4 h-4" aria-hidden="true" />Mở đồng hồ giải đấu<ExternalLink className="w-4 h-4" aria-hidden="true" />
        </a>
      </div>
      <p className="text-xs text-muted">Đồng hồ mở trong tab mới. Giải đang chạy tiếp tục giữ nguyên thời gian và trạng thái.</p>
    </article>
    {clock.error && <p role="alert">{clock.error}</p>}
    <TournamentOperations detail={detail} clock={state}/>
  </section>;
}
