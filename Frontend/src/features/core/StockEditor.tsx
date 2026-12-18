import { useState } from 'react';
import { useWrite } from '../../api/core';
import { ApiError } from '../../api/client';
import { useAuthStore } from '../../stores/authStore';
import { Input } from '../../components/ui/Input';
import { Button } from '../../components/ui/Button';

type Intent = { key:string; path:string; body:{productId:string;quantity:number;reason:string} };
type Movement = {beforeStock:number;afterStock:number};
export function StockEditor({productId,onDone}:{productId:string;onDone:()=>void}) {
  const userId = useAuthStore(s=>s.currentUser?.id);
  const storageKey = 'pj:stock-intent:'+userId+':'+productId;
  const [pending,setPending] = useState<Intent|null>(()=>JSON.parse(sessionStorage.getItem(storageKey) || 'null'));
  const [path,setPath] = useState(pending?.path ?? '/inventory/receipts');
  const [quantity,setQuantity] = useState(String(pending?.body.quantity ?? 1));
  const [reason,setReason] = useState(pending?.body.reason ?? '');
  const save = useWrite<Movement>(['/products','/inventory'], false,
    () => ['/dashboard', '/reports/inventory', '/reports/inventory/movements']);
  const [error,setError] = useState('');
  async function submit(event:React.FormEvent) {
    event.preventDefault();
    const intent = pending ?? {path, key:crypto.randomUUID(), body:{productId, quantity:Number(quantity), reason:reason.trim()}};
    try {
      sessionStorage.setItem(storageKey,JSON.stringify(intent));
      setPending(intent);
      await save.mutateAsync({...intent,method:'POST'});
      sessionStorage.removeItem(storageKey); setPending(null); setError('');
    } catch(cause) {
      if(cause instanceof ApiError && [400,403,404,409,422].includes(cause.status)) {
        sessionStorage.removeItem(storageKey); setPending(null);
      }
      setError(String(cause));
    }
  }
  return <form onSubmit={submit} className="space-y-3">
    <fieldset disabled={!!pending || save.isPending || save.isSuccess} className="space-y-3">
      <select aria-label="Nghiệp vụ kho" value={path} onChange={e=>setPath(e.target.value)}><option value="/inventory/receipts">Nhập kho</option><option value="/inventory/adjustments">Điều chỉnh</option></select>
      <Input label="Số lượng" type="number" step="1" min={path.endsWith('receipts')?1:undefined} required value={quantity} onChange={e=>setQuantity(e.target.value)}/>
      <Input label="Lý do" required maxLength={500} value={reason} onChange={e=>setReason(e.target.value)}/>
    </fieldset>
    {error && <p role="alert">{error}</p>}
    {save.data && <p role="status">Tồn kho: {save.data.beforeStock} → {save.data.afterStock}</p>}
    <Button type="button" disabled={save.isPending} onClick={onDone}>Quay lại</Button> <Button type="submit" disabled={save.isPending || save.isSuccess}>{pending?'Gửi lại cùng giao dịch':'Xác nhận'}</Button>
  </form>;
}
