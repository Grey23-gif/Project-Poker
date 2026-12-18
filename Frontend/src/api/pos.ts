import { useRead, useWrite } from './core';
import { ApiError } from './client';
import { useAuthStore } from '../stores/authStore';

export type Method = 'CASH' | 'BANK_TRANSFER';
export type Status = 'DRAFT' | 'PENDING_PAYMENT' | 'PAID' | 'COMPLETED' | 'CANCELLED';
export interface OrderRow {
  id: string; number: string; status: Status; cashierId: string; cashierName: string;
  shiftId: string | null; customerId: string | null; customerName: string | null;
  customerPhone: string | null; tableLabel: string | null; notes: string | null;
  subtotal: number; discountPercent: number; discountAmount: number; total: number;
  paymentMethod: Method | null; paymentStatus: string | null; createdAt: string;
}
export interface Line {
  id: string; productId: string; productName: string; unitPrice: number;
  quantity: number; lineTotal: number; notes: string | null;
}
export interface Payment {
  orderId: string; orderNumber: string; method: Method; status: string; orderTotal: number;
  amountReceived: number; changeAmount: number; providerReference: string | null;
  shiftId: string; createdBy: string; confirmedBy: string | null; createdAt: string;
  confirmedAt: string | null;
}
export interface OrderDetail { order: OrderRow; items: Line[]; payment: Payment | null }
export interface CatalogProduct {
  id: string; code: string; name: string; category: string; price: number;
  imageUrl: string | null; description: string | null; available: boolean; stock: number | null;
}
export interface Category { code: string; name: string }
export interface Reconciliation {
  openingCash: number; expectedCashSales: number; expectedBankSales: number;
  totalSales: number; expectedCashInDrawer: number; countedCash: number;
  difference: number; handoverNotes: string | null;
}
export interface ShiftSummary {
  openingCash: number; expectedCashSales: number; expectedBankSales: number; totalSales: number;
  expectedCashInDrawer: number; completedOrderCount: number; pendingPaymentOrderCount: number;
  reconciliation: Reconciliation | null;
}
export interface ShiftRow {
  id: string; code: string; templateName: string; cashierId: string; cashierName: string;
  businessDate: string; status: 'OPEN' | 'CLOSED'; openedAt: string; closedAt: string | null;
  openingCash: number; notes: string | null; reconciliation: Reconciliation | null;
}
export interface ShiftTemplate {
  id: string; name: string; startsAt: string; endsAt: string; overnight: boolean;
}

export function useCurrentShift() {
  const allowed = useAuthStore(s => s.permissions.includes('SHIFT_VIEW'));
  const query = useRead<ShiftRow>('/shifts/current', {}, allowed, 10000);
  const missing = query.error instanceof ApiError && query.error.status === 404;
  return { ...query, data: query.isSuccess ? query.data : undefined, error: missing ? null : query.error, allowed };
}

export function usePosWrite<T>() {
  return useWrite<T>(['/orders', '/payments', '/shifts', '/products', '/inventory'], true, ({ path, body }) => {
    const cashCheckout = path.endsWith('/checkout') && body && 'method' in body && body.method === 'CASH';
    if (cashCheckout || path.endsWith('/payment/confirm')) {
      return ['/dashboard', '/reports/revenue', '/reports/revenue/trend', '/reports/revenue/by-payment-method',
        '/reports/revenue/by-category', '/reports/payments', '/reports/shifts', '/reports/products',
        '/reports/products/top-selling', '/reports/inventory', '/reports/inventory/movements'];
    }
    if (path.endsWith('/checkout') || path.endsWith('/cancel')) {
      return ['/reports/revenue', '/reports/revenue/by-payment-method', '/reports/payments', '/reports/shifts'];
    }
    return [];
  });
}

export function posError(error: unknown) {
  if (!(error instanceof ApiError)) return 'Thao tác chưa được xác nhận. Vui lòng kiểm tra lại.';
  if (!error.status) return 'Mất kết nối hoặc quá thời gian chờ. Vui lòng kiểm tra lại trạng thái.';
  if (error.status === 403) return 'Bạn không có quyền thực hiện thao tác này.';
  if (error.status === 401) return 'Phiên đã hết hạn. Vui lòng đăng nhập lại.';
  if (error.message.includes('price changed')) return 'Giá sản phẩm đã thay đổi. Vui lòng làm mới giá đơn nháp hoặc xử lý đơn chờ theo trạng thái hiện tại.';
  if (error.message.includes('Insufficient stock')) return 'Tồn kho không đủ. Vui lòng kiểm tra số lượng.';
  if (error.message.includes('pending payment')) return 'Ca còn đơn chờ thanh toán. Vui lòng xử lý trước khi đóng ca.';
  if (error.message.includes('already open')) return 'Đã có ca đang mở tại quán.';
  if (error.message.includes('already closed')) return 'Ca đã được đóng.';
  return error.status === 409 ? 'Trạng thái đã thay đổi hoặc thao tác bị xung đột. Hãy kiểm tra dữ liệu mới nhất.'
    : 'Dữ liệu chưa hợp lệ hoặc yêu cầu không thể thực hiện (' + error.status + ').';
}

export function receiptData(detail: OrderDetail) {
  const {order, items, payment} = detail;
  return {
    ...order, orderNumber: order.number, tableNumber: order.tableLabel,
    totalAmount: order.total, amountReceived: payment?.amountReceived, changeAmount: payment?.changeAmount,
    items: items.map(item => ({ ...item, subtotal: item.lineTotal })),
  };
}
