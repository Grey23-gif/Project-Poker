import { useAuthStore } from '../../stores/authStore';
import { useState } from 'react';
import { ApiError } from '../../api/client';
import { usePosWrite, type Method, type OrderDetail } from '../../api/pos';

type PaymentAction = 'checkout' | 'payment/confirm';
interface Intent {
  key: string;
  action: PaymentAction;
  body: { method?: Method; amountReceived?: number };
}

export function usePayment(actor: string, orderId: string) {
  const storageKey = 'pj:pos-payment:' + actor + ':' + orderId;
  const write = usePosWrite<OrderDetail>();
  // The receipt and order are always read from the server. Only the replay request is persisted.
  const [, setRevision] = useState(0);
  function readIntent(action: PaymentAction): Intent | undefined {
    const stored = localStorage.getItem(storageKey + ':' + action);
    return stored ? JSON.parse(stored) as Intent : undefined;
  }

  async function submit(action: PaymentAction, body: Intent['body']) {
    return navigator.locks.request(storageKey, {ifAvailable:true}, async lock => {
      if (!lock) throw new Error('Giao dịch đang được xử lý ở tab khác');
      if (useAuthStore.getState().currentUser?.id !== actor) throw new Error('Phiên đã thay đổi');
      const existing = readIntent(action);
      const intent = existing ?? { key: crypto.randomUUID(), action, body };
      localStorage.setItem(storageKey + ':' + action, JSON.stringify(intent));
      setRevision(value => value + 1);
      try {
        const result = await write.mutateAsync({
          path: '/orders/' + orderId + '/' + action, method: 'POST', key: intent.key, body: intent.body,
        });
        forget(action);
        return result;
      } catch (error) {
        if (error instanceof ApiError && [400, 404, 409, 422].includes(error.status)) forget(action);
        throw error;
      }
    });
  }
  function forget(action: PaymentAction) {
    localStorage.removeItem(storageKey + ':' + action);
    setRevision(value => value + 1);
  }
  function pending(action: PaymentAction) {
    if (!orderId || !actor) return undefined;
    try { return readIntent(action); } catch { return undefined; }
  }
  return { submit, pending };
}
