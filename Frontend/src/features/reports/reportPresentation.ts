export const clubTimezone = 'Asia/Ho_Chi_Minh';
export interface DateRange { fromDate: string; toDate: string }
export const rangePresets = [
  ['7DAYS', '7 ngày'], ['30DAYS', '30 ngày'], ['TODAY', 'Hôm nay'],
  ['THIS_WEEK', 'Tuần này'], ['THIS_MONTH', 'Tháng này'], ['CUSTOM', 'Tùy chọn'],
] as const;
export type RangePreset = typeof rangePresets[number][0];

const businessDay = new Intl.DateTimeFormat('sv-SE', {
  timeZone: clubTimezone, year: 'numeric', month: '2-digit', day: '2-digit',
});
const businessTime = new Intl.DateTimeFormat('vi-VN', {
  timeZone: clubTimezone, dateStyle: 'short', timeStyle: 'short',
});
const percent = new Intl.NumberFormat('vi-VN', { maximumFractionDigits: 2 });
const averageMoney = new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND', maximumFractionDigits: 2 });
const dayMs = 86_400_000;

export function clubDateTime(value: string | null) {
  return value ? businessTime.format(new Date(value)) : '—';
}

export function presetDates(preset: Exclude<RangePreset, 'CUSTOM'>, now = new Date()): DateRange {
  const toDate = businessDay.format(now);
  // UTC arithmetic is only used for calendar dates after selecting today's date in Vietnam.
  const end = new Date(toDate + 'T00:00:00Z');
  const back = { '7DAYS': 6, '30DAYS': 29, TODAY: 0, THIS_WEEK: (end.getUTCDay() + 6) % 7, THIS_MONTH: end.getUTCDate() - 1 };
  const start = new Date(end.valueOf() - back[preset] * dayMs);
  const fromDate = start.toISOString().slice(0, 10);
  return { fromDate, toDate };
}

export function dateError({ fromDate, toDate }: DateRange) {
  const parse = (value: string) => {
    if (!/^[0-9]{4}-[0-9]{2}-[0-9]{2}$/.test(value) || value.startsWith('0000')) return NaN;
    const date = new Date(value + 'T00:00:00Z');
    return Number.isFinite(date.valueOf()) && date.toISOString().startsWith(value) ? date.valueOf() : NaN;
  };
  const from = parse(fromDate);
  const to = parse(toDate);
  if (!Number.isFinite(from) || !Number.isFinite(to)) return 'Chọn ngày bắt đầu và ngày kết thúc hợp lệ.';
  if (from > to) return 'Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.';
  if (to - from >= 366 * dayMs) return 'Khoảng ngày tối đa là 366 ngày.';
  return '';
}

export function comparisonText(comparison?: { comparisonStatus: string; changePercent: number | null }) {
  if (!comparison) return undefined;
  if (comparison.comparisonStatus === 'NEW_ACTIVITY') return 'Phát sinh mới';
  if (['NO_CHANGE', 'FLAT'].includes(comparison.comparisonStatus)) return 'Không thay đổi';
  const value = comparison.changePercent;
  if (value === null || !Number.isFinite(value)) return undefined;
  return (value > 0 ? '+' : '') + percent.format(value) + '%';
}

export function paymentLabel(method: string) {
  return { CASH: 'Tiền mặt', BANK_TRANSFER: 'VietQR' }[method] ?? method;
}
export function paymentColor(method: string) {
  return method === 'CASH' ? 'var(--chart-green)' : 'var(--chart-gold)';
}
export function percentText(value: number) {
  return percent.format(value) + '%';
}

export function formatOrderAverage(value: number) {
  return averageMoney.format(value);
}

export function csvFilename(disposition: string | null, fallback: string) {
  const match = disposition?.match(/(?:^|;)\s*filename\s*=\s*(?:"([^"]*)"|([^;]+))/i);
  const candidate = (match?.[1] ?? match?.[2])?.trim();
  return candidate && /^[A-Za-z0-9][A-Za-z0-9._-]{0,119}\.csv$/i.test(candidate) ? candidate : fallback;
}

export const reportTabs = [
  ['revenue', 'Doanh thu'], ['payments', 'Thanh toán'], ['shifts', 'Ca làm việc'],
  ['products', 'Sản phẩm'], ['inventory', 'Tồn kho'], ['club', 'Câu lạc bộ'],
] as const;
export type ReportTab = typeof reportTabs[number][0];
