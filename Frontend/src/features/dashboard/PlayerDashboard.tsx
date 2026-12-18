import React, { useState } from 'react';
import { useRead } from '../../api/core';
import { useReport } from '../../api/reports';
import { pointsText, type Participant } from '../../api/tournaments';
import { ReportStatus } from '../reports/ReportStatus';
import { clubDateTime, percentText } from '../reports/reportPresentation';
import { Card, CardHeader, CardTitle, CardContent } from '../../components/ui/Card';
import { Button } from '../../components/ui/Button';
import { StatusBadge } from '../../components/ui/Badge';
import { formatNumber } from '../../utils/formatters';
import {
  Trophy,
  Coins,
  Clock,
  Sparkles,
  Info,
} from 'lucide-react';
import { Link } from 'react-router-dom';

export const PlayerDashboard: React.FC = () => {
  const dashboard = useReport('/dashboard/player');
  const stats = dashboard.data;
  const [showHistory, setShowHistory] = useState(false);
  const history = useRead<Participant[]>('/players/' + stats?.playerId + '/tournaments', {}, !!stats && showHistory);
  const transactions = stats?.recentTransactions ?? [];
  const runningTour = stats?.runningTournament;
  const myRank = stats?.leaderboardRank ?? '—';
  const myParticipatedTours = stats?.participatedTournaments ?? [];

  return (
    <div className="space-y-[var(--section-gap)] max-w-6xl mx-auto">
      {/* Welcome banner */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-[var(--component-gap)]">
        <div>
          <h1 className="page-title text-2xl font-semibold text-content flex flex-wrap items-center gap-2">
            Cổng Thông Tin Hội Viên
          </h1>
          <p className="text-xs sm:text-sm text-muted">
            Theo dõi điểm tích lũy phong trào, lịch sử giải đấu và bảng xếp hạng câu lạc bộ
          </p>
        </div>
        {runningTour && (
          <Link to={`/tours/clock/${runningTour.sessionId}`}>
            <Button
              variant="emerald"
              size="sm"
              leftIcon={<Clock className="w-4 h-4" />}
              className=""
            >
              Theo Dõi Tour Đang Trực Tiếp
            </Button>
          </Link>
        )}
      </div>

      <ReportStatus query={dashboard} />
      {stats && <>
      {/* Member Card & Key Stats */}
      <div className="grid grid-cols-1 md:grid-cols-3 gap-[var(--section-gap)]">
        {/* VIP Member Card */}
        <div className="relative rounded-2xl p-[var(--card-padding)] bg-surface border border-emerald-500/40 overflow-hidden flex flex-col justify-between gap-3 min-h-48 text-content group">
          <div className="absolute top-0 right-0 w-36 h-36 bg-emerald-500/10 rounded-full blur-2xl pointer-events-none" />
          <div className="absolute -bottom-8 -right-8 text-8xl text-success/10 font-bold select-none">
            ♠
          </div>

          <div className="flex justify-between items-start z-10">
            <div>
              <span className="text-xs font-mono tracking-widest text-success uppercase">
                ROYAL POKER CLUB
              </span>
              <h3 className="text-lg font-bold mt-0.5 tracking-wide">{stats.fullName}</h3>
            </div>
            <StatusBadge status={stats.tier} />
          </div>

          <div className="z-10 space-y-1">
            <span className="text-xs text-muted uppercase tracking-wider">Điểm Tích Lũy</span>
            <div className="text-3xl font-semibold text-warning tracking-tight flex items-center gap-2">
              <Coins className="w-6 h-6 text-warning" />
              {pointsText(stats.balance)}
              <span className="text-xs font-normal text-muted">Pts</span>
            </div>
          </div>

          <div className="flex justify-between items-end text-xs text-muted font-mono z-10 border-t border-line-strong/50 pt-2">
            <span>ID: {stats.memberCode}</span>
            <span>Hạng CLB: #{myRank}</span>
          </div>
        </div>

        {/* 2 Stats summary cards */}
        <Card className="p-[var(--card-padding)] flex flex-col justify-between">
          <div className="space-y-1">
            <span className="text-xs text-muted uppercase tracking-wider font-semibold">
              Thành Tích Giải Đấu
            </span>
            <div className="text-3xl font-bold text-content mt-2">
              {stats.toursWon} / {stats.totalToursPlayed}
            </div>
            <p className="text-xs text-success font-medium">Chiến thắng / Tham gia</p>
          </div>
          <div className="pt-4 border-t border-line text-xs text-muted space-y-1.5">
            <div className="flex justify-between">
              <span>Tỷ lệ vô địch (Win Rate):</span>
              <strong className="text-content">
                {percentText(stats.winRatePercent)}
              </strong>
            </div>
            <div className="flex justify-between">
              <span>Vị trí trên Leaderboard:</span>
              <strong className="text-warning">Hạng #{myRank}</strong>
            </div>
          </div>
        </Card>

        <Card className="p-[var(--card-padding)] flex flex-col justify-between">
          <div className="space-y-1">
            <span className="text-xs text-muted uppercase tracking-wider font-semibold">
              Quy Chế Điểm Thưởng
            </span>
            <div className="flex items-center gap-2 mt-2">
              <Sparkles className="w-6 h-6 text-warning" />
              <span className="text-lg font-bold text-content">Điểm Phong Trào CLB</span>
            </div>
            <p className="text-xs text-muted mt-1">
              Điểm thưởng thành tích được cộng sau mỗi giải đấu thể thao trí tuệ.
            </p>
          </div>

          <div className="p-3 bg-amber-500/10 border border-amber-500/20 rounded-xl text-xs text-warning space-y-1">
            <div className="flex items-center gap-1 font-semibold">
              <Info className="w-3.5 h-3.5" /> Lưu ý quy chế:
            </div>
            <p>Điểm Poker chỉ dùng xếp hạng vinh danh, không quy đổi thành tiền mặt hoặc hiện vật.</p>
          </div>
        </Card>
      </div>

      {/* Participated Tours and Point Transactions */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-[var(--section-gap)]">
        {/* Tournaments history */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between">
            <CardTitle>
              <Trophy className="w-4 h-4 text-success" />
              Giải Đấu Đã Tham Gia
            </CardTitle>
            <div className="flex flex-wrap gap-2 text-xs text-success">
              <Button size="sm" variant="ghost" aria-pressed={showHistory} onClick={() => setShowHistory(value => !value)}>
                {showHistory ? 'Thu gọn lịch sử' : 'Lịch sử đầy đủ'}
              </Button>
              <Link to="/tours" className="hover:underline self-center">Xem tất cả tour</Link>
            </div>
          </CardHeader>
          <CardContent className="space-y-3">
            {showHistory ? <>
              <ReportStatus query={history} />
              {history.isSuccess && (history.data.length ? history.data.map(entry => (
                <div key={entry.id} className="p-3 bg-surface rounded-xl border border-line flex flex-wrap items-center justify-between gap-2 text-xs">
                  <Link className="text-success hover:underline" to={'/tours/clock/' + entry.sessionId}>
                    {myParticipatedTours.find(tour => tour.sessionId === entry.sessionId)?.name ?? 'Phiên ' + entry.sessionId.slice(-8)}
                  </Link>
                  <StatusBadge status={entry.entryType} />
                  <span>{entry.checkedInAt ? 'Đã check-in' : 'Chưa check-in'}</span>
                </div>
              )) : <p className="py-8 text-center text-muted text-xs">Bạn chưa tham gia giải đấu nào.</p>)}
            </> : myParticipatedTours.length === 0 ? (
              <div className="py-8 text-center text-muted text-xs">
                Bạn chưa tham gia giải đấu nào gần đây.
              </div>
            ) : (
              myParticipatedTours.map((tour) => {
                return (
                  <div
                    key={tour.sessionId}
                    className="p-3 bg-surface rounded-xl border border-line flex items-center justify-between text-xs"
                  >
                    <div>
                      <div className="flex items-center gap-2">
                        <span className="font-semibold text-content"><Link to={'/tours/clock/'+tour.sessionId}>{tour.name}</Link></span>
                        <StatusBadge status={tour.status} />
                      </div>
                      <div className="text-xs text-muted mt-1">
                        {tour.code}
                      </div>
                    </div>

                    <div className="text-right">
                      {tour.eliminated ? (
                        <span className="text-muted">
                          Hạng dừng: #{tour.eliminatedRank ?? '—'}
                        </span>
                      ) : (
                        <span className="text-success font-bold">
                          {formatNumber(tour.currentChips)} chips
                        </span>
                      )}
                    </div>
                  </div>
                );
              })
            )}
          </CardContent>
        </Card>

        {/* Points History */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between">
            <CardTitle>
              <Coins className="w-4 h-4 text-warning" />
              Lịch Sử Biến Động Điểm
            </CardTitle>
            <Link to="/points" className="text-xs text-warning hover:underline">
              Xem sổ điểm
            </Link>
          </CardHeader>
          <CardContent className="space-y-3">
            {transactions.length === 0 ? (
              <div className="py-8 text-center text-muted text-xs">
                Chưa có giao dịch điểm nào được ghi nhận.
              </div>
            ) : (
              transactions.map((tx) => (
                <div
                  key={tx.requestItemId}
                  className="p-3 bg-surface rounded-xl border border-line flex items-center justify-between text-xs"
                >
                  <div className="space-y-0.5">
                    <div className="font-semibold text-content">{tx.reason}</div>
                    <div className="text-xs text-muted">
                      {clubDateTime(tx.createdAt)} • {tx.requestCode}
                    </div>
                  </div>

                  <div className="text-right">
                    <div
                      className={`font-bold text-sm ${
                        tx.amount > 0 ? 'text-success' : 'text-danger'
                      }`}
                    >
                      {tx.amount > 0 ? '+' : ''}{pointsText(tx.amount)} PTS
                    </div>
                    <div className="text-xs text-muted">
                      Số dư: {pointsText(tx.balanceAfter)} PTS
                    </div>
                  </div>
                </div>
              ))
            )}
          </CardContent>
        </Card>
      </div>
      </>}
    </div>
  );
};

