import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { useAuthStore } from '../../stores/authStore';
import { useRead, type Page } from '../../api/core';
import type { Ranking } from '../../api/points';
import { receiptData, type OrderDetail } from '../../api/pos';
import { useReport, useReportAccess } from '../../api/reports';
import { ReportStatus } from '../reports/ReportStatus';
import { clubDateTime, comparisonText, formatOrderAverage, paymentColor, paymentLabel } from '../reports/reportPresentation';
import { pointsText } from '../../api/tournaments';
import { StatsCard } from '../../components/ui/StatsCard';
import { Card, CardHeader, CardTitle, CardContent } from '../../components/ui/Card';
import { Button } from '../../components/ui/Button';
import { StatusBadge } from '../../components/ui/Badge';
import { ReceiptModal } from '../../components/shared/ReceiptModal';
import { formatVND, formatNumber } from '../../utils/formatters';
import {
  DollarSign,
  ShoppingBag,
  Trophy,
  Users,
  Clock,
  Coins,
  ArrowRight,
  Coffee,
  ChevronRight,
  TrendingUp,
} from 'lucide-react';
import {
  ResponsiveContainer,
  AreaChart,
  Area,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  Tooltip,
  PieChart,
  Pie,
  Cell,
} from 'recharts';

export const AdminDashboard: React.FC = () => {
  const { currentUser, permissions } = useAuthStore();
  const allowed = useReportAccess();
  const dashboard = useReport('/dashboard');
  const stats = dashboard.data;
  const canOpenReceipt = permissions.includes('POS_ORDER');
  const canReadRanking = permissions.some(permission => permission === 'TOUR_VIEW' || permission === 'POINT_VIEW');
  const leaderboard = useRead<Page<Ranking>>('/leaderboard', { size: '5' }, !!stats && canReadRanking);
  const [receiptId, setReceiptId] = useState('');
  const receipt = useRead<OrderDetail>('/orders/' + receiptId, {}, !!stats && canOpenReceipt && !!receiptId);
  const activeShift = stats?.activeShift;
  const runningTour = stats?.runningTournament;
  const recentOrders = stats?.recentOrders ?? [];
  const pendingRequests = stats?.pendingPointRequests ?? [];
  const paymentData = stats?.revenueByPaymentMethod.map(row => ({
    name: paymentLabel(row.method), value: row.netRevenue, color: paymentColor(row.method),
  })) ?? [];
  const comparison = comparisonText(stats?.todayComparison);

  return (
    <div className="space-y-[var(--section-gap)]">
      {/* Top Welcome & Quick Actions */}
      <div className="flex flex-col xl:flex-row xl:items-end justify-between gap-5 pb-2">
        <div>
          <p className="page-eyebrow mb-2">Trung tâm điều hành</p>
          <div className="flex items-center gap-2">
            <h1 className="page-title text-xl sm:text-2xl font-semibold text-content">
              Tổng quan hoạt động
            </h1>
            
          </div>
          <p className="text-xs sm:text-sm text-muted mt-1">
            Xin chào, {currentUser?.fullName}. Theo dõi hoạt động câu lạc bộ tại một nơi.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          {canOpenReceipt && <Link to="/pos">
            <Button variant="emerald" size="sm" leftIcon={<Coffee className="w-4 h-4" />}>
              Bán Hàng POS
            </Button>
          </Link>}
          {runningTour ? (
            <Link to={`/tours/clock/${runningTour.sessionId}`}>
              <Button
                variant="gold"
                size="sm"
                leftIcon={<Clock className="w-4 h-4" />}
                className=""
              >
                Mở giải đấu
              </Button>
            </Link>
          ) : (
            <Link to="/tours">
              <Button variant="secondary" size="sm" leftIcon={<Trophy className="w-4 h-4" />}>
                Xem Giải Đấu
              </Button>
            </Link>
          )}
        </div>
      </div>

      {!allowed && <p role="alert" className="text-sm text-muted">Không Có Quyền Truy Cập dữ liệu tổng quan (REPORT_VIEW).</p>}
      {allowed && <ReportStatus query={dashboard} />}
      {stats && <>
      {/* 6 Core KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-[var(--component-gap)]">
        <StatsCard
          title="Doanh Thu Hôm Nay"
          value={formatVND(stats.todayRevenue)}
          subValue={comparison ? comparison + ' so với hôm qua' : undefined}
          icon={<DollarSign className="w-5 h-5 text-success" />}
          iconBgColor="bg-emerald-500/10 text-success"
          glow="green"
        />

        <StatsCard
          title="Đơn Hàng Cafe"
          value={stats.todayOrderCount}
          subValue="Hóa đơn hoàn tất hôm nay"
          icon={<ShoppingBag className="w-5 h-5 text-info" />}
          iconBgColor="bg-sky-500/10 text-info"
        />

        <StatsCard
          title="Giải Đấu Hoạt Động"
          value={stats.activeTournaments}
          subValue={runningTour?.name ?? (formatNumber(stats.totalTournaments) + ' giải trong kỳ')}
          icon={<Clock className="w-5 h-5 text-warning" />}
          iconBgColor="bg-amber-500/10 text-warning"
          glow={runningTour ? 'gold' : 'none'}
        />

        <StatsCard
          title="Tổng Hội Viên"
          value={stats.totalMembers}
          subValue={formatNumber(stats.activeMembers) + " hội viên hoạt động"}
          icon={<Users className="w-5 h-5 text-accent" />}
          iconBgColor="bg-purple-500/10 text-accent"
        />

        <StatsCard
          title="Ca Hoạt Động"
          value={activeShift ? activeShift.templateName : 'Chưa Mở'}
          subValue={activeShift ? activeShift.cashierName : 'Vui lòng mở ca'}
          icon={<Trophy className="w-5 h-5 text-success" />}
          iconBgColor="bg-emerald-500/10 text-success"
        />

        <StatsCard
          title="Duyệt Điểm Chờ"
          value={stats.pendingPointRequestCount}
          subValue="Yêu cầu cần Admin duyệt"
          icon={<Coins className="w-5 h-5 text-warning" />}
          iconBgColor="bg-amber-500/10 text-warning"
          glow={pendingRequests.length > 0 ? 'gold' : 'none'}
        />
      </div>

      <div className="flex flex-wrap gap-x-5 gap-y-2 text-xs text-muted">
        <span>Doanh thu trong kỳ <strong className="text-content">{formatVND(stats.periodRevenue)}</strong></span>
        <span>Đơn đã thanh toán <strong className="text-content">{formatNumber(stats.periodOrderCount)}</strong></span>
        <span>Trung bình mỗi đơn <strong className="text-content">{formatOrderAverage(stats.averageOrderValue)}</strong></span>
        <span>Bàn hoạt động <strong className="text-content">{stats.activeTableCount}/{stats.totalTableCount}</strong></span>
        <span>Ghế đang dùng <strong className="text-content">{stats.occupiedSeatsCount}/{stats.totalCapacitySeats}</strong></span>
        <span>Sắp hết hàng <strong className="text-content">{stats.lowStockCount}</strong></span>
      </div>
      {/* Main Charts & Running Tour Section */}
      <div className="grid grid-cols-1 xl:grid-cols-3 gap-5">
        {/* Left 2 Cols: Revenue Trend Chart */}
        <Card className="xl:col-span-2">
          <CardHeader className="flex flex-row items-center justify-between">
            <div>
              <CardTitle>
                <TrendingUp className="w-4 h-4 text-success" />
                Doanh thu 7 ngày qua
              </CardTitle>
              <p className="text-xs text-muted mt-1">
                Biểu đồ thống kê doanh thu dịch vụ Cafe và đồ uống theo ngày
              </p>
            </div>
            <Link to="/reports" className="text-xs text-success hover:underline flex items-center gap-1">
              Xem chi tiết <ChevronRight className="w-3.5 h-3.5" />
            </Link>
          </CardHeader>
          <CardContent className="h-72" role="img" aria-label="Biểu đồ doanh thu dịch vụ trong 7 ngày qua">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart data={stats.revenueTrend} margin={{ top: 10, right: 10, left: 0, bottom: 0 }}>
                <defs>
                  <linearGradient id="colorRevenue" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor="var(--chart-green)" stopOpacity={0.16} />
                    <stop offset="95%" stopColor="var(--chart-green)" stopOpacity={0.0} />
                  </linearGradient>
                </defs>
                <XAxis dataKey="label" stroke="var(--color-muted)" fontSize={12} tickLine={false} />
                <YAxis
                  stroke="var(--color-muted)"
                  fontSize={12}
                  tickLine={false}
                  tickFormatter={(val) => `${val / 1000000}M`}
                />
                <Tooltip
                  contentStyle={{
                    backgroundColor: 'var(--color-card)', color: 'var(--color-foreground)',
                    border: '1px solid var(--color-border)',
                    borderRadius: '8px',
                    fontSize: '12px',
                  }}
                  formatter={value => value == null ? '' : [formatVND(Number(value)), 'Doanh thu']}
                />
                <Area
                  type="monotone"
                  dataKey="netRevenue"
                  stroke="var(--chart-green)"
                  strokeWidth={2}
                  fillOpacity={1}
                  fill="url(#colorRevenue)"
                />
              </AreaChart>
            </ResponsiveContainer>
          </CardContent>
        </Card>

        {/* Right 1 Col: Payment Method Breakdown Pie */}
        <Card>
          <CardHeader>
            <CardTitle>Phương thức thanh toán</CardTitle>
            <p className="text-xs text-muted mt-1">Phân bổ Tiền Mặt vs Chuyển Khoản VietQR</p>
          </CardHeader>
          <CardContent className="flex flex-col items-center justify-center h-72">
            {paymentData.some(row => row.value > 0) ? <ResponsiveContainer width="100%" height={180}>
              <PieChart>
                <Pie
                  data={paymentData}
                  cx="50%"
                  cy="50%"
                  innerRadius={50}
                  outerRadius={75}
                  paddingAngle={5}
                  dataKey="value"
                >
                  {paymentData.map(entry => (
                    <Cell key={entry.name} fill={entry.color} />
                  ))}
                </Pie>
                <Tooltip
                  formatter={value => value == null ? '' : [formatVND(Number(value)), 'Doanh thu']}
                  contentStyle={{ backgroundColor: 'var(--color-card)', color: 'var(--color-foreground)', border: '1px solid var(--color-border)', borderRadius: '8px' }}
                />
              </PieChart>
            </ResponsiveContainer> : <p className="text-xs text-muted">Chưa có thanh toán đã xác nhận.</p>}
            <div className="flex flex-wrap justify-around gap-3 w-full mt-2 text-xs">
              <div className="flex items-center gap-2">
                <span className="w-3 h-3 rounded-full bg-emerald-500" />
                <span className="text-secondary">Tiền mặt: {formatVND(stats.cashRevenue)}</span>
              </div>
              <div className="flex items-center gap-2">
                <span className="w-3 h-3 rounded-full bg-amber-500" />
                <span className="text-secondary">VietQR: {formatVND(stats.bankRevenue)}</span>
              </div>
            </div>
          </CardContent>
        </Card>
      </div>

      {/* Currently Running Tour Highlight (if any) */}
      {runningTour && (
        <Card variant="table" className="p-[var(--card-padding)] border-emerald-800/60 relative overflow-hidden">
          <div className="flex flex-col md:flex-row md:items-center justify-between gap-[var(--component-gap)]">
            <div className="space-y-1.5">
              <div className="flex items-center gap-2">
                <span className="w-2.5 h-2.5 rounded-full bg-emerald-400 " />
                <StatusBadge status="RUNNING" label="TOUR ĐANG TRỰC TIẾP" />
                <span className="text-xs text-muted font-mono">[{runningTour.code}]</span>
              </div>
              <h2 className="text-xl font-bold text-content tracking-wide">{runningTour.name}</h2>
              <div className="text-xs text-secondary flex flex-wrap gap-[var(--component-gap)] pt-1">
                <span>
                  Giai đoạn hiện tại:{' '}
                  <strong className="text-success">
                    {runningTour.currentStageLabel ?? '—'}
                  </strong>
                </span>
                <span>
                  Mức cược:{' '}
                  <strong className="text-warning">
                    {runningTour.smallBlind ?? '—'} /{' '}
                    {runningTour.bigBlind ?? '—'}
                  </strong>
                </span>
                <span>
                  Unique Players:{' '}
                  <strong className="text-content">{runningTour.uniquePlayers} người</strong>
                </span>
              </div>
            </div>

            <div className="flex items-center gap-3">
              <Link to={`/tours/clock/${runningTour.sessionId}`}>
                <Button
                  variant="gold"
                  size="md"
                  leftIcon={<Clock className="w-4 h-4" />}
                  className=" font-bold"
                >
                  Điều khiển giải đấu
                </Button>
              </Link>
            </div>
          </div>
        </Card>
      )}

      {/* Bottom 2 Columns: Pending Approvals & Recent Orders */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-[var(--section-gap)]">
        {/* Pending Point Approvals Widget */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between">
            <div>
              <CardTitle>
                <Coins className="w-4 h-4 text-warning" />
                Yêu cầu chờ duyệt
              </CardTitle>
              <p className="text-xs text-muted mt-1">
                Phê duyệt điểm thưởng giải đấu hoặc điểm điều chỉnh cho hội viên
              </p>
            </div>
            <Link to="/points" className="text-xs text-success hover:underline">
              Xem tất cả ({stats.pendingPointRequestCount})
            </Link>
          </CardHeader>
          <CardContent className="space-y-3">
            {pendingRequests.length === 0 ? (
              <div role="status" className="py-8 text-center text-muted text-xs">
                Không có yêu cầu duyệt điểm nào đang chờ xử lý.
              </div>
            ) : (
              pendingRequests.slice(0, 4).map((req) => (
                <div
                  key={req.requestId}
                  className="p-3 bg-field/80 rounded-xl border border-line flex items-center justify-between gap-3 text-xs"
                >
                  <div className="space-y-0.5">
                    <div className="flex items-center gap-2">
                      <span className="font-semibold text-content">{req.code}</span>
                      <span className={`font-bold ${req.totalAmount > 0 ? 'text-success' : 'text-danger'}`}>
                        {req.totalAmount > 0 ? '+' : ''}{pointsText(req.totalAmount)} PTS
                      </span>
                    </div>
                    <p className="text-muted text-[11px] truncate max-w-xs">{req.reason}</p>
                    <p className="text-muted text-[10px]">Đề xuất bởi: {req.requesterName}</p>
                  </div>

                  <Link to="/points" className="text-success underline">Mở quản lý điểm</Link>
                </div>
              ))
            )}
          </CardContent>
        </Card>

        {/* Recent POS Orders */}
        <Card>
          <CardHeader className="flex flex-row items-center justify-between">
            <div>
              <CardTitle>
                <Coffee className="w-4 h-4 text-success" />
                Hóa đơn gần đây
              </CardTitle>
              <p className="text-xs text-muted mt-1">Các giao dịch thanh toán bàn gần nhất</p>
            </div>
            <Link to="/pos" className="text-xs text-success hover:underline">
              Vào POS Bán Hàng
            </Link>
          </CardHeader>
          <CardContent className="space-y-2.5">
            {recentOrders.length === 0 && <p className="py-8 text-center text-sm text-muted">Chưa có hóa đơn. Các giao dịch mới sẽ xuất hiện tại đây.</p>}
            {recentOrders.map((order) => (
              <div key={order.orderId} className="p-3 bg-field/80 rounded-xl border border-line flex items-center justify-between gap-3 text-xs">
                <div>
                  <div className="flex items-center gap-2">
                    <span className="font-bold text-content"><button type="button" className="hover:underline disabled:no-underline" disabled={!canOpenReceipt}
                      onClick={() => setReceiptId(order.orderId)}>{order.orderNumber}</button></span>
                    {order.tableLabel && <span className="text-muted font-mono">({order.tableLabel})</span>}
                  </div>
                  <div className="text-[11px] text-muted mt-0.5">
                    {order.customerName && <>{order.customerName} • </>}{clubDateTime(order.paidAt)}
                  </div>
                </div>

                <div className="text-right">
                  <div className="font-bold text-success">{formatVND(order.total)}</div>
                  <div className="text-[10px] text-muted">
                    {order.paymentMethod === 'CASH' ? 'Tiền mặt' : 'VietQR'}
                  </div>
                </div>
              </div>
            ))}
          </CardContent>
        </Card>
      </div>

      {/* Leaderboard Summary */}
      {canReadRanking && <Card>
        <CardHeader className="flex flex-row items-center justify-between">
          <div>
            <CardTitle>
              <Trophy className="w-4 h-4 text-warning" />
              Hội viên dẫn đầu
            </CardTitle>
            <p className="text-xs text-muted mt-1">
              Điểm xếp hạng thể thao trí tuệ phong trào của câu lạc bộ
            </p>
          </div>
          <Link to="/leaderboard" className="text-xs text-warning hover:underline flex items-center gap-1">
            Xem toàn bộ bảng hạng <ArrowRight className="w-3.5 h-3.5" />
          </Link>
        </CardHeader>
        <CardContent>
          <ReportStatus query={leaderboard} />
          {leaderboard.isSuccess && !leaderboard.data.items.length && <p className="text-xs text-muted">Chưa có hội viên xếp hạng.</p>}
          <div tabIndex={0} role="region" aria-label="Bảng tổng quan có thể cuộn" className="overflow-x-auto">
            <table className="w-full text-xs text-left">
              <thead>
                <tr className="border-b border-line text-muted font-medium pb-2">
                  <th className="py-2.5 px-3">Hạng</th>
                  <th className="py-2.5 px-3">Hội viên</th>
                  <th className="py-2.5 px-3">Hạng bậc</th>
                  <th className="py-2.5 px-3 text-center">Tour tham gia</th>
                  <th className="py-2.5 px-3 text-center">Vô địch</th>
                  <th className="py-2.5 px-3 text-right">Điểm tích lũy</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line/60">
                {leaderboard.isSuccess && leaderboard.data.items.map((player) => (
                  <tr key={player.playerId} className="hover:bg-raised/30 transition-colors">
                    <td className="py-2.5 px-3">
                      <span
                        className={`inline-flex items-center justify-center w-6 h-6 rounded-full font-bold text-xs ${
                          player.rank === 1
                            ? 'bg-amber-400 text-slate-950 '
                            : player.rank === 2
                            ? 'bg-slate-300 text-slate-950'
                            : player.rank === 3
                            ? 'bg-amber-700 text-white'
                            : 'text-muted'
                        }`}
                      >
                        {player.rank}
                      </span>
                    </td>
                    <td className="py-2.5 px-3 font-semibold text-content">
                      {player.fullName}
                    </td>
                    <td className="py-2.5 px-3">
                      <StatusBadge status={player.tier} />
                    </td>
                    <td className="py-2.5 px-3 text-center text-secondary">{player.totalToursPlayed}</td>
                    <td className="py-2.5 px-3 text-center text-success font-bold">{player.toursWon}</td>
                    <td className="py-2.5 px-3 text-right font-bold text-warning text-sm">
                      {pointsText(player.balance)} PTS
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-[var(--section-gap)]">
        <Card>
          <CardHeader><CardTitle>Thống kê giải đấu trong kỳ</CardTitle></CardHeader>
          <CardContent className="h-48">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={[
                { label: 'Đang hoạt động', count: stats.tournamentStatistics.activeSessions },
                { label: 'Hoàn thành', count: stats.tournamentStatistics.completedSessions },
                { label: 'Đã hủy', count: stats.tournamentStatistics.cancelledSessions },
              ]}>
                <XAxis dataKey="label" stroke="var(--color-muted)" fontSize={11} />
                <YAxis stroke="var(--color-muted)" allowDecimals={false} fontSize={11} />
                <Tooltip formatter={value => [value, 'Số giải']} contentStyle={{ backgroundColor: 'var(--color-card)' }} />
                <Bar dataKey="count" fill="var(--chart-gold)" />
              </BarChart>
            </ResponsiveContainer>
          </CardContent>
        </Card>
        <Card>
          <CardHeader><CardTitle>Hội viên mới trong kỳ</CardTitle></CardHeader>
          <CardContent className="h-48">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={stats.memberGrowth}>
                <XAxis dataKey="bucketDate" tickFormatter={date => String(date).slice(5)} stroke="var(--color-muted)" fontSize={11} />
                <YAxis stroke="var(--color-muted)" allowDecimals={false} fontSize={11} />
                <Tooltip formatter={value => [value, 'Hội viên mới']} contentStyle={{ backgroundColor: 'var(--color-card)' }} />
                <Bar dataKey="newMembers" fill="var(--chart-green)" />
              </BarChart>
            </ResponsiveContainer>
          </CardContent>
        </Card>
      </div>

      {receiptId && canOpenReceipt && <>
        <ReportStatus query={receipt} />
        <ReceiptModal isOpen={receipt.isSuccess} onClose={() => setReceiptId('')}
          order={receipt.isSuccess ? receiptData(receipt.data) : null} />
      </>}
      </>}
    </div>
  );
};

