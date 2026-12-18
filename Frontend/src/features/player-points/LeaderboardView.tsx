import React, { useState } from 'react';
import { useRead,useDebounce,type Page } from '../../api/core';
import { tourError,pointsText } from '../../api/tournaments';
import type { Ranking } from '../../api/points';
import { useAuthStore } from '../../stores/authStore';
import { ReportStatus } from '../reports/ReportStatus';
import { ServerPageControls } from '../../components/ui/ServerPageControls';
import { Card, CardContent } from '../../components/ui/Card';
import { StatusBadge } from '../../components/ui/Badge';
import { Input } from '../../components/ui/Input';

import { Search, Sparkles, Crown } from 'lucide-react';

export const LeaderboardView: React.FC = () => {
  const [searchTerm,setSearchTerm]=useState('');
  const [tierFilter,setTierFilter]=useState('');
  const [page,setPage]=useState(0);
  const list=useRead<Page<Ranking>>('/leaderboard',{q:useDebounce(searchTerm),tier:tierFilter,page:String(page)});
  const podium=useRead<Page<Ranking>>('/leaderboard',{size:'3'});
  const player=useAuthStore(state=>state.currentUser?.role==='PLAYER');
  const personal=useRead<{me:Ranking;totalRankedPlayers:number}>('/leaderboard/me',{},player);
  const filteredLeaderboard=list.isSuccess?list.data.items.map(row=>({...row,
    winRate:row.totalToursPlayed?100*row.toursWon/row.totalToursPlayed:0,
  })):[];
  const top3=podium.data?.items ?? [];

  return (
    <div className="space-y-[var(--section-gap)] max-w-6xl mx-auto">
      {/* Title */}
      <div className="text-center space-y-1">
        <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-amber-500/10 border border-amber-500/30 text-warning text-xs font-semibold mb-1">
          <Sparkles className="w-3.5 h-3.5" /> BẢNG XẾP HẠNG THỂ THAO TRÍ TUỆ 2026
        </div>
        <h1 className="page-title text-2xl font-semibold text-content tracking-tight">
          Bảng Vinh Danh Hội Viên Poker Club
        </h1>
        <p className="text-xs sm:text-sm text-muted max-w-xl mx-auto">
          Tôn vinh các tay bài có phong độ xuất sắc và điểm tích lũy thi đấu phong trào cao nhất
        </p>
      </div>
      {player && <div className="text-center text-xs text-muted">
        <ReportStatus query={personal} />
        {personal.isSuccess && <p>Hạng của tôi <strong className="text-warning">#{personal.data.me.rank} / {personal.data.totalRankedPlayers}</strong></p>}
      </div>}

      {/* Podium for Top 3 Players */}
      {top3.length >= 3 && (
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-[var(--component-gap)] pt-4 max-w-4xl mx-auto items-end">
          {/* Rank 2 (Silver) */}
          <div className="order-2 sm:order-1 bg-surface p-[var(--card-padding)] rounded-2xl border border-line-strong text-center flex flex-col items-center justify-between gap-[var(--component-gap)] min-h-52">
            <div className="space-y-2">
              <div className="w-12 h-12 rounded-full bg-slate-400/20 text-secondary font-bold flex items-center justify-center text-xl mx-auto border border-slate-400/40">
                {top3[1].rank}
              </div>
              <h4 className="font-bold text-content text-base">{top3[1].fullName}</h4>
              <StatusBadge status={top3[1].tier} />
            </div>
            <div className="w-full pt-3 border-t border-line-strong/60">
              <span className="text-xs text-muted uppercase">Hạng {top3[1].rank}</span>
              <div className="text-xl font-black text-content font-mono">
                {pointsText(top3[1].balance)} <span className="text-xs font-normal">điểm</span>
              </div>
            </div>
          </div>

          {/* Rank 1 (Gold - Taller Podium) */}
          <div className="order-1 sm:order-2 bg-surface p-[var(--card-padding)] rounded-2xl border-2 border-amber-500/60 text-center flex flex-col items-center justify-between gap-3 min-h-60 relative overflow-hidden">
            <div className="absolute top-0 inset-x-0 h-1 bg-[#d8b56c]" />
            <div className="space-y-2">
              <div className="relative inline-block">
                <div className="w-14 h-14 rounded-full bg-amber-500/20 text-warning font-black flex items-center justify-center text-2xl mx-auto border-2 border-amber-400">
                  {top3[0].rank}
                </div>
                <Crown className="w-6 h-6 text-warning absolute -top-3.5 -right-2 " />
              </div>
              <h3 className="font-semibold text-content text-lg">{top3[0].fullName}</h3>
              <StatusBadge status={top3[0].tier} />
            </div>
            <div className="w-full pt-3 border-t border-amber-500/30">
              <span className="text-xs font-bold text-warning uppercase tracking-wider">
                Quán quân bảng hạng
              </span>
              <div className="text-2xl sm:text-3xl font-black text-warning font-mono">
                {pointsText(top3[0].balance)} <span className="text-sm font-normal">điểm</span>
              </div>
            </div>
          </div>

          {/* Rank 3 (Bronze) */}
          <div className="order-3 bg-surface p-[var(--card-padding)] rounded-2xl border border-amber-900/40 text-center flex flex-col items-center justify-between gap-[var(--component-gap)] min-h-52">
            <div className="space-y-2">
              <div className="w-12 h-12 rounded-full bg-amber-700/20 text-amber-600 font-bold flex items-center justify-center text-xl mx-auto border border-amber-700/40">
                {top3[2].rank}
              </div>
              <h4 className="font-bold text-content text-base">{top3[2].fullName}</h4>
              <StatusBadge status={top3[2].tier} />
            </div>
            <div className="w-full pt-3 border-t border-line">
              <span className="text-xs text-muted uppercase">Hạng {top3[2].rank}</span>
              <div className="text-xl font-black text-warning font-mono">
                {pointsText(top3[2].balance)} <span className="text-xs font-normal">điểm</span>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Filter and Search Bar */}
      <div className="flex flex-wrap items-center justify-between gap-3 bg-surface p-3.5 rounded-2xl border border-line">
        <div className="w-full sm:w-72 min-w-0 sm:flex-1">
          <Input
            aria-label="Tìm theo tên hoặc mã hội viên..."
              placeholder="Tìm theo tên hoặc mã hội viên..."
            value={searchTerm}
            onChange={(e) => {setSearchTerm(e.target.value);setPage(0);}}
            leftIcon={<Search className="w-4 h-4" />}
          />
        </div>

        <div className="flex flex-wrap items-center gap-2 text-xs [&_select]:max-w-full">
          <span className="text-muted">Hạng bậc hội viên:</span>
          <select
            aria-label="Lọc theo cấp bậc"
              value={tierFilter}
            onChange={(e) => {setTierFilter(e.target.value);setPage(0);}}
            className="bg-raised border border-line-strong text-content text-xs rounded-lg px-3 py-2 focus:outline-none"
          >
            <option value="">Tất cả cấp bậc</option>
            <option value="DIAMOND">Diamond</option>
            <option value="PLATINUM">Platinum</option>
            <option value="GOLD">Gold</option>
            <option value="SILVER">Silver</option>
            <option value="BRONZE">Bronze</option>
          </select>
        </div>
      </div>

      {list.error && <p role="alert">{tourError(list.error)}</p>}
      {list.isPending && <p role="status">Đang tải bảng xếp hạng…</p>}
      {list.isSuccess && !filteredLeaderboard.length && <p>Không tìm thấy hội viên.</p>}
      {/* Complete Leaderboard Table */}
      <Card>
        <CardContent className="p-0">
          <div tabIndex={0} role="region" aria-label="Bảng xếp hạng có thể cuộn" className="overflow-x-auto">
            <table className="w-full text-xs text-left">
              <thead className="bg-surface text-muted font-semibold border-b border-line">
                <tr>
                  <th className="py-3 px-4 text-center w-16">Hạng</th>
                  <th className="py-3 px-4">Hội viên</th>
                  <th className="py-3 px-4">Cấp bậc</th>
                  <th className="py-3 px-4 text-center">Tour tham gia</th>
                  <th className="py-3 px-4 text-center">Số giải vô địch</th>
                  <th className="py-3 px-4 text-center">Tỷ lệ thắng (Win Rate)</th>
                  <th className="py-3 px-4 text-right">Tổng điểm tích lũy</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line/60">
                {filteredLeaderboard.map((entry) => (
                  <tr key={entry.playerId} className="hover:bg-raised/40 transition-colors">
                    <td className="py-3 px-4 text-center">
                      <span
                        className={`inline-flex items-center justify-center w-7 h-7 rounded-full font-black text-xs ${
                          entry.rank === 1
                            ? 'bg-amber-400 text-slate-950 shadow-glow-gold'
                            : entry.rank === 2
                            ? 'bg-slate-300 text-slate-950'
                            : entry.rank === 3
                            ? 'bg-amber-700 text-white'
                            : 'bg-raised text-muted'
                        }`}
                      >
                        {entry.rank}
                      </span>
                    </td>
                    <td className="py-3 px-4 font-bold text-content text-sm">
                      {entry.fullName}
                    </td>
                    <td className="py-3 px-4">
                      <StatusBadge status={entry.tier} />
                    </td>
                    <td className="py-3 px-4 text-center text-secondary font-medium">
                      {entry.totalToursPlayed}
                    </td>
                    <td className="py-3 px-4 text-center text-success font-bold">
                      {entry.toursWon}
                    </td>
                    <td className="py-3 px-4 text-center">
                      <div className="flex items-center justify-center gap-2">
                        <div className="w-16 bg-raised h-2 rounded-full overflow-hidden">
                          <div
                            className="bg-emerald-500 h-full rounded-full"
                            style={{ width: `${Math.min(100, entry.winRate * 2)}%` }}
                          />
                        </div>
                        <span className="text-secondary font-mono">{entry.winRate.toFixed(1)}%</span>
                      </div>
                    </td>
                    <td className="py-3 px-4 text-right font-mono font-black text-warning text-base">
                      {pointsText(entry.balance)} <span className="text-xs font-normal text-muted">điểm</span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>
      <ServerPageControls page={page} total={list.data?.totalElements ?? 0} onPage={setPage}/>
    </div>
  );
};

