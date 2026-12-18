import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { useDebounce, useRead, type Page } from '../../api/core';
import { useCurrentShift, posError, type ShiftRow } from '../../api/pos';
import { useAuthStore } from '../../stores/authStore';
import { Card, CardHeader, CardTitle, CardContent } from '../../components/ui/Card';
import { Button } from '../../components/ui/Button';
import { StatusBadge } from '../../components/ui/Badge';
import { OpenShiftModal } from './OpenShiftModal';
import { Modal } from '../../components/ui/Modal';
import { formatVND, formatDateTime } from '../../utils/formatters';
import {
  CalendarCheck,
  Plus,
  Eye,
  CheckCircle,
  AlertTriangle,
} from 'lucide-react';

export const ShiftListPage: React.FC = () => {
  const current = useCurrentShift();
  const activeShift = current.data;
  const canOperate = useAuthStore(s => s.permissions.includes('SHIFT_OPERATE'));
  const [isOpenModalOpen, setIsOpenModalOpen] = useState(false);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [searchTerm, setSearchTerm] = useState('');
  const [status, setStatus] = useState('');
  const [date, setDate] = useState('');
  const [page, setPage] = useState(0);
  const shifts = useRead<Page<ShiftRow>>('/shifts', {q: useDebounce(searchTerm), status, businessDate: date, page: String(page)});
  const detail = useRead<ShiftRow>('/shifts/' + selectedId, {}, !!selectedId);
  const selectedShiftForDetail = detail.isSuccess ? detail.data : null;
  const filteredShifts = shifts.isSuccess ? shifts.data.items : [];

  return (
    <div className="space-y-[var(--section-gap)] max-w-6xl mx-auto">
      {/* Title & Action */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-[var(--component-gap)]">
        <div>
          <h1 className="page-title text-2xl font-semibold text-content flex flex-wrap items-center gap-2">
            Quản Lý Ca Làm Việc & Bàn Giao Két
          </h1>
          <p className="text-xs sm:text-sm text-muted">
            Theo dõi ca trực thu ngân, đối soát doanh thu tiền mặt và biên bản bàn giao két
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          {activeShift && (
            <Link to="/shifts/active">
              <Button variant="emerald" size="sm" leftIcon={<CalendarCheck className="w-4 h-4" />}>
                Xem Ca Đang Hoạt Động
              </Button>
            </Link>
          )}
          {canOperate && !activeShift && !current.isPending && !current.error && (
            <Button
              variant="gold"
              size="sm"
              leftIcon={<Plus className="w-4 h-4" />}
              onClick={() => setIsOpenModalOpen(true)}
            >
              Mở Ca Mới
            </Button>
          )}
        </div>
      </div>

      {/* Shifts Table */}
      <Card>
        <CardHeader className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div>
            <CardTitle>Lịch Sử Các Ca Làm Việc ({shifts.data?.totalElements ?? 0})</CardTitle>
            <p className="text-xs text-muted mt-0.5">
              Danh sách các ca trực kèm số liệu kiểm đếm tiền mặt
            </p>
          </div>

          <div className="w-full sm:w-64">
            <input
              type="text"
              aria-label="Tìm ca theo mã hoặc tên thu ngân"
              placeholder="Tìm theo mã ca, tên thu ngân..."
              value={searchTerm}
              onChange={(e) => {setSearchTerm(e.target.value); setPage(0);}}
              className="w-full bg-field border border-line-strong rounded-lg px-3 py-1.5 text-xs text-content focus:outline-none focus:border-emerald-500"
            />
          </div>
        </CardHeader>
        <CardContent className="p-0">
          <div tabIndex={0} role="region" aria-label="Bảng lịch sử ca có thể cuộn" className="overflow-x-auto">
            <table className="w-full text-xs text-left">
              <thead className="bg-surface text-muted font-semibold border-b border-line">
                <tr>
                  <th className="py-3 px-4">Mã ca & Tên ca</th>
                  <th className="py-3 px-4">Thu ngân trực</th>
                  <th className="py-3 px-4">Thời gian</th>
                  <th className="py-3 px-4 text-right">Tiền đầu ca</th>
                  <th className="py-3 px-4 text-right">Tổng doanh thu</th>
                  <th className="py-3 px-4 text-center">Chênh lệch két</th>
                  <th className="py-3 px-4 text-center">Trạng thái</th>
                  <th className="py-3 px-4 text-center">Chi tiết</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line/60">
                {filteredShifts.map((shift) => {
                  const recon = shift.reconciliation;

                  return (
                    <tr key={shift.id} className="hover:bg-raised/30 transition-colors">
                      <td className="py-3 px-4">
                        <div className="font-bold text-content">{shift.templateName}</div>
                        <div className="font-mono text-xs text-warning">{shift.code}</div>
                      </td>

                      <td className="py-3 px-4 font-medium text-secondary">
                        {shift.cashierName}
                      </td>

                      <td className="py-3 px-4 text-muted">
                        <div>Mở: {formatDateTime(shift.openedAt)}</div>
                        {shift.closedAt && (
                          <div className="text-xs text-muted">
                            Đóng: {formatDateTime(shift.closedAt)}
                          </div>
                        )}
                      </td>

                      <td className="py-3 px-4 text-right font-mono text-secondary">
                        {formatVND(shift.openingCash)}
                      </td>

                      <td className="py-3 px-4 text-right font-mono font-bold text-success">
                        {recon ? formatVND(recon.totalSales) : '--'}
                      </td>

                      <td className="py-3 px-4 text-center font-mono">
                        {recon ? (
                          recon.difference === 0 ? (
                            <span className="text-success font-semibold flex items-center justify-center gap-1">
                              <CheckCircle className="w-3.5 h-3.5" /> Khớp 100%
                            </span>
                          ) : (
                            <span
                              className={`font-bold flex items-center justify-center gap-1 ${
                                recon.difference > 0 ? 'text-warning' : 'text-danger'
                              }`}
                            >
                              <AlertTriangle className="w-3.5 h-3.5" />
                              {recon.difference > 0 ? `+${formatVND(recon.difference)}` : formatVND(recon.difference)}
                            </span>
                          )
                        ) : (
                          <span className="text-muted">Đang hoạt động</span>
                        )}
                      </td>

                      <td className="py-3 px-4 text-center">
                        <StatusBadge status={shift.status} />
                      </td>

                      <td className="py-3 px-4 text-center">
                        <Button
                          variant="secondary"
                          size="sm"
                          leftIcon={<Eye className="w-3.5 h-3.5" />}
                          onClick={() => setSelectedId(shift.id)}
                        >
                          Biên Bản
                        </Button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>

      <div className="flex flex-wrap gap-2 items-center">
        <select aria-label="Trạng thái ca" value={status} onChange={e=>{setStatus(e.target.value);setPage(0);}}><option value="">Tất cả ca</option><option value="OPEN">Đang mở</option><option value="CLOSED">Đã đóng</option></select>
        <input type="date" aria-label="Ngày nghiệp vụ" value={date} onChange={e=>{setDate(e.target.value);setPage(0);}}/>
        <Button disabled={!page} onClick={()=>setPage(page-1)}>Trước</Button>
        <Button disabled={(page+1)*20 >= (shifts.data?.totalElements ?? 0)} onClick={()=>setPage(page+1)}>Sau</Button>
      </div>
      {(shifts.error || current.error) && <p role="alert">{posError(shifts.error || current.error)}</p>}
      {/* Shift Detail / Reconciliation Report Modal */}
      <Modal
        isOpen={!!selectedId}
        onClose={() => setSelectedId(null)}
        maxWidth="md"
        title="Biên Bản Kiểm Đếm & Bàn Giao Ca"
      >
        {detail.error && <p role="alert">{posError(detail.error)}</p>}
        {detail.isPending && <p>Đang tải…</p>}
        {selectedShiftForDetail && (
          <div className="space-y-4 text-xs text-secondary">
            <div className="p-3 bg-field border border-line rounded-xl space-y-1.5">
              <div className="flex justify-between font-bold text-sm text-content">
                <span>{selectedShiftForDetail.templateName}</span>
                <span className="font-mono text-warning">{selectedShiftForDetail.code}</span>
              </div>
              <div className="flex justify-between text-muted">
                <span>Thu ngân phụ trách:</span>
                <span className="text-content">{selectedShiftForDetail.cashierName}</span>
              </div>
              <div className="flex justify-between text-muted">
                <span>Thời gian trực:</span>
                <span>
                  {formatDateTime(selectedShiftForDetail.openedAt)} ➔{' '}
                  {selectedShiftForDetail.closedAt
                    ? formatDateTime(selectedShiftForDetail.closedAt)
                    : 'Hiện tại'}
                </span>
              </div>
            </div>

            {selectedShiftForDetail.reconciliation ? (
              <div className="space-y-2 border-t border-line pt-3">
                <h4 className="font-bold text-content uppercase tracking-wider text-xs">
                  Bảng Đối Soát Tài Chính Ca
                </h4>
                <div className="space-y-1.5 bg-surface p-3 rounded-xl border border-line">
                  <div className="flex justify-between">
                    <span>1. Tiền mặt ban đầu trong két:</span>
                    <span className="font-mono font-semibold">
                      {formatVND(selectedShiftForDetail.reconciliation.openingCash)}
                    </span>
                  </div>
                  <div className="flex justify-between text-success">
                    <span>2. Doanh thu tiền mặt bán hàng:</span>
                    <span className="font-mono font-bold">
                      +{formatVND(selectedShiftForDetail.reconciliation.expectedCashSales)}
                    </span>
                  </div>
                  <div className="flex justify-between text-warning">
                    <span>3. Doanh thu VietQR (Chuyển khoản):</span>
                    <span className="font-mono font-bold">
                      +{formatVND(selectedShiftForDetail.reconciliation.expectedBankSales)}
                    </span>
                  </div>
                  <div className="flex justify-between font-bold text-content pt-1 border-t border-line-strong">
                    <span>Tổng doanh thu ca:</span>
                    <span className="text-success">
                      {formatVND(selectedShiftForDetail.reconciliation.totalSales)}
                    </span>
                  </div>
                  <div className="flex justify-between font-bold text-content">
                    <span>Tiền mặt lý thuyết phải có (1 + 2):</span>
                    <span className="text-content">
                      {formatVND(
                        selectedShiftForDetail.reconciliation.expectedCashInDrawer
                      )}
                    </span>
                  </div>
                  <div className="flex justify-between font-bold text-content pt-1 border-t border-line-strong">
                    <span>Tiền mặt thực tế kiểm đếm:</span>
                    <span className="text-warning font-mono text-sm">
                      {formatVND(selectedShiftForDetail.reconciliation.countedCash)}
                    </span>
                  </div>
                  <div
                    className={`flex justify-between font-semibold text-sm pt-1 border-t border-line-strong ${
                      selectedShiftForDetail.reconciliation.difference === 0
                        ? 'text-success'
                        : 'text-danger'
                    }`}
                  >
                    <span>Chênh lệch (Thực tế - Lý thuyết):</span>
                    <span>
                      {selectedShiftForDetail.reconciliation.difference === 0
                        ? '0 ₫ (Khớp 100%)'
                        : formatVND(selectedShiftForDetail.reconciliation.difference)}
                    </span>
                  </div>
                </div>

                <div className="p-3 bg-field border border-line rounded-xl space-y-1">
                  <span className="text-xs text-muted uppercase font-semibold">
                    Ghi chú bàn giao:
                  </span>
                  <p className="text-secondary italic">
                    "{selectedShiftForDetail.reconciliation.handoverNotes || 'Không có ghi chú thêm.'}"
                  </p>
                </div>
              </div>
            ) : (
              <div className="py-6 text-center text-warning">
                Ca này hiện đang mở và chưa đóng kiểm đếm bàn giao.
              </div>
            )}

            <div className="flex justify-end pt-2 border-t border-line">
              <Button variant="secondary" onClick={() => setSelectedId(null)}>
                Đóng
              </Button>
            </div>
          </div>
        )}
      </Modal>

      {/* Open Shift Modal */}
      <OpenShiftModal
        isOpen={isOpenModalOpen}
        onClose={() => setIsOpenModalOpen(false)}
      />
    </div>
  );
};

