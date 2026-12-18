import { useState } from 'react';
import type { ReactNode } from 'react';
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { useDebounce, type Page } from '../../api/core';
import { useReport, type Filters } from '../../api/reports';
import { Card, CardContent, CardHeader, CardTitle } from '../../components/ui/Card';
import { formatNumber, formatVND } from '../../utils/formatters';
import { pointsText } from '../../api/tournaments';
import { ReportExport } from './ReportExport';
import { ReportStatus } from './ReportStatus';
import { ReportTable } from './ReportTable';
import { clubDateTime, paymentLabel, percentText, type ReportTab } from './reportPresentation';

type SectionProps = { dates: Filters };
type Choice = readonly [string, string];

const fieldStyle = 'bg-field border border-line-strong rounded-lg px-2.5 py-1.5 min-h-[var(--button-height)] text-xs text-content';
const stockOptions = [
  ['LOW_STOCK', 'Sắp hết hàng'], ['OUT_OF_STOCK', 'Hết hàng'],
  ['IN_STOCK', 'Còn hàng'], ['UNTRACKED', 'Không theo dõi'],
] as const;
const operations = [['RECEIPT', 'Nhập kho'], ['POS_SALE', 'Bán qua POS'], ['ADJUSTMENT', 'Điều chỉnh']] as const;
const tiers = [['BRONZE', 'Bronze'], ['SILVER', 'Silver'], ['GOLD', 'Gold'], ['PLATINUM', 'Platinum'], ['DIAMOND', 'Diamond']] as const;
const validThreshold = (value: string) => !value || (/^[0-9]+$/.test(value) && Number(value) <= 10_000 && Number(value) > 0);
const pts = (value: number) => pointsText(value) + ' PTS';
const money = (value: number | null) => value === null ? '—' : formatVND(value);

function ChoiceField({ label, value, onChange, options, all }: {
  label: string; value: string; onChange: (value: string) => void; options: readonly Choice[]; all?: boolean;
}) {
  return <label className="flex flex-col gap-1 text-xs text-muted">{label}
    <select aria-label={label} className={fieldStyle} value={value} onChange={event => onChange(event.target.value)}>
      {all && <option value="">Tất cả</option>}
      {options.map(([key, text]) => <option key={key} value={key}>{text}</option>)}
    </select>
  </label>;
}

function TextField({ label, value, onChange, numeric }: {
  label: string; value: string; onChange: (value: string) => void; numeric?: boolean;
}) {
  return <label className="flex flex-col gap-1 text-xs text-muted">{label}
    <input className={fieldStyle} value={value} onChange={event => onChange(event.target.value)}
      inputMode={numeric ? 'numeric' : undefined} maxLength={numeric ? 7 : 100} />
  </label>;
}

function Metrics({ entries }: { entries: Array<[string, ReactNode]> }) {
  return <dl className="flex flex-wrap gap-x-6 gap-y-2 text-xs text-muted">
    {entries.map(([label, value]) => <div key={label}><dt>{label}</dt><dd className="font-semibold text-content">{value}</dd></div>)}
  </dl>;
}

function paging(result: Page<unknown> | undefined, onPage: (page: number) => void) {
  if (!result) return undefined;
  return { page: result.page, size: result.size, totalElements: result.totalElements, onPage };
}

function Payments({ dates }: SectionProps) {
  const [shiftId, setShiftId] = useState('');
  const payments = useReport('/reports/payments', { ...dates, shiftId });
  const shifts = useReport('/reports/shifts', { ...dates, size: '100' });
  const summary = payments.data;
  return <ReportTable title="Thanh toán trong kỳ" query={payments}
    note="Các khoản chờ xác nhận được trình bày riêng."
    controls={<>
      <ChoiceField label="Ca thanh toán" value={shiftId} onChange={setShiftId} all
        options={shifts.data?.shifts.items.map(row => [row.shiftId, row.shiftCode + ' · ' + row.templateName]) ?? []} />
      <ReportStatus query={shifts} />
      {summary && <Metrics entries={[
        ['Đã xác nhận', summary.confirmedTransactionCount], ['Tổng tiền xác nhận', formatVND(summary.confirmedTotalAmount)],
        ['Đang chờ', summary.pendingPayments.count], ['Số tiền đang chờ', formatVND(summary.pendingPayments.totalAmount)],
      ]} />}
    </>}
    headers={['Phương thức', 'Số giao dịch đã xác nhận', 'Doanh thu', 'Tỷ trọng']}
    rows={summary?.byMethod.map(row => ({ key: row.method, cells: [
      paymentLabel(row.method), row.orderCount, formatVND(row.netRevenue), percentText(row.sharePercent),
    ] }))} />;
}

function Shifts({ dates }: SectionProps) {
  const [status, setStatus] = useState('');
  const [q, search] = useState('');
  const [page, setPage] = useState(0);
  const filters = { ...dates, status, q: useDebounce(q) };
  const report = useReport('/reports/shifts', { ...filters, page: String(page) });
  const data = report.data;
  return <ReportTable title="Báo cáo ca làm việc" query={report}
    note="Ca đang mở hiển thị số tạm tính. Ca đã đóng hiển thị kết quả đối soát."
    controls={<>
      <div className="flex flex-wrap items-end gap-3">
        <ChoiceField label="Trạng thái ca" value={status} onChange={value => { setStatus(value); setPage(0); }}
          options={ [['OPEN', 'Đang mở'], ['CLOSED', 'Đã đóng']] } all />
        <TextField label="Tìm ca hoặc thu ngân" value={q} onChange={value => { search(value); setPage(0); }} />
        <ReportExport path="/reports/shifts/export" label="Xuất CSV ca" filters={filters} disabled={!data || q.trim() !== filters.q} />
      </div>
      {data && <Metrics entries={[
        ['Tổng ca', data.summary.shiftCount], ['Ca đang mở', data.summary.openShiftCount], ['Ca đã đóng', data.summary.closedShiftCount],
        ['Doanh thu ca', formatVND(data.summary.totalRevenue)], ['Đơn đã thanh toán', data.summary.totalPaidOrderCount],
      ]} />}
    </>}
    headers={['Ca / Ngày nghiệp vụ', 'Thu ngân', 'Đối soát', 'Đầu ca', 'Tiền mặt', 'Chuyển khoản', 'Két kỳ vọng', 'Tiền đếm', 'Chênh lệch', 'Đơn đã trả', 'Đơn chờ']}
    rows={data?.shifts.items.map(row => ({ key: row.shiftId, cells: [
      row.shiftCode + ' · ' + row.businessDate, row.cashierName, row.reconciled ? 'Đã chốt' : 'Tạm tính',
      formatVND(row.openingCash), formatVND(row.cashRevenue), formatVND(row.bankTransferRevenue),
      formatVND(row.expectedCash), money(row.countedCash), money(row.cashDifference), row.paidOrderCount, row.pendingOrderCount,
    ] }))}
    paging={paging(data?.shifts, setPage)} />;
}

function Products({ dates }: SectionProps) {
  const [category, setCategory] = useState('');
  const [q, search] = useState('');
  const [page, setPage] = useState(0);
  const [sortBy, setSortBy] = useState('revenue');
  const filters = { ...dates, category, q: useDebounce(q) };
  const list = useReport('/reports/products', {
    ...filters, page: String(page), sort: sortBy === 'quantity' ? 'quantitySold,desc' : 'netRevenue,desc',
  });
  const top = useReport('/reports/products/top-selling', { ...dates, category, sortBy, limit: '6' }, !filters.q);
  const categoryReport = useReport('/reports/revenue/by-category', dates);
  const data = list.data;

  return <>
    <ReportTable title="Doanh số sản phẩm" query={list}
      note="Tên, số lượng và doanh thu lấy từ dòng hàng đã bán. Danh mục lấy theo danh mục hiện hành."
      controls={<>
        <div className="flex flex-wrap items-end gap-3">
          <ChoiceField label="Danh mục bán hàng" value={category} onChange={value => { setCategory(value); setPage(0); }} all
            options={categoryReport.data?.categories.map(row => [row.categoryCode, row.categoryName]) ?? []} />
          <TextField label="Tìm món hoặc mã sản phẩm" value={q} onChange={value => { search(value); setPage(0); }} />
          <ChoiceField label="Xếp hạng theo" value={sortBy} onChange={value => { setSortBy(value); setPage(0); }}
            options={ [['revenue', 'Doanh thu'], ['quantity', 'Số lượng']] } />
          <ReportExport path="/reports/products/export" label="Xuất CSV sản phẩm" filters={filters} disabled={!data || q.trim() !== filters.q} />
        </div>
        <ReportStatus query={categoryReport} />
        {data && <Metrics entries={[
          ['Số lượng đã bán', data.totalQuantitySold], ['Doanh thu sản phẩm', formatVND(data.totalNetRevenue)],
        ]} />}
      </>}
      headers={['Hạng', 'Sản phẩm', 'Danh mục', 'Đã bán', 'Doanh số trước giảm', 'Giảm giá phân bổ', 'Doanh thu']}
      rows={data?.products.items.map(row => ({ key: row.productId, cells: [
        row.rank, row.productName, row.categoryName, row.quantitySold, formatVND(row.grossSales),
        formatVND(row.discountAllocated), formatVND(row.netRevenue),
      ] }))}
      paging={paging(data?.products, setPage)} />
    {!filters.q && <Card>
      <CardHeader><CardTitle>Xếp hạng sản phẩm bán chạy</CardTitle></CardHeader>
      <CardContent className="h-64">
        <ReportStatus query={top} />
        {top.data?.length === 0 && <p className="text-xs text-muted">Chưa có sản phẩm được bán trong kỳ.</p>}
        {!!top.data?.length && <ResponsiveContainer width="100%" height="100%">
          <BarChart data={top.data} layout="vertical">
            <CartesianGrid strokeDasharray="3 3" stroke="var(--color-border)" />
            <XAxis type="number" stroke="var(--color-muted)" tickFormatter={formatNumber} fontSize={11} />
            <YAxis type="category" dataKey="productName" width={125} stroke="var(--color-muted)" fontSize={11} />
            <Tooltip formatter={value => value == null ? '' : sortBy === 'quantity' ? formatNumber(Number(value)) : formatVND(Number(value))}
              contentStyle={{ background: 'var(--color-card)', borderColor: 'var(--color-border)' }} />
            <Bar dataKey={sortBy === 'quantity' ? 'quantitySold' : 'netRevenue'} fill="var(--chart-green)" />
          </BarChart>
        </ResponsiveContainer>}
      </CardContent>
    </Card>}
  </>;
}

function Inventory({ dates }: SectionProps) {
  const [stockStatus, setStockStatus] = useState('');
  const [category, setCategory] = useState('');
  const [lowStockThreshold, setThreshold] = useState('');
  const [q, search] = useState('');
  const [page, setPage] = useState(0);
  const [movement, setMovement] = useState({ productId: '', operation: '', q: '', page: 0 });
  const filters = { ...dates, category, stockStatus, lowStockThreshold, q: useDebounce(q) };
  const stock = useReport('/reports/inventory', { ...filters, page: String(page) }, validThreshold(lowStockThreshold));
  // Use the inventory data so REPORT_VIEW alone can filter categories with stock.
  const categoryOptions = [...new Map(stock.data?.items.items.map(row => [row.categoryCode, row.categoryName])).entries()];
  const selectedMovementQuery = useDebounce(movement.q);
  const movements = useReport('/reports/inventory/movements', {
    ...dates, productId: movement.productId, operation: movement.operation, q: selectedMovementQuery, page: String(movement.page),
  });
  const data = stock.data;
  return <>
    <ReportTable title="Tồn kho hiện tại và biến động trong kỳ" query={stock}
      note="Tồn hiện tại được đọc tại thời điểm truy vấn. Nhập, bán và điều chỉnh tính trong kỳ đã chọn."
      controls={<>
        <div className="flex flex-wrap items-end gap-3">
          <ChoiceField label="Trạng thái tồn" value={stockStatus} onChange={value => { setStockStatus(value); setPage(0); }} options={stockOptions} all />
          <TextField label="Mã danh mục kho" value={category} onChange={value => { setCategory(value); setPage(0); }} />
          <TextField label="Tìm sản phẩm trong kho" value={q} onChange={value => { search(value); setPage(0); }} />
          <TextField label="Ngưỡng sắp hết" value={lowStockThreshold} numeric onChange={value => { setThreshold(value); setPage(0); }} />
          <ReportExport path="/reports/inventory/export" label="Xuất CSV tồn kho" filters={filters} disabled={!data || q.trim() !== filters.q} />
        </div>
        {!validThreshold(lowStockThreshold) && <p role="alert" className="text-xs text-danger">Ngưỡng phải là số nguyên từ 1 đến 10.000.</p>}
        {!!categoryOptions.length && <p className="text-xs text-muted">Danh mục trong trang: {categoryOptions.map(([code, name]) => code + ' · ' + name).join(', ')}</p>}
        {data && <Metrics entries={[
          ['Đang theo dõi', data.summary.trackedProducts], ['Không theo dõi', data.summary.untrackedProducts],
          ['Sắp hết (≤ ' + data.summary.lowStockThreshold + ')', data.summary.lowStockCount], ['Hết hàng', data.summary.outOfStockCount],
          ['Nhập trong kỳ', data.summary.periodReceivedTotal], ['Bán qua POS', data.summary.periodPosSalesTotal],
          ['Điều chỉnh ròng', data.summary.periodAdjustmentNet],
        ]} />}
      </>}
      headers={['Sản phẩm', 'Danh mục', 'Tồn hiện tại', 'Trạng thái', 'Nhập', 'Bán qua POS', 'Điều chỉnh']}
      rows={data?.items.items.map(row => ({ key: row.productId, cells: [
        <button key="product" type="button" className="text-success hover:underline" onClick={() => setMovement(value => ({ ...value, productId: row.productId, page: 0 }))}>
          {row.productName} · {row.productCode}
        </button>,
        row.categoryName, row.currentStock, stockOptions.find(([code]) => code === row.stockStatus)?.[1] ?? row.stockStatus,
        row.periodReceived, row.periodPosSales, row.periodAdjustments,
      ] }))}
      paging={paging(data?.items, setPage)} />
    <ReportTable title="Lịch sử biến động kho" query={movements}
      controls={<div className="flex flex-wrap items-end gap-3">
        <ChoiceField label="Loại biến động" value={movement.operation}
          onChange={operation => setMovement(value => ({ ...value, operation, page: 0 }))} options={operations} all />
        <TextField label="Tìm biến động kho" value={movement.q} onChange={q => setMovement(value => ({ ...value, q, page: 0 }))} />
        {movement.productId && <button type="button" className="text-xs text-success underline"
          onClick={() => setMovement(value => ({ ...value, productId: '', page: 0 }))}>Bỏ lọc theo sản phẩm</button>}
      </div>}
      headers={['Thời gian', 'Sản phẩm', 'Loại', 'Thay đổi', 'Trước', 'Sau', 'Lý do']}
      rows={movements.data?.items.map(row => ({ key: row.id, cells: [
        clubDateTime(row.createdAt), row.productName, operations.find(([code]) => code === row.operation)?.[1] ?? row.operation,
        row.quantityDelta, row.beforeStock, row.afterStock, row.reason,
      ] }))}
      paging={paging(movements.data, page => setMovement(value => ({ ...value, page })))} />
  </>;
}

function Club({ dates }: SectionProps) {
  const [section, setSection] = useState('tournaments');
  return <>
    <ChoiceField label="Hoạt động câu lạc bộ" value={section} onChange={setSection}
      options={ [['tournaments', 'Giải đấu'], ['participants', 'Người tham gia'], ['players', 'Hội viên'], ['points', 'Điểm hội viên']] } />
    {section === 'tournaments' && <Tournaments dates={dates} />}
    {section === 'participants' && <Participants dates={dates} />}
    {section === 'players' && <Players dates={dates} />}
    {section === 'points' && <Points dates={dates} />}
  </>;
}

function Tournaments({ dates }: SectionProps) {
  const [page, setPage] = useState(0);
  const report = useReport('/reports/tournaments', { ...dates, page: String(page) });
  const data = report.data;
  const total = data?.summary;
  return <ReportTable title="Thống kê giải đấu" query={report}
    note="Lượt người chơi duy nhất được cộng theo từng phiên. Lịch sử reset có bộ đếm riêng."
    controls={total && <Metrics entries={[
      ['Tổng giải', total.totalSessions], ['Hoàn thành', total.completedSessions], ['Đang hoạt động', total.activeSessions],
      ['Đã hủy', total.cancelledSessions], ['Lịch sử reset', total.resetHistorySessions], ['Tổng lượt vào', total.totalEntries],
      ['Lượt người chơi duy nhất', total.uniquePlayerEntries], ['Re-entry', total.reEntryCount],
      ['Thưởng đã duyệt', pts(total.totalApprovedPoints)],
    ]} />}
    headers={['Giải đấu', 'Tạo lúc', 'Trạng thái', 'Lượt vào', 'Người chơi duy nhất', 'Re-entry', 'Điểm thưởng đã duyệt']}
    rows={data?.sessions.items.map(row => ({ key: row.sessionId, cells: [
      row.name, clubDateTime(row.createdAt), row.status, row.entries, row.uniquePlayers, row.reEntries, pts(row.approvedRewardPoints),
    ] }))}
    paging={paging(data?.sessions, setPage)} />;
}

function Participants({ dates }: SectionProps) {
  const [q, search] = useState('');
  const [page, setPage] = useState(0);
  const report = useReport('/reports/tournaments/participants', { ...dates, page: String(page), q: useDebounce(q) });
  return <ReportTable title="Thống kê người tham gia" query={report}
    controls={<TextField label="Tìm người tham gia" value={q} onChange={value => { search(value); setPage(0); }} />}
    headers={['Mã hội viên', 'Hội viên', 'Số giải', 'Tổng lượt vào', 'Buy-in', 'Re-entry', 'Thắng', 'Điểm đã duyệt']}
    rows={report.data?.items.map(row => ({ key: row.playerId, cells: [
      row.memberCode, row.fullName, row.tournamentsPlayed, row.totalEntries, row.buyIns, row.reEntries,
      row.wins, pts(row.totalApprovedRewardPoints),
    ] }))}
    paging={paging(report.data, setPage)} />;
}

function Players({ dates }: SectionProps) {
  const [q, search] = useState('');
  const [tier, setTier] = useState('');
  const [page, setPage] = useState(0);
  const report = useReport('/reports/players', { ...dates, tier, page: String(page), q: useDebounce(q) });
  const data = report.data;
  return <ReportTable title="Thống kê hội viên" query={report}
    controls={<>
      <div className="flex flex-wrap items-end gap-3">
        <TextField label="Tìm hội viên báo cáo" value={q} onChange={value => { search(value); setPage(0); }} />
        <ChoiceField label="Hạng hội viên" value={tier} onChange={value => { setTier(value); setPage(0); }} options={tiers} all />
      </div>
      {data && <Metrics entries={[
        ['Tổng hội viên', data.totalMembers], ['Đang hoạt động', data.activeMembers], ['Ngừng hoạt động', data.inactiveMembers],
        ['Mới trong kỳ', data.newMembersInPeriod], ['Tham gia giải trong kỳ', data.participatedMembersInPeriod],
        ...data.tierBreakdown.map((row): [string, number] => [row.tier, row.memberCount]),
      ]} />}
    </>}
    headers={['Mã hội viên', 'Hội viên', 'Hạng', 'Số dư', 'Số giải', 'Lượt vào', 'Thắng']}
    rows={data?.members.items.map(row => ({ key: row.playerId, cells: [
      row.memberCode, row.fullName, row.tier, pts(row.balance), row.tournamentsPlayed, row.totalEntries, row.wins,
    ] }))}
    paging={paging(data?.members, setPage)} />;
}

function Points({ dates }: SectionProps) {
  const [page, setPage] = useState(0);
  const report = useReport('/reports/points', { ...dates, page: String(page) });
  const data = report.data;
  const total = data?.summary;
  return <ReportTable title="Thống kê điểm hội viên" query={report}
    controls={total && <Metrics entries={[
      ['Điểm cộng', pts(total.totalCredited)], ['Điểm trừ', pts(total.totalDeducted)], ['Ròng', pts(total.netChange)],
      ['Đã duyệt', total.approvedRequestCount], ['Đang chờ', total.pendingRequestCount], ['Từ chối', total.rejectedRequestCount],
      ['Số dư hội viên hiện tại', pts(total.currentTotalPlayerBalances)], ['Chênh lệch sổ điểm', pts(total.ledgerReconciliationDiff)],
    ]} />}
    headers={['Thời gian', 'Yêu cầu', 'Hội viên', 'Lý do', 'Điểm', 'Số dư sau']}
    rows={data?.transactions.items.map(row => ({ key: row.requestItemId, cells: [
      clubDateTime(row.createdAt), row.requestCode, row.fullName, row.reason, pts(row.amount), pts(row.balanceAfter),
    ] }))}
    paging={paging(data?.transactions, setPage)} />;
}

const sections = { payments: Payments, shifts: Shifts, products: Products, inventory: Inventory, club: Club };
export function ReportDetails({ tab, dates }: SectionProps & { tab: Exclude<ReportTab, 'revenue'> }) {
  const Section = sections[tab];
  return <Section dates={dates} />;
}
