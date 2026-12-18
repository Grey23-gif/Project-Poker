import { toast } from 'sonner';
import React, { useState } from 'react';
import { Modal } from '../../components/ui/Modal';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { useWrite } from '../../api/core';
import { posError, type ShiftRow, type ShiftSummary } from '../../api/pos';
import { formatVND } from '../../utils/formatters';
import { AlertCircle, CheckCircle, Calculator } from 'lucide-react';

interface CloseShiftModalProps {
  isOpen: boolean;
  onClose: () => void;
  shift: ShiftRow;
  summary: ShiftSummary;
  onSuccess?: () => void;
}

export const CloseShiftModal: React.FC<CloseShiftModalProps> = ({
  isOpen,
  onClose,
  shift,
  summary,
  onSuccess,
}) => {
  const save = useWrite<ShiftRow>(['/shifts', '/orders'], true, () => ['/dashboard', '/reports/shifts']);
  const expectedDrawerTotal = summary.expectedCashInDrawer;
  const [actualCashCounted, setActualCashCounted] = useState('');
  const [handoverNotes, setHandoverNotes] = useState('');
  const difference = Number(actualCashCounted) - expectedDrawerTotal;
  async function handleSubmit(event: React.FormEvent) {
    event.preventDefault();
    const countedCash = Number(actualCashCounted);
    if (!Number.isSafeInteger(countedCash) || countedCash < 0) {
      toast.error('Số tiền kiểm đếm phải là số nguyên VND hợp lệ.');
      return;
    }
    try {
      await save.mutateAsync({path: '/shifts/' + shift.id + '/close', method: 'POST',
        body: {countedCash, handoverNotes}});
      onSuccess?.();
      onClose();
    } catch (cause) {
      toast.error(posError(cause));
    }
  }

  return (
    <Modal isOpen={isOpen} onClose={save.isPending ? () => {} : onClose} maxWidth="md" title="Kết Thúc Ca & Kiểm Đếm Bàn Giao Tiền">
      <form onSubmit={handleSubmit} className="space-y-4">
        {/* Shift Financial Overview */}
        <div className="bg-surface border border-line rounded-xl p-4 text-xs space-y-2 text-secondary">
          <div className="flex justify-between">
            <span className="text-muted">Ca làm việc:</span>
            <span className="font-bold text-content">{shift.templateName}</span>
          </div>
          <div className="flex justify-between">
            <span className="text-muted">Thu ngân mở ca:</span>
            <span className="text-content">{shift.cashierName}</span>
          </div>
          <div className="flex justify-between pt-1 border-t border-line">
            <span className="text-muted">1. Tiền mặt đầu ca (Két):</span>
            <span className="font-mono font-medium">{formatVND(shift.openingCash)}</span>
          </div>
          <div className="flex justify-between">
            <span className="text-muted">2. Doanh thu tiền mặt theo bill ({summary.completedOrderCount} đơn):</span>
            <span className="font-mono font-bold text-success">+{formatVND(summary.expectedCashSales)}</span>
          </div>
          <div className="flex justify-between">
            <span className="text-muted">3. Doanh thu chuyển khoản:</span>
            <span className="font-mono text-warning">+{formatVND(summary.expectedBankSales)}</span>
          </div>
          <div className="flex justify-between pt-1.5 border-t border-line-strong text-sm font-bold text-content">
            <span>Tiền mặt lý thuyết phải có trong két (1+2):</span>
            <span className="text-success">{formatVND(expectedDrawerTotal)}</span>
          </div>
        </div>

        {/* Input Actual Cash */}
        <Input
          label="Tiền mặt thực tế kiểm đếm trong két (VND) *"
          type="number" min={0} step={1} required
          value={actualCashCounted}
          onChange={(e) => setActualCashCounted(e.target.value)}
          placeholder="Nhập số tiền mặt đếm được..."
          leftIcon={<Calculator className="w-4 h-4" />}
        />

        {/* Discrepancy indicator */}
        {actualCashCounted !== '' && <>
        <div
          className={`p-3 rounded-xl border flex items-center justify-between text-xs font-semibold ${
            difference === 0
              ? 'bg-emerald-500/10 border-emerald-500/30 text-success'
              : difference > 0
              ? 'bg-amber-500/10 border-amber-500/30 text-warning'
              : 'bg-rose-500/10 border-rose-500/30 text-danger'
          }`}
        >
          <div className="flex items-center gap-1.5">
            {difference === 0 ? (
              <CheckCircle className="w-4 h-4" />
            ) : (
              <AlertCircle className="w-4 h-4" />
            )}
            <span>
              {difference === 0
                ? 'Số đếm khớp với tiền dự kiến hiện tại'
                : difference > 0
                ? `Thừa tiền so với hệ thống: +${formatVND(difference)}`
                : `Thiếu hụt tiền so với hệ thống: ${formatVND(difference)}`}
            </span>
          </div>
          <span className="font-mono text-sm">{formatVND(difference)}</span>
        </div>

        </>}
        <div>
          <label className="block text-xs font-medium text-secondary mb-1.5">
            Ghi chú bàn giao ca
          </label>
          <textarea
            value={handoverNotes}
            onChange={(e) => setHandoverNotes(e.target.value)}
            className="w-full bg-field border border-line-strong/80 rounded-lg p-2.5 text-xs text-content placeholder-muted focus:outline-none focus:border-emerald-500"
            rows={2}
            placeholder="Ghi chú tình trạng két tiền, hóa đơn hoặc bàn giao ca sau..."
          />
        </div>

        {save.error && <p className="text-xs text-danger font-medium">{posError(save.error)}</p>}

        <div className="flex items-center justify-end gap-2 pt-2 border-t border-line">
          <Button variant="secondary" type="button" onClick={onClose}>
            Hủy Bỏ
          </Button>
          <Button variant="danger" type="submit" disabled={save.isPending}>
            Xác Nhận Đóng Ca & Bàn Giao
          </Button>
        </div>
      </form>
    </Modal>
  );
};

