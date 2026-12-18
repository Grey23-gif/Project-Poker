import type { ReactNode } from 'react';
import type { ReportQuery } from '../../api/reports';
import { Card, CardHeader, CardTitle, CardContent } from '../../components/ui/Card';
import { ServerPageControls } from '../../components/ui/ServerPageControls';
import { ReportStatus } from './ReportStatus';

interface ReportTableProps {
  title: string;
  query: ReportQuery;
  headers: string[];
  rows?: { key: string; cells: ReactNode[] }[];
  note?: string;
  controls?: ReactNode;
  paging?: { page: number; size: number; totalElements: number; onPage: (page: number) => void };
}
export function ReportTable({ title, query, headers, rows, note, controls, paging }: ReportTableProps) {
  return <Card>
    <CardHeader>
      <CardTitle>{title}</CardTitle>
      {note && <p className="text-xs text-muted">{note}</p>}
      {controls}
    </CardHeader>
    <CardContent className="space-y-3">
      <ReportStatus query={query} />
      {rows?.length === 0 && <p className="text-xs text-muted py-4">Không có dữ liệu trong phạm vi đã chọn.</p>}
      {!!rows?.length && <div tabIndex={0} role="region" aria-label={title} className="overflow-x-auto">
        <table className="w-full text-xs text-left">
          <thead className="bg-surface text-muted font-semibold border-b border-line">
            <tr>{headers.map(header => <th key={header} scope="col" className="px-3 py-2.5">{header}</th>)}</tr>
          </thead>
          <tbody className="divide-y divide-line/60">
            {rows.map(row => <tr key={row.key} className="hover:bg-raised/30">
              {row.cells.map((cell, index) => <td key={headers[index]} className="px-3 py-2.5">{cell ?? '—'}</td>)}
            </tr>)}
          </tbody>
        </table>
      </div>}
      {paging && <ServerPageControls page={paging.page} size={paging.size} total={paging.totalElements} onPage={paging.onPage} />}
    </CardContent>
  </Card>;
}
