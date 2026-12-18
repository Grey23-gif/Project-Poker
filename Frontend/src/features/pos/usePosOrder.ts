import { useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { useRead, type Write } from '../../api/core';
import { queryClient } from '../../api/client';
import { posError, useCurrentShift, usePosWrite, type OrderDetail, type CatalogProduct, type Method } from '../../api/pos';
import { useAuthStore } from '../../stores/authStore';
import { usePayment } from './usePayment';

export function usePosOrder() {
  const [params, setParams] = useSearchParams();
  const requestedId = params.get('order') || '';
  const orderId = /^[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i.test(requestedId) ? requestedId : '';
  const actor = useAuthStore(s => s.currentUser?.id ?? '');
  const selectOrder = (id: string) => setParams(id ? { order: id } : {}, {replace: true});
  const detail = useRead<OrderDetail>('/orders/' + orderId, {}, !!orderId, 10000);
  const order = detail.data?.order;
  const items = detail.data?.items ?? [];
  const shift = useCurrentShift();
  const save = usePosWrite<OrderDetail>();
  const payment = usePayment(actor, orderId);
  const [busy, setBusy] = useState(false);
  const locked = useRef(false);
  const [error, setError] = useState('');
  const pendingCheckout = payment.pending('checkout');
  const pendingConfirm = payment.pending('payment/confirm');
  const awaiting = (pendingCheckout && order?.status === 'DRAFT') ||
    (pendingConfirm && order?.status === 'PENDING_PAYMENT');
  const editable = (!orderId || (detail.isSuccess && order?.status === 'DRAFT')) && !awaiting && !busy;

  async function run<T>(action: () => Promise<T>, recover = false) {
    if (locked.current) return;
    locked.current = true;
    setBusy(true);
    setError('');
    try {
      return await action();
    } catch (cause) {
      setError(recover && (payment.pending('checkout') || payment.pending('payment/confirm'))
        ? 'Đang xác minh giao dịch. Kiểm tra đơn hoặc gửi lại yêu cầu đã lưu.' : posError(cause));
      if (orderId) await detail.refetch();
    } finally {
      locked.current = false;
      setBusy(false);
    }
  }

  function command(suffix: string, method: Write['method'], body?: object) {
    return run(() => save.mutateAsync({path: '/orders/' + orderId + suffix, method, body}));
  }
  function add(product: CatalogProduct, metadata: {customerName:string; tableLabel:string}) {
    if (!editable || product.stock === 0) return;
    if (orderId) {
      const line = items.find(item => item.productId === product.id);
      return line
        ? command('/items/' + line.id, 'PATCH', { quantity: line.quantity + 1 })
        : command('/items', 'POST', { productId: product.id, quantity: 1 });
    }
    return run(async () => {
      const created = await save.mutateAsync({path: '/orders', method: 'POST',
        body: {...metadata, items: [{productId: product.id, quantity: 1}]}});
      queryClient.setQueryData(['core', actor, '/orders/' + created.order.id, {}], created);
      selectOrder(created.order.id);
      return created;
    });
  }
  function checkout(method: Method, amountReceived: number) {
    return run(() => payment.submit('checkout', method === 'CASH' ? {method, amountReceived} : {method}), true);
  }
  function confirm() {
    return run(() => payment.submit('payment/confirm', {}), true);
  }
  return { orderId, selectOrder, detail, order, items, shift, busy, error, editable, awaiting,
    pendingCheckout, pendingConfirm, command, add, checkout, confirm };
}
