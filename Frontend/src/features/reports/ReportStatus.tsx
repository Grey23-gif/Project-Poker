import { ApiError } from '../../api/client';
import { reportError, type ReportQuery } from '../../api/reports';
import { Button } from '../../components/ui/Button';

export function ReportStatus({ query }: { query: ReportQuery }) {
  if (query.error) return <div className="flex flex-wrap items-center gap-3 py-2 text-sm" role="alert">
    <span className="text-danger">{reportError(query.error)}</span>
    {!(query.error instanceof ApiError && query.error.status === 403) &&
      <Button size="sm" variant="secondary" onClick={() => void query.refetch()}>Thử lại</Button>}
  </div>;
  if (query.fetchStatus === 'paused') return <p role="status" className="text-xs text-muted">
    Đang chờ kết nối để tải dữ liệu…
  </p>;
  if (query.isFetching) return <p role="status" className="text-xs text-muted">
    {query.isPending ? 'Đang tải dữ liệu…' : 'Đang cập nhật dữ liệu…'}
  </p>;
  return null;
}
