import React, { useState } from 'react';
import { useReport, type Filters } from '../../api/reports';
import { ReportStatus } from './ReportStatus';
import { ReportTable } from './ReportTable';
import { ReportExport } from './ReportExport';
import { ReportDetails } from './ReportDetails';
import { formatVND, formatNumber } from '../../utils/formatters';
import { comparisonText, dateError, formatOrderAverage, paymentColor, paymentLabel, percentText, presetDates, rangePresets, reportTabs, type RangePreset, type ReportTab } from './reportPresentation';
import { Card, CardHeader, CardTitle, CardContent } from '../../components/ui/Card';
import { Button } from '../../components/ui/Button';
import { StatsCard } from '../../components/ui/StatsCard';
import {
  BarChart3,
  DollarSign,
  TrendingUp,
  CreditCard,
  ShoppingBag,
  RotateCcw,
} from 'lucide-react';
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  PieChart,
  Pie,
  Cell,
  XAxis,
  YAxis,
  Tooltip,
  Legend,
  CartesianGrid,
} from 'recharts';

const field = 'bg-field border border-line-strong rounded-lg px-2.5 py-1.5 min-h-[var(--button-height)] text-xs text-content';

export const RevenueReportPage: React.FC = () => {
  const [preset, setPreset] = useState<RangePreset>('7DAYS');
  const [custom, setCustom] = useState(() => presetDates('7DAYS'));
  const [tab, setTab] = useState<ReportTab>('revenue');
  const [groupBy, setGroupBy] = useState('DAY');
  const [paymentMethod, setPaymentMethod] = useState('');
  const range = preset === 'CUSTOM' ? custom : presetDates(preset);
  const validation = dateError(range);
  const dates = { ...range };

  return (
    <div className="space-y-[var(--section-gap)] max-w-7xl mx-auto">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-[var(--component-gap)]">
        <div>
          <h1 className="page-title text-2xl font-semibold text-content flex flex-wrap items-center gap-2">
            Báo Cáo Doanh Thu & Phân Tích Dịch Vụ
          </h1>
          <p className="text-xs sm:text-sm text-muted">Thống kê doanh số bán hàng Cafe, theo ca và phương thức thanh toán</p>
        </div>
        <div role="group" aria-label="Khoảng ngày báo cáo" className="bg-field border border-line-strong rounded-xl p-1 flex flex-wrap text-xs">
          {rangePresets.map(([id, label]) => (
            <button key={id} type="button" aria-pressed={preset === id} onClick={() => setPreset(id)}
              className={'px-3 py-1.5 rounded-lg font-medium transition-all min-h-[var(--button-height)] ' +
                (preset === id ? 'bg-emerald-700 text-white' : 'text-muted hover:text-content')}>{label}</button>
          ))}
        </div>
      </div>
      <div className="flex flex-wrap items-end gap-3 text-xs text-muted">
        {preset === 'CUSTOM' && <>
          <label className="flex flex-col gap-1">Từ ngày<input className={field} type="date" value={custom.fromDate}
            onChange={event => setCustom(value => ({ ...value, fromDate: event.target.value }))} /></label>
          <label className="flex flex-col gap-1">Đến ngày<input className={field} type="date" value={custom.toDate}
            onChange={event => setCustom(value => ({ ...value, toDate: event.target.value }))} /></label>
        </>}
        <span>{range.fromDate} → {range.toDate} · Giờ Việt Nam</span>
      </div>
      <nav aria-label="Nhóm báo cáo" className="flex flex-wrap gap-2">
        {reportTabs.map(([id, label]) => <Button key={id} size="sm" variant={id === tab ? 'emerald' : 'secondary'}
          aria-pressed={id === tab} onClick={() => setTab(id)}>{label}</Button>)}
      </nav>
      {validation ? <p role="alert" className="text-sm text-danger">{validation}</p> :
        tab === 'revenue' ? <RevenueOverview key={range.fromDate + range.toDate} dates={dates}
          groupBy={groupBy} setGroupBy={setGroupBy} paymentMethod={paymentMethod} setPaymentMethod={setPaymentMethod} /> :
          <ReportDetails key={tab + range.fromDate + range.toDate} tab={tab} dates={dates} />}
    </div>
  );
};

function RevenueOverview({ dates, groupBy, setGroupBy, paymentMethod, setPaymentMethod }: {
  dates: Filters; groupBy: string; setGroupBy: (value: string) => void;
  paymentMethod: string; setPaymentMethod: (value: string) => void;
}) {
  const [shiftId, setShiftId] = useState('');
  const scoped = { ...dates, shiftId };
  const filters = { ...scoped, paymentMethod };
  const summary = useReport('/reports/revenue', filters);
  const trend = useReport('/reports/revenue/trend', { ...filters, groupBy });
  const methods = useReport('/reports/revenue/by-payment-method', scoped, !paymentMethod);
  const categories = useReport('/reports/revenue/by-category', filters);
  const shifts = useReport('/reports/shifts', { ...dates, size: '100' });
  const compareAll = !paymentMethod && !shiftId;
  const topProducts = useReport('/reports/products/top-selling', { ...dates, limit: '6' }, compareAll);
  const stats = summary.data;
  const money = (value: number | undefined) => value === undefined ? '—' : formatVND(value);
  const paymentBreakdownData = methods.data?.byMethod.map(row => ({
    name: paymentLabel(row.method), value: row.netRevenue, color: paymentColor(row.method),
  })) ?? (stats && paymentMethod ? [{
    name: paymentLabel(paymentMethod), value: stats.netRevenue, color: paymentColor(paymentMethod),
  }] : []);
  const shiftRevenueData = shifts.data?.shifts.items.slice(0, 8).map(shift => ({
    shiftName: shift.shiftCode, revenue: shift.totalRevenue,
  })) ?? [];

  return (
    <>
      <div className="flex flex-wrap items-end gap-3 text-xs text-muted">
        <label className="flex flex-col gap-1">Nhóm theo<select aria-label="Nhóm theo" className={field} value={groupBy} onChange={event => setGroupBy(event.target.value)}>
          <option value="DAY">Ngày</option><option value="WEEK">Tuần</option><option value="MONTH">Tháng</option>
        </select></label>
        <label className="flex flex-col gap-1">Phương thức thanh toán<select aria-label="Phương thức thanh toán" className={field} value={paymentMethod} onChange={event => setPaymentMethod(event.target.value)}>
          <option value="">Tất cả</option><option value="CASH">Tiền mặt</option><option value="BANK_TRANSFER">VietQR</option>
        </select></label>
        <label className="flex max-w-full min-w-0 flex-col gap-1">Lọc theo ca<select aria-label="Lọc theo ca" className={field} value={shiftId} onChange={event => setShiftId(event.target.value)}>
          <option value="">Tất cả</option>
          {shifts.data?.shifts.items.map(shift => <option key={shift.shiftId} value={shift.shiftId}>
            {shift.shiftCode} · {shift.templateName}
          </option>)}
        </select></label>
        <ReportExport path="/reports/revenue/export" filters={filters} label="Xuất File CSV" disabled={!stats} />
      </div>
      <ReportStatus query={summary} />
      {!compareAll && <ReportStatus query={shifts} />}
      {/* KPI Stats Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-[var(--component-gap)]">
        <StatsCard
          title="Tổng Doanh Thu Hợp Lệ"
          value={money(stats?.netRevenue)}
          subValue={comparisonText(stats?.comparison)}
          icon={<DollarSign className="w-5 h-5 text-success" />}
          iconBgColor="bg-emerald-500/10 text-success"
          glow="green"
        />

        <StatsCard
          title="Doanh Thu Tiền Mặt"
          value={money(stats?.cashRevenue)}
          icon={<DollarSign className="w-5 h-5 text-success" />}
          iconBgColor="bg-emerald-500/10 text-success"
        />

        <StatsCard
          title="Doanh Thu Chuyển Khoản"
          value={money(stats?.bankRevenue)}
          icon={<CreditCard className="w-5 h-5 text-warning" />}
          iconBgColor="bg-amber-500/10 text-warning"
          glow="gold"
        />

        <StatsCard
          title="Hóa Đơn Đã Hủy"
          value={stats?.cancelledOrderCount ?? "—"}
          subValue={money(stats?.cancelledAmount)}
          icon={<RotateCcw className="w-5 h-5 text-danger" />}
          iconBgColor="bg-rose-500/10 text-danger"
        />
      </div>

      {stats && <div className="flex flex-wrap gap-x-5 gap-y-2 text-xs text-muted">
        <span>Doanh số trước giảm <strong className="text-content">{formatVND(stats.grossSales)}</strong></span>
        <span>Giảm giá <strong className="text-content">{formatVND(stats.discountAmount)}</strong></span>
        <span>Đơn đã thanh toán <strong className="text-content">{formatNumber(stats.paidOrderCount)}</strong></span>
        <span>Trung bình mỗi đơn <strong className="text-content">{formatOrderAverage(stats.averageOrderValue)}</strong></span>
      </div>}
      {/* Charts Grid */}
      <div className="grid grid-cols-1 xl:grid-cols-3 gap-5">
        {/* Left 2 Cols: Revenue Trend Chart */}
        <Card className="xl:col-span-2">
          <CardHeader>
            <CardTitle>
              <TrendingUp className="w-4 h-4 text-success" />
              Biểu Đồ Doanh Thu & Phân Bổ Tiền Mặt / VietQR
            </CardTitle>
            <p className="text-xs text-muted mt-0.5">
              Doanh thu đã xác nhận trong khoảng ngày đã chọn
            </p>
          </CardHeader>
          <CardContent className="h-80">
            <ReportStatus query={trend} />
            {trend.data && <ResponsiveContainer width="100%" height="100%">
              <BarChart data={trend.data.series} margin={{ top: 10, right: 10, left: 0, bottom: 0 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="var(--color-border)" />
                <XAxis dataKey="label" stroke="var(--color-muted)" fontSize={11} />
                <YAxis
                  stroke="var(--color-muted)"
                  fontSize={11}
                  tickFormatter={(v) => `${v / 1000000}M`}
                />
                <Tooltip
                  formatter={(value, name) => value == null ? '' : [
                    formatVND(Number(value)), name === 'cashRevenue' ? 'Tiền mặt' : 'VietQR',
                  ]}
                  contentStyle={{ backgroundColor: 'var(--color-card)', color: 'var(--color-foreground)', border: '1px solid var(--color-border)', borderRadius: '8px', fontSize: '12px' }}
                />
                <Legend
                  formatter={(val) => (val === 'cashRevenue' ? 'Tiền mặt' : 'VietQR (Chuyển khoản)')}
                />
                <Bar dataKey="cashRevenue" stackId="a" fill="var(--chart-green)" radius={[0, 0, 4, 4]} />
                <Bar dataKey="bankRevenue" stackId="a" fill="var(--chart-gold)" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>}
          </CardContent>
        </Card>

        {/* Right 1 Col: Payment Breakdown */}
        <Card>
          <CardHeader>
            <CardTitle>Cơ Cấu Phương Thức Thanh Toán</CardTitle>
            <p className="text-xs text-muted mt-0.5">Tỷ lệ thanh toán không tiền mặt vs tiền mặt</p>
          </CardHeader>
          <CardContent className="flex flex-col items-center justify-center h-80">
                  {!paymentMethod && <ReportStatus query={methods} />}
            {paymentBreakdownData.some(row => row.value > 0) ?
            <ResponsiveContainer width="100%" height={200}>
              <PieChart>
                <Pie
                  data={paymentBreakdownData}
                  cx="50%"
                  cy="50%"
                  innerRadius={60}
                  outerRadius={85}
                  paddingAngle={5}
                  dataKey="value"
                >
                  {paymentBreakdownData.map(entry => (
                    <Cell key={entry.name} fill={entry.color} />
                  ))}
                </Pie>
                <Tooltip
                  formatter={value => value == null ? '' : [formatVND(Number(value)), 'Doanh thu']}
                  contentStyle={{ backgroundColor: 'var(--color-card)', color: 'var(--color-foreground)', border: '1px solid var(--color-border)', borderRadius: '8px' }}
                />
              </PieChart>
            </ResponsiveContainer> : (methods.data || (stats && paymentMethod)) && <p className="text-xs text-muted">Chưa có thanh toán đã xác nhận.</p>}
            <div className="w-full space-y-2 mt-3 text-xs">
              <div className="flex justify-between items-center bg-surface p-2 rounded-lg border border-line">
                <div className="flex items-center gap-2">
                  <span className="w-3 h-3 rounded-full bg-emerald-500" />
                  <span className="text-secondary">Tiền mặt:</span>
                </div>
                <strong className="text-success">{money(stats?.cashRevenue)}</strong>
              </div>
              <div className="flex justify-between items-center bg-surface p-2 rounded-lg border border-line">
                <div className="flex items-center gap-2">
                  <span className="w-3 h-3 rounded-full bg-amber-500" />
                  <span className="text-secondary">VietQR:</span>
                </div>
                <strong className="text-warning">{money(stats?.bankRevenue)}</strong>
              </div>
            </div>
          </CardContent>
        </Card>
      </div>

      {/* Top-Selling Products & Shifts Breakdown */}
      {compareAll && <div className="grid grid-cols-1 lg:grid-cols-2 gap-[var(--section-gap)]">
        {/* Top Selling Products List */}
        <Card>
          <CardHeader>
            <CardTitle>
              <ShoppingBag className="w-4 h-4 text-success" />
              Top Món Cafe & Snack Bán Chạy Nhất
            </CardTitle>
            <p className="text-xs text-muted mt-0.5">Xếp hạng theo doanh số và số lượng phục vụ</p>
          </CardHeader>
          <CardContent className="p-0">
          <ReportStatus query={topProducts} />
          {topProducts.data?.length === 0 && <p className="text-xs text-muted p-4">Chưa có sản phẩm được bán trong kỳ.</p>}
          <div tabIndex={0} role="region" aria-label="Bảng báo cáo có thể cuộn" className="overflow-x-auto">
              <table className="w-full text-xs text-left">
                <thead className="bg-surface text-muted font-semibold border-b border-line">
                  <tr>
                    <th className="py-2.5 px-4">#</th>
                    <th className="py-2.5 px-4">Tên món</th>
                    <th className="py-2.5 px-4 text-center">Đã bán</th>
                    <th className="py-2.5 px-4 text-right">Doanh số</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-line/60">
                  {topProducts.data?.map(p => (
                    <tr key={p.productId + p.productName} className="hover:bg-raised/30">
                      <td className="py-2.5 px-4 font-bold text-muted w-10">#{p.rank}</td>
                      <td className="py-2.5 px-4 font-semibold text-content">{p.productName}</td>
                      <td className="py-2.5 px-4 text-center text-secondary font-bold">{formatNumber(p.quantitySold)} phần</td>
                      <td className="py-2.5 px-4 text-right font-mono font-bold text-success">{formatVND(p.netRevenue)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </CardContent>
        </Card>

        {/* Revenue by Shift */}
        <Card>
          <CardHeader>
            <CardTitle>
              <BarChart3 className="w-4 h-4 text-warning" />
              Doanh Thu Theo Ca Làm Việc
            </CardTitle>
            <p className="text-xs text-muted mt-0.5">Tối đa 8 ca gần nhất trong kỳ, theo ngày nghiệp vụ của ca</p>
          </CardHeader>
          <CardContent className="h-72">
            <ReportStatus query={shifts} />
            {!shiftRevenueData.length && shifts.data && <p className="text-xs text-muted">Chưa có ca trong kỳ.</p>}
            {shiftRevenueData.length > 0 && <ResponsiveContainer width="100%" height="100%">
              <BarChart data={shiftRevenueData} margin={{ top: 10, right: 10, left: 0, bottom: 0 }}>
                <CartesianGrid strokeDasharray="3 3" stroke="var(--color-border)" />
                <XAxis dataKey="shiftName" stroke="var(--color-muted)" fontSize={11} />
                <YAxis
                  stroke="var(--color-muted)"
                  fontSize={11}
                  tickFormatter={(v) => `${v / 1000000}M`}
                />
                <Tooltip
                  formatter={value => value == null ? '' : [formatVND(Number(value)), 'Doanh thu']}
                  contentStyle={{ backgroundColor: 'var(--color-card)', color: 'var(--color-foreground)', border: '1px solid var(--color-border)', borderRadius: '8px', fontSize: '12px' }}
                />
                <Bar dataKey="revenue" fill="var(--chart-green)" radius={[6, 6, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>}
          </CardContent>
        </Card>
      </div>}
      <ReportTable title="Doanh thu theo danh mục" query={categories}
        headers={['Danh mục hiện tại', 'Số lượng đã bán', 'Doanh số trước giảm', 'Giảm giá phân bổ', 'Doanh thu', 'Tỷ trọng']}
        rows={categories.data?.categories.map(row => ({ key: row.categoryCode, cells: [
          row.categoryName, formatNumber(row.quantitySold), formatVND(row.grossSales),
          formatVND(row.discountAllocated), formatVND(row.netRevenue), percentText(row.sharePercent),
        ] }))}
        note="Phân nhóm theo danh mục hiện tại của sản phẩm." />
      {!!categories.data?.categories.length && <Card>
        <CardHeader><CardTitle>Biểu đồ doanh thu theo danh mục</CardTitle></CardHeader>
        <CardContent className="h-56">
          <ResponsiveContainer width="100%" height="100%">
            <BarChart data={categories.data.categories}>
              <CartesianGrid strokeDasharray="3 3" stroke="var(--color-border)" />
              <XAxis dataKey="categoryName" stroke="var(--color-muted)" fontSize={11} />
              <YAxis stroke="var(--color-muted)" fontSize={11} tickFormatter={formatNumber} />
              <Tooltip formatter={value => value == null ? '' : [formatVND(Number(value)), 'Doanh thu']}
                contentStyle={{ backgroundColor: 'var(--color-card)', borderColor: 'var(--color-border)' }} />
              <Bar dataKey="netRevenue" fill="var(--chart-green)" radius={[4, 4, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </CardContent>
      </Card>}
    </>
  );
}

