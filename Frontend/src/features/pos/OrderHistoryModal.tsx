import React, { useState } from 'react';
import { Modal } from '../../components/ui/Modal';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { StatusBadge } from '../../components/ui/Badge';
import { useDebounce, useRead, type Page } from '../../api/core';
import { posError, usePosWrite, type OrderRow } from '../../api/pos';
import { useAuthStore } from '../../stores/authStore';
import { PaymentHistory } from './PaymentHistory';
import { formatVND, formatDateTime } from '../../utils/formatters';
import { Search, Printer, Ban } from 'lucide-react';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';

interface OrderHistoryModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSelect: (id: string) => void;
}

export const OrderHistoryModal: React.FC<OrderHistoryModalProps> = ({
  isOpen,
  onClose,
  onSelect,
}) => {
  const {hasPermission} = useAuthStore();
  const [searchTerm, setSearchTerm] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [method, setMethod] = useState('');
  const [page, setPage] = useState(0);
  const [showPayments, setShowPayments] = useState(false);
  const [orderToCancel, setOrderToCancel] = useState<OrderRow | null>(null);
  const cancel = usePosWrite();
  const list = useRead<Page<OrderRow>>('/orders', {q:useDebounce(searchTerm), status: statusFilter,
    paymentMethod: method, page: String(page)}, isOpen && !showPayments);
  const filteredOrders = list.isSuccess ? list.data.items : [];

  return (
    <Modal isOpen={isOpen} onClose={onClose} maxWidth="4xl" title="Lịch Sử Đơn Hàng Cafe & Hóa Đơn POS">
      {hasPermission('PAYMENT_VIEW') && <div className="flex gap-2 mb-3">
        <Button onClick={()=>setShowPayments(false)}>Đơn hàng</Button><Button onClick={()=>setShowPayments(true)}>Thanh toán</Button>
      </div>}
      {showPayments && hasPermission('PAYMENT_VIEW') ? <PaymentHistory enabled={isOpen} onSelect={onSelect}/> : <div className="space-y-4">
        {/* Search & Filter Bar */}
        <div className="flex flex-col sm:flex-row gap-3 justify-between items-center bg-surface p-3 rounded-xl border border-line">
          <div className="w-full sm:w-72">
            <Input
              aria-label="Tìm theo số hóa đơn, tên khách, số bàn..."
              placeholder="Tìm theo số hóa đơn, tên khách, số bàn..."
              value={searchTerm}
              onChange={(e) => {setSearchTerm(e.target.value);setPage(0);}}
              leftIcon={<Search className="w-4 h-4" />}
            />
          </div>

          <div className="flex items-center gap-2 self-end sm:self-auto text-xs">
            <span className="text-muted">Trạng thái:</span>
            <select
              aria-label="Lọc theo trạng thái"
              value={statusFilter}
              onChange={(e) => {setStatusFilter(e.target.value);setPage(0);}}
              className="bg-raised border border-line-strong text-content text-xs rounded-lg px-2.5 py-1.5 focus:outline-none"
            >
              <option value="">Tất cả</option><option value="DRAFT">Đơn nháp</option>
              <option value="PENDING_PAYMENT">Chờ thanh toán</option><option value="PAID">Đã thanh toán</option>
              <option value="COMPLETED">Hoàn thành</option><option value="CANCELLED">Đã hủy</option>
            </select>
            <select aria-label="Phương thức thanh toán" value={method} onChange={e=>{setMethod(e.target.value);setPage(0);}}>
              <option value="">Mọi phương thức</option><option value="CASH">Tiền mặt</option><option value="BANK_TRANSFER">Chuyển khoản</option>
            </select>
          </div>
        </div>

        {/* Orders Table */}
        <div className="overflow-x-auto max-h-[55vh] border border-line rounded-xl">
          <table className="w-full text-xs text-left">
            <thead className="sticky top-0 bg-field border-b border-line text-muted font-medium">
              <tr>
                <th className="py-2.5 px-3">Mã đơn</th>
                <th className="py-2.5 px-3">Thời gian</th>
                <th className="py-2.5 px-3">Bàn / Khách</th>
                <th className="py-2.5 px-3">Thu ngân</th>
                <th className="py-2.5 px-3">Phương thức</th>
                <th className="py-2.5 px-3 text-right">Tổng tiền</th>
                <th className="py-2.5 px-3 text-center">Trạng thái</th>
                <th className="py-2.5 px-3 text-center">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line/60">
              {filteredOrders.length === 0 ? (
                <tr>
                  <td colSpan={8} className="py-8 text-center text-muted">
                    {list.isPending ? 'Đang tải đơn hàng…' : list.error ? posError(list.error) : 'Không tìm thấy đơn hàng nào phù hợp.'}
                  </td>
                </tr>
              ) : (
                filteredOrders.map((order) => (
                  <tr key={order.id} className="hover:bg-raised/40 transition-colors">
                    <td className="py-2.5 px-3 font-mono font-bold text-content">
                      {order.number}
                    </td>
                    <td className="py-2.5 px-3 text-muted">
                      {formatDateTime(order.createdAt)}
                    </td>
                    <td className="py-2.5 px-3">
                      <div className="font-semibold text-content">{order.tableLabel}</div>
                      <div className="text-xs text-muted">{order.customerName}</div>
                    </td>
                    <td className="py-2.5 px-3 text-secondary">{order.cashierName}</td>
                    <td className="py-2.5 px-3">
                      <span className="font-medium text-secondary">
                        {order.paymentMethod === 'CASH' ? 'Tiền mặt' : order.paymentMethod ? 'Chuyển khoản' : '—'}
                      </span>
                    </td>
                    <td className="py-2.5 px-3 text-right font-bold text-success text-sm">
                      {formatVND(order.total)}
                    </td>
                    <td className="py-2.5 px-3 text-center">
                      <StatusBadge
                        status={order.status}
                        label={{DRAFT:'Đơn nháp',PENDING_PAYMENT:'Chờ thanh toán',PAID:'Đã thanh toán',COMPLETED:'Hoàn thành',CANCELLED:'Đã hủy'}[order.status]}
                      />
                    </td>
                    <td className="py-2.5 px-3 text-center">
                      <div className="flex items-center justify-center gap-1.5">
                        <button
                          onClick={() => onSelect(order.id)}
                          className="p-1.5 rounded-lg bg-raised hover:bg-raised text-secondary hover:text-content transition-colors"
                          title="Mở đơn hàng"
                        >
                          <Printer className="w-3.5 h-3.5" />
                        </button>
                        {hasPermission('POS_CANCEL') && ['DRAFT','PENDING_PAYMENT'].includes(order.status) && (
                          <button
                            disabled={cancel.isPending} onClick={() => setOrderToCancel(order)}
                            className="p-1.5 rounded-lg bg-rose-500/10 hover:bg-rose-500/20 text-danger border border-rose-500/30 transition-colors"
                            title="Hủy hóa đơn này"
                          >
                            <Ban className="w-3.5 h-3.5" />
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
        <div className="flex gap-2">
          <Button disabled={!page} onClick={()=>setPage(page-1)}>Trước</Button>
          <Button disabled={(page+1)*20 >= (list.data?.totalElements ?? 0)} onClick={()=>setPage(page+1)}>Sau</Button>
        </div>
        {cancel.error && <p role="alert">{posError(cancel.error)}</p>}
        <p className="text-xs text-muted">Hoàn tiền cho đơn đã thanh toán chưa được hỗ trợ.</p>
      </div>}

      {/* Confirm Cancellation Dialog */}
      <ConfirmDialog
        isOpen={!!orderToCancel}
        onClose={() => setOrderToCancel(null)}
        onConfirm={() => {
          if (orderToCancel) cancel.mutate({path:'/orders/'+orderToCancel.id+'/cancel',method:'POST',body:{}});
        }}
        title="Xác Nhận Hủy Hóa Đơn"
        message={`Bạn có chắc chắn muốn hủy đơn hàng ${orderToCancel?.number} trị giá ${formatVND(orderToCancel?.total || 0)}? Thao tác này sẽ cập nhật trạng thái đơn thành ĐÃ HỦY.`}
        confirmText="Hủy Hóa Đơn"
        variant="danger"
      />
    </Modal>
  );
};

