import { Modal } from '../ui/Modal';
import { Button } from '../ui/Button';
import { formatVND } from '../../utils/formatters';
import type { Payment } from '../../api/pos';

interface TransferProps {
  payment: Payment | null;
  isOpen: boolean;
  onClose: () => void;
  onConfirm: () => void;
  canConfirm: boolean;
  busy: boolean;
  error: string;
}

export function VietQRModal({payment, isOpen, onClose, onConfirm, canConfirm, busy, error}: TransferProps) {
  return <Modal isOpen={isOpen} onClose={busy ? () => {} : onClose} maxWidth="md" title="Thanh Toán Chuyển Khoản">
    {payment && <div className="space-y-4">
      <div className="bg-field border border-line rounded-xl p-4">
        <p role="status">Chờ xác nhận chuyển khoản</p>
        <p>Số tiền {formatVND(payment.orderTotal)}</p>
        <p>Mã đối chiếu <strong>{payment.providerReference ?? payment.orderNumber}</strong></p>
      </div>
      <p className="text-sm text-muted">Chưa cấu hình VietQR. Dùng thông tin nhận tiền đã được câu lạc bộ xác nhận và kiểm tra giao dịch thực tế trước khi ghi nhận.</p>
      {!canConfirm && <p className="text-sm text-warning">Cần quyền xác nhận thanh toán để hoàn tất đơn.</p>}
      {error && <p role="alert" className="text-danger">{error}</p>}
      <div className="flex flex-wrap justify-end gap-2">
        <Button variant="secondary" disabled={busy} onClick={onClose}>Đóng</Button>
        {canConfirm && <Button disabled={busy} onClick={onConfirm}>Xác nhận đã nhận chuyển khoản</Button>}
      </div>
    </div>}
  </Modal>;
}
