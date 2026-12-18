import { useState } from 'react';
import { useDebounce, useRead, type Page } from '../../api/core';
import { posError, type Payment } from '../../api/pos';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { formatDateTime, formatVND } from '../../utils/formatters';

export function PaymentHistory({enabled,onSelect}:{enabled:boolean;onSelect:(id:string)=>void}) {
  const [search,setSearch] = useState('');
  const [method,setMethod] = useState('');
  const [status,setStatus] = useState('');
  const [page,setPage] = useState(0);
  const payments = useRead<Page<Payment>>('/payments',{q:useDebounce(search),method,status,page:String(page)},enabled);
  return <div className="space-y-3">
    <div className="flex flex-wrap gap-2">
      <Input label="Tìm thanh toán" value={search} onChange={e=>{setSearch(e.target.value);setPage(0);}}/>
      <select aria-label="Phương thức" value={method} onChange={e=>{setMethod(e.target.value);setPage(0);}}>
        <option value="">Mọi phương thức</option><option value="CASH">Tiền mặt</option><option value="BANK_TRANSFER">Chuyển khoản</option>
      </select>
      <select aria-label="Trạng thái thanh toán" value={status} onChange={e=>{setStatus(e.target.value);setPage(0);}}>
        <option value="">Mọi trạng thái</option><option value="PENDING">Chờ xác nhận</option><option value="CONFIRMED">Đã xác nhận</option><option value="CANCELLED">Đã hủy</option>
      </select>
    </div>
    {payments.isPending && <p role="status">Đang tải thanh toán…</p>}
    {payments.error && <p role="alert">{posError(payments.error)}</p>}
    {payments.isSuccess && <div className="overflow-x-auto"><table className="w-full text-xs text-left">
      <thead><tr>{['Đơn','Ca','Hình thức','Trạng thái','Tổng','Khách đưa','Tiền thừa','Thời gian','Người xử lý'].map(label=><th className="p-2" key={label}>{label}</th>)}</tr></thead>
      <tbody>{payments.data.items.map(payment=><tr key={payment.orderId} className="border-t border-line">
        <td className="p-2"><button onClick={()=>onSelect(payment.orderId)}>{payment.orderNumber}</button></td>
        <td className="p-2">{payment.shiftId}</td>
        <td className="p-2">{payment.method==='CASH'?'Tiền mặt':'Chuyển khoản'}</td>
        <td className="p-2">{{CONFIRMED:'Đã xác nhận',PENDING:'Chờ xác nhận',CANCELLED:'Đã hủy'}[payment.status] ?? payment.status}</td>
        <td className="p-2">{formatVND(payment.orderTotal)}</td>
        <td className="p-2">{payment.method==='CASH'?formatVND(payment.amountReceived):'—'}</td>
        <td className="p-2">{payment.method==='CASH'?formatVND(payment.changeAmount):'—'}</td>
        <td className="p-2">{formatDateTime(payment.confirmedAt ?? payment.createdAt)}</td>
        <td className="p-2">{payment.confirmedBy ?? payment.createdBy}</td>
      </tr>)}</tbody></table>
      {!payments.data.items.length && <p>Không có thanh toán phù hợp.</p>}
    </div>}
    <div className="flex gap-2">
      <Button disabled={!page} onClick={()=>setPage(page-1)}>Trước</Button>
      <Button disabled={(page+1)*20 >= (payments.data?.totalElements ?? 0)} onClick={()=>setPage(page+1)}>Sau</Button>
    </div>
  </div>;
}
