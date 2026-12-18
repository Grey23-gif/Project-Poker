import { useEffect, useRef, useState } from 'react';
import { Download } from 'lucide-react';
import { apiCsv, ApiError } from '../../api/client';
import { reportError, reportUrl, useReportAccess, type ExportPath, type Filters } from '../../api/reports';
import { Button } from '../../components/ui/Button';
import { syncPermissions, useAuthStore } from '../../stores/authStore';
import { csvFilename } from './reportPresentation';

const filenames: Record<ExportPath, string> = {
  '/reports/revenue/export': 'revenue.csv',
  '/reports/shifts/export': 'shifts.csv',
  '/reports/products/export': 'products.csv',
  '/reports/inventory/export': 'inventory.csv',
};

export function ReportExport({ path, filters, label = 'Xuất File CSV', disabled }: {
  path: ExportPath; filters: Filters; label?: string; disabled?: boolean;
}) {
  const canView = useReportAccess();
  const actor = useAuthStore(state => state.currentUser?.id);
  const canExport = useAuthStore(state => state.permissions.includes('REPORT_EXPORT'));
  const url = reportUrl(path, filters);
  if (!canView || !canExport || !actor) return null;
  return <DownloadCsv key={actor + ':' + url} url={url} actor={actor} path={path} label={label} disabled={disabled} />;
}

function DownloadCsv({ url, actor, path, label, disabled }: {
  url: string; actor: string; path: ExportPath; label: string; disabled?: boolean;
}) {
  const running = useRef<AbortController | null>(null);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => () => running.current?.abort(), []);

  const download = async () => {
    if (running.current || disabled) return;
    const controller = new AbortController();
    running.current = controller;
    setPending(true);
    setError('');
    try {
      const { blob, disposition } = await apiCsv(url, controller.signal);
      const auth = useAuthStore.getState();
      if (controller.signal.aborted || auth.currentUser?.id !== actor ||
        !auth.hasPermission('REPORT_VIEW') || !auth.hasPermission('REPORT_EXPORT')) return;
      const objectUrl = URL.createObjectURL(blob);
      const link = document.createElement('a');
      try {
        link.href = objectUrl;
        link.download = csvFilename(disposition, filenames[path]);
        document.body.appendChild(link);
        link.click();
      } finally {
        link.remove();
        window.setTimeout(() => URL.revokeObjectURL(objectUrl), 1_000);
      }
    } catch (failure) {
      if (controller.signal.aborted) return;
      if (failure instanceof ApiError && failure.status === 403) void syncPermissions().catch(() => {});
      setError(reportError(failure instanceof Error ? failure : new Error(String(failure))));
    } finally {
      if (running.current === controller) {
        running.current = null;
        setPending(false);
      }
    }
  };

  return <div>
    <Button variant="gold" size="sm" leftIcon={<Download className="w-4 h-4" />}
      onClick={() => void download()} disabled={disabled || pending}>
      {pending ? 'Đang xuất CSV…' : label}
    </Button>
    {error && <p role="alert" className="text-xs text-danger mt-1">{error}</p>}
  </div>;
}
