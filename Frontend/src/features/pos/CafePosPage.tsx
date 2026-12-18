import { useRead, useDebounce, type Page } from '../../api/core';
import { posError, receiptData, type CatalogProduct, type Category, type Method } from '../../api/pos';
import { usePosOrder } from './usePosOrder';
import React, { useState } from 'react';
import { useAuthStore } from '../../stores/authStore';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { CoreManager } from '../core/CoreManager';
import { OrderHistoryModal } from './OrderHistoryModal';
import { ReceiptModal } from '../../components/shared/ReceiptModal';
import { VietQRModal } from '../../components/shared/VietQRModal';
import { formatVND } from '../../utils/formatters';
import {
  Coffee,
  ShoppingBag,
  Plus,
  Minus,
  Trash2,
  Search,
  Receipt,
  QrCode,
  Banknote,
  Percent,
  Edit2,
  AlertCircle,
  FileText,
  LayoutGrid,
} from 'lucide-react';

export const CafePosPage: React.FC = () => {
  const pos = usePosOrder();
  const { order, orderId, items: cart, busy, editable } = pos;
  const { hasPermission } = useAuthStore();
  const activeShift = pos.shift.data;
  const [selectedCategory, setSelectedCategory] = useState('');
  const [searchQuery, setSearchQuery] = useState('');
  const [page, setPage] = useState(0);
  const [categoryPage, setCategoryPage] = useState(0);
  const [method, setPaymentMethod] = useState<Method>('CASH');
  const [amountReceived, setAmountReceived] = useState<number | null>(null);
  const [customerEdit, setCustomerEdit] = useState<{id:string; text:string} | null>(null);
  const [tableDraft, setTableDraft] = useState('Bàn 1');
  const [notesEdit, setNotesEdit] = useState<{id:string; text:string} | null>(null);
  const [isProductModalOpen, setIsProductModalOpen] = useState(false);
  const [productToEdit, setProductToEdit] = useState<CatalogProduct | null>(null);
  const [isHistoryModalOpen, setIsHistoryModalOpen] = useState(false);
  const [completedOrder, setCompletedOrder] = useState<ReturnType<typeof receiptData> | null>(null);
  const [isVietQRModalOpen, setIsVietQRModalOpen] = useState(false);
  const [showItemNotesId, setShowItemNotesId] = useState<string | null>(null);
  const catalog = useRead<Page<CatalogProduct>>('/products', {
    available:'true', category:selectedCategory, q:useDebounce(searchQuery), page:String(page),
  }, true, 10000);
  const categoryList = useRead<Page<Category>>('/categories', {active:'true',page:String(categoryPage)});
  const categories = [{code:'', name:'Tất cả món'}, ...(categoryList.data?.items ?? [])];
  const filteredProducts = catalog.isSuccess ? catalog.data.items : [];
  const paymentMethod = order?.paymentMethod || method;
  const subtotal = order?.subtotal ?? 0;
  const discountPercent = order?.discountPercent ?? 0;
  const discountAmount = order?.discountAmount ?? 0;
  const totalAmount = order?.total ?? 0;
  const currentReceived = amountReceived ?? totalAmount;
  const changeAmount = pos.detail.data?.payment?.changeAmount ?? Math.max(0, currentReceived - totalAmount);
  const tableNumber = order?.tableLabel ?? tableDraft;
  const customerName = customerEdit && customerEdit.id === orderId ? customerEdit.text : order?.customerName ?? '';
  const payment = pos.detail.data?.payment ?? null;
  const paid = order?.status === 'PAID' || order?.status === 'COMPLETED';
  const pending = order?.status === 'PENDING_PAYMENT';
  const settledRecovery = !!((paid && (pos.pendingCheckout || pos.pendingConfirm)) || (pending && pos.pendingCheckout));

  function selectOrder(id: string) {
    pos.selectOrder(id);
    setAmountReceived(null);
    setCustomerEdit(null);
    setNotesEdit(null);
    setShowItemNotesId(null);
    setIsVietQRModalOpen(false);
  }
  async function handleProceedCheckout() {
    const result = await pos.checkout(paymentMethod, currentReceived);
    if (result?.order.status === 'PENDING_PAYMENT') setIsVietQRModalOpen(true);
    if (result?.order.status === 'PAID') setCompletedOrder(receiptData(result));
  }
  async function confirmTransfer() {
    const result = await pos.confirm();
    if (result?.order.status === 'PAID') {
      setIsVietQRModalOpen(false);
      setCompletedOrder(receiptData(result));
    }
  }
  const canManageProducts = hasPermission('POS_PRODUCT_MANAGE');

  return (
    <div className="pos-page flex flex-col gap-5">
      {/* Top Banner with Active Shift Notice */}
      <div className="flex flex-col xl:flex-row xl:items-center justify-between gap-[var(--component-gap)]">
        <div className="flex items-center gap-3">
          <div className="p-2 rounded-lg bg-emerald-500/10 text-success">
            <Coffee className="w-5 h-5" />
          </div>
          <div>
            <h1 className="page-title text-2xl font-semibold text-content flex items-center gap-2">
              Quầy bán hàng

            </h1>
            <div className="text-xs text-muted flex items-center gap-3 mt-0.5">
              {activeShift ? (
                <span className="flex items-center gap-1 text-success">
                  <span className="w-2 h-2 rounded-full bg-emerald-400" />
                  {activeShift.templateName} (Thu ngân: {activeShift.cashierName})
                </span>
              ) : (
                <span className="text-warning flex items-center gap-1">
                  <AlertCircle className="w-3.5 h-3.5" /> Chưa mở ca làm việc chính thức
                </span>
              )}
            </div>
          </div>
        </div>

        <div className="flex items-center gap-2">
          {canManageProducts && (
            <Button
              variant="outline"
              size="sm"
              leftIcon={<Plus className="w-4 h-4" />}
              onClick={() => {
                setProductToEdit(null);
                setIsProductModalOpen(true);
              }}
            >
              Quản lý món và kho
            </Button>
          )}
          <Button
            variant="secondary"
            size="sm"
            leftIcon={<Receipt className="w-4 h-4" />}
            onClick={() => setIsHistoryModalOpen(true)}
          >
            Lịch Sử Hóa Đơn
          </Button>
        </div>
      </div>

      {/* Product catalog and checkout workspace */}
      <div className="pos-workspace">
        <div className="pos-catalog flex flex-col gap-3">
        {/* Category filters */}
        <div className="pos-categories">
          
          {categories.map((cat) => {
            const isSelected = selectedCategory === cat.code;
            return (
              <button
                key={cat.code}
                onClick={() => {setSelectedCategory(cat.code);setPage(0);}}
                aria-pressed={isSelected}
                className={`pos-category flex items-center justify-between gap-3 px-3 py-[var(--control-padding-y)] rounded-lg text-xs font-medium transition-colors whitespace-nowrap text-left ${
                  isSelected
                    ? 'font-semibold'
                    : 'text-secondary hover:bg-raised/80 hover:text-content'
                }`}
              >
                <div className="flex items-center gap-2">
                  <span aria-hidden="true">{cat.code ? <Coffee className="w-4 h-4" /> : <LayoutGrid className="w-4 h-4" />}</span>
                  <span>{cat.name}</span>
                </div>

              </button>
            );
          })}
        </div>

        {/* Search and product catalog */}
        <div className="flex flex-col gap-[var(--component-gap)] min-w-0">
          {/* Search bar */}
          <div className="relative shrink-0">
            <Input
              aria-label="Tìm món theo tên hoặc mã sản phẩm"
              placeholder="Tìm món theo tên hoặc mã sản phẩm..."
              value={searchQuery}
              onChange={(e) => {setSearchQuery(e.target.value);setPage(0);}}
              leftIcon={<Search className="w-4 h-4" />}
            />
          </div>

          {categoryList.error && <p role="alert">{posError(categoryList.error)}</p>}
          {(categoryPage>0 || (categoryList.data?.totalElements ?? 0)>20) && <div className="flex gap-2">
            <Button disabled={!categoryPage} onClick={()=>setCategoryPage(categoryPage-1)}>Danh mục trước</Button>
            <Button disabled={(categoryPage+1)*20 >= (categoryList.data?.totalElements ?? 0)} onClick={()=>setCategoryPage(categoryPage+1)}>Danh mục sau</Button>
          </div>}
          {/* Product cards grid */}
          <div className="pos-products">
            {filteredProducts.length === 0 ? (
              <div role="status" className="col-span-full py-16 text-center text-muted text-xs">
                {catalog.isPending ? 'Đang tải thực đơn…' : catalog.error ? posError(catalog.error) : 'Không tìm thấy món nào trong danh mục này.'}
              </div>
            ) : (
              filteredProducts.map((product) => {
                const inCart = cart.find((i) => i.productId === product.id);

                return (
                  <div
                    key={product.id}
                    className="pos-product group flex flex-col justify-between"
                  >
                    <button type="button" aria-label={`Thêm ${product.name} vào đơn hàng`} disabled={!editable || product.stock === 0} onClick={() => pos.add(product, {customerName, tableLabel:tableNumber})} className="absolute inset-0 z-[1] rounded-xl focus-visible:outline-offset-[-4px]" />
                    {/* Badge if item is in cart */}
                    {inCart && (
                      <span className="absolute top-2 right-2 z-10 w-6 h-6 rounded-full bg-emerald-500 text-slate-950 font-bold text-xs flex items-center justify-center shadow-md animate-fade-in">
                        {inCart.quantity}
                      </span>
                    )}

                    {/* Edit button */}
                    {canManageProducts && (
                      <button
                        onClick={(e) => {e.stopPropagation();setProductToEdit(product);setIsProductModalOpen(true);}}
                        className="product-edit absolute top-2 left-2 z-10 min-w-9 min-h-9 flex items-center justify-center p-1.5 rounded-lg bg-black/60 text-white hover:text-white hover:bg-black/90 opacity-0 group-hover:opacity-100 transition-opacity"
                        title="Chỉnh sửa sản phẩm"
                        aria-label={`Chỉnh sửa ${product.name}`}
                      >
                        <Edit2 className="w-3.5 h-3.5" />
                      </button>
                    )}

                    {/* Product Image */}
                    <div className="relative aspect-[3/2] rounded-xl overflow-hidden mb-2.5 bg-field">
                      <img
                        src={product.imageUrl || 'https://images.unsplash.com/photo-1514432324607-a09d9b4aefdd?w=300'}
                        alt={product.name}
                        className="w-full h-full object-cover  transition-transform duration-300"
                        loading="lazy"
                      />
                      <div className="absolute inset-0 bg-gradient-to-t from-slate-950/70 via-transparent to-transparent" />
                      <span className="absolute bottom-1.5 left-2 font-mono text-[10px] text-secondary font-bold bg-field/80 px-1.5 py-0.5 rounded">
                        {product.code}
                      </span>
                    </div>

                    {/* Product Name & Price */}
                    <div>
                      <h4 className="font-semibold text-content text-xs sm:text-sm line-clamp-2 leading-snug group-hover:text-success transition-colors">
                        {product.name}
                      </h4>
                      <div className="mt-2 flex flex-wrap items-baseline justify-between gap-1">
                        <span className="text-success font-bold text-xs sm:text-sm">
                          {formatVND(product.price)}
                        </span>
                        <span className="text-[10px] text-muted">
                          {product.stock === null ? 'Không theo dõi tồn kho' : product.stock === 0 ? 'Hết hàng' : 'Kho: ' + product.stock}
                        </span>
                      </div>
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </div>

          {(page>0 || (catalog.data?.totalElements ?? 0)>20) && <div className="flex gap-2">
            <Button disabled={!page} onClick={()=>setPage(page-1)}>Trước</Button>
            <Button disabled={(page+1)*20 >= (catalog.data?.totalElements ?? 0)} onClick={()=>setPage(page+1)}>Sau</Button>
          </div>}
        </div>
        {/* Sticky order summary and checkout */}
        <div className="pos-cart flex flex-col gap-[var(--component-gap)]">
          {/* Cart Header & Customer Inputs */}
          <div className="space-y-3 pb-3 border-b border-line shrink-0">
            <div className="flex items-center justify-between">
              <h3 className="font-bold text-content text-sm flex items-center gap-2">
                <ShoppingBag className="w-4 h-4 text-success" />
                Đơn Hàng Hiện Tại
                {cart.length > 0 && (
                  <span className="text-xs text-success">({cart.reduce((s, i) => s + i.quantity, 0)} món)</span>
                )}
              </h3>
              {order?.status === 'DRAFT' && hasPermission('POS_CANCEL') && (
                <button
                  disabled={!editable} onClick={() => pos.command('/cancel','POST',{})}
                  className="text-xs text-danger hover:text-danger flex items-center gap-1"
                >
                  <Trash2 className="w-3.5 h-3.5" /> Xóa tất cả
                </button>
              )}
            </div>

            {/* Table & Customer Inputs */}
            <div className="grid grid-cols-2 gap-2 text-xs">
              <div>
                <label htmlFor="pos-table" className="block text-xs text-muted mb-1">Vị trí bàn</label>
                <select
                  id="pos-table"
                  value={tableNumber}
                  disabled={!editable} onChange={(e) => orderId ? pos.command('','PATCH',{tableLabel:e.target.value}) : setTableDraft(e.target.value)}
                  className="w-full bg-field border border-line-strong rounded-lg p-1.5 text-content text-xs focus:outline-none focus:border-emerald-500"
                >
                  {order?.tableLabel && !["Bàn 1","Bàn 2","Bàn 3","Bàn Poker 1","Bàn Poker 2","Bàn VIP 1","Quầy Bar","Mang Về"].includes(order.tableLabel) && <option value={order.tableLabel}>{order.tableLabel}</option>}
                  <option value="Bàn 1">Bàn Cafe 1</option>
                  <option value="Bàn 2">Bàn Cafe 2</option>
                  <option value="Bàn 3">Bàn Cafe 3</option>
                  <option value="Bàn Poker 1">Bàn Poker 1</option>
                  <option value="Bàn Poker 2">Bàn Poker 2</option>
                  <option value="Bàn VIP 1">Bàn VIP 1</option>
                  <option value="Quầy Bar">Quầy Bar</option>
                  <option value="Mang Về">Mang Về (Take away)</option>
                </select>
              </div>

              <div>
                <label htmlFor="pos-customer" className="block text-xs text-muted mb-1">Tên khách</label>
                <input
                  type="text"
                  id="pos-customer"
                  placeholder="Khách vãng lai..."
                  value={customerName}
                  disabled={!editable} maxLength={150}
                  onChange={(e) => setCustomerEdit({id:orderId,text:e.target.value})}
                  onBlur={() => {
                    if (orderId && customerEdit?.id === orderId && customerName !== order?.customerName) {
                      void pos.command('','PATCH',{customerName}).then(() => setCustomerEdit(null));
                    }
                  }}
                  className="w-full bg-field border border-line-strong rounded-lg p-1.5 text-content text-xs focus:outline-none focus:border-emerald-500"
                />
              </div>
            </div>
          </div>

          {/* Cart Items List */}
          <div className="max-h-[360px] overflow-y-auto py-2 space-y-3 min-h-[140px]">
            {cart.length === 0 ? (
              <div className="h-full flex flex-col items-center justify-center text-center p-[var(--card-padding)] text-muted space-y-2">
                <Coffee className="w-10 h-10 text-muted" />
                <p className="text-xs">Chưa có món nào được chọn</p>
                <p className="text-[11px] text-muted">Nhấn vào các món bên menu để thêm vào đơn hàng</p>
              </div>
            ) : (
              cart.map((item) => (
                <div
                  key={item.id}
                  className="bg-field/90 border border-line rounded-xl p-2.5 text-xs space-y-1.5"
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex-1">
                      <div className="font-semibold text-content">{item.productName}</div>
                      <div className="text-[11px] text-muted">
                        {formatVND(item.unitPrice)} x {item.quantity} ={' '}
                        <strong className="text-success font-bold">
                          {formatVND(item.lineTotal)}
                        </strong>
                      </div>
                    </div>

                    {/* Quantity controls */}
                    <div className="flex items-center gap-1 bg-raised rounded-lg p-0.5 border border-line-strong shrink-0">
                      <button
                        aria-label={`Giảm số lượng ${item.productName}`}
                        disabled={!editable} onClick={() => item.quantity===1 ? pos.command('/items/'+item.id,'DELETE') : pos.command('/items/'+item.id,'PATCH',{quantity:item.quantity-1})}
                        className="p-1 text-secondary hover:text-content hover:bg-raised rounded"
                      >
                        <Minus className="w-3 h-3" />
                      </button>
                      <span className="w-6 text-center font-bold text-content text-xs">
                        {item.quantity}
                      </span>
                      <button
                        aria-label={`Tăng số lượng ${item.productName}`}
                        disabled={!editable} onClick={() => pos.command('/items/'+item.id,'PATCH',{quantity:item.quantity+1})}
                        className="p-1 text-secondary hover:text-content hover:bg-raised rounded"
                      >
                        <Plus className="w-3 h-3" />
                      </button>
                    </div>
                  </div>

                  {/* Item note input toggle */}
                  <div className="flex items-center justify-between text-[11px] pt-1 border-t border-line/60">
                    <button
                      onClick={() =>
                        setShowItemNotesId(showItemNotesId === item.id ? null : item.id)
                      }
                      className="text-muted hover:text-success flex items-center gap-1"
                    >
                      <FileText className="w-3 h-3" />
                      {item.notes ? item.notes : '+ Ghi chú món'}
                    </button>
                    <button
                      aria-label={`Xóa ${item.productName} khỏi đơn`}
                      disabled={!editable} onClick={() => pos.command('/items/'+item.id,'DELETE')}
                      className="text-muted hover:text-danger"
                    >
                      <Trash2 className="w-3 h-3" />
                    </button>
                  </div>

                  {showItemNotesId === item.id && (
                    <input
                      type="text"
                      aria-label={`Ghi chú cho ${item.productName}`}
                      placeholder="Ít đá, không đường, ít ngọt..."
                      disabled={!editable} maxLength={500}
                      value={notesEdit?.id === item.id ? notesEdit.text : item.notes || ''}
                      onChange={e=>setNotesEdit({id:item.id,text:e.target.value})}
                      onBlur={()=>{
                        if(notesEdit?.id===item.id && notesEdit.text.trim()) void pos.command('/items/'+item.id,'PATCH',{notes:notesEdit.text});
                        setNotesEdit(null);
                      }}
                      className="w-full bg-field border border-line-strong rounded px-2 py-1 text-[11px] text-content focus:outline-none focus:border-emerald-500"
                      autoFocus
                    />
                  )}
                </div>
              ))
            )}
          </div>

          {/* Cart Financial Summary & Checkout Options */}
          <div className="pt-3 border-t border-line space-y-3 shrink-0">
            {/* Discount selector */}
            <div className="flex items-center justify-between text-xs">
              <span className="text-muted flex items-center gap-1">
                <Percent className="w-3.5 h-3.5 text-warning" /> Giảm giá hội viên (%):
              </span>
              <div className="flex items-center gap-1">
                {(hasPermission('POS_DISCOUNT') ? [0,5,10,15,20] : [0,5,10,15]).map((pct) => (
                  <button
                    key={pct}
                    aria-pressed={discountPercent === pct}
                    disabled={!orderId || !editable} onClick={() => pos.command('','PATCH',{discountPercent:pct})}
                    className={`px-2 py-0.5 rounded text-[11px] font-semibold ${
                      discountPercent === pct
                        ? 'bg-amber-500 text-slate-950'
                        : 'bg-raised text-muted hover:text-content'
                    }`}
                  >
                    {pct}%
                  </button>
                ))}
              </div>
            </div>

            {/* Calculations Breakdown */}
            <div className="space-y-1 text-xs text-secondary">
              <div className="flex justify-between">
                <span className="text-muted">Tạm tính hàng:</span>
                <span>{formatVND(subtotal)}</span>
              </div>
              {discountAmount > 0 && (
                <div className="flex justify-between text-success">
                  <span>Giảm trừ:</span>
                  <span>-{formatVND(discountAmount)}</span>
                </div>
              )}
              <div className="flex justify-between items-baseline pt-1 border-t border-line">
                <span className="text-sm font-bold text-content">Tổng Phải Thu:</span>
                <span className="text-2xl font-semibold text-success">{formatVND(totalAmount)}</span>
              </div>
            </div>

            {/* Payment Method Switcher */}
            <div className="grid grid-cols-2 gap-2 text-xs">
              <button
                type="button"
                aria-pressed={paymentMethod === 'CASH'}
                disabled={!editable} onClick={() => setPaymentMethod('CASH')}
                className={`py-2 px-3 rounded-xl flex items-center justify-center gap-1.5 font-semibold transition-all ${
                  paymentMethod === 'CASH'
                    ? 'bg-emerald-700 text-white shadow-md'
                    : 'bg-raised/80 text-muted hover:text-content'
                }`}
              >
                <Banknote className="w-4 h-4" />
                <span>Tiền Mặt</span>
              </button>

              <button
                type="button"
                aria-pressed={paymentMethod === 'BANK_TRANSFER'}
                disabled={!editable} onClick={() => setPaymentMethod('BANK_TRANSFER')}
                className={`py-2 px-3 rounded-xl flex items-center justify-center gap-1.5 font-semibold transition-all ${
                  paymentMethod === 'BANK_TRANSFER'
                    ? 'bg-amber-500 text-slate-950 font-bold shadow-md'
                    : 'bg-raised/80 text-muted hover:text-content'
                }`}
              >
                <QrCode className="w-4 h-4" />
                <span>Chuyển khoản</span>
              </button>
            </div>

            {/* Quick Cash Buttons if CASH */}
            {paymentMethod === 'CASH' && cart.length > 0 && (
              <div className="space-y-1.5 bg-field/60 p-2.5 rounded-xl border border-line text-xs">
                <div className="flex justify-between items-center text-[11px] text-muted">
                  <span>Khách đưa:</span>
                  <Input aria-label="Tiền khách đưa" type="number" min={0} step={1} disabled={!editable}
                    value={payment?.amountReceived ?? amountReceived ?? ''} placeholder={String(totalAmount)}
                    onChange={e=>setAmountReceived(e.target.value ? e.target.valueAsNumber : null)}/>
                  <div className="flex gap-1">
                    {[totalAmount, 100000, 200000, 500000].map((amt, idx) => {
                      if (idx > 0 && amt < totalAmount) return null;
                      return (
                        <button
                          key={idx}
                          type="button"
                          disabled={!editable} onClick={() => setAmountReceived(amt)}
                          className="px-1.5 py-0.5 rounded bg-raised text-[10px] text-secondary hover:bg-raised"
                        >
                          {amt === totalAmount ? 'Vừa đủ' : `${amt / 1000}k`}
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div className="flex justify-between items-center pt-1 border-t border-line/60">
                  <span className="text-muted">{paid ? 'Tiền thối lại' : 'Tiền thối lại dự kiến'}</span>
                  <span className="font-bold text-success">{formatVND(changeAmount)}</span>
                </div>
              </div>
            )}

            {order && <p role="status">{order.number} · {paid ? 'Đã thanh toán' : pending ? 'Chờ thanh toán' : order.status === 'DRAFT' ? 'Đơn nháp' : 'Đã hủy'}</p>}
            {(pos.error || pos.detail.error || pos.shift.error) && <p role="alert" className="text-danger">{pos.error || posError(pos.detail.error || pos.shift.error)}</p>}
            {!activeShift && !pos.shift.isPending && <p className="text-warning">Cần có ca mở để thanh toán.</p>}
            {settledRecovery && <p role="status">Đã đối chiếu với máy chủ. Xem kết quả theo trạng thái của đơn.</p>}
            {pos.awaiting && <p role="status">Đang xác minh giao dịch. Kiểm tra lại trước khi gửi lại yêu cầu đã lưu.</p>}
            <div className="flex flex-wrap gap-2">
              {order?.status === 'DRAFT' && <Button disabled={!editable || !cart.length} onClick={()=>pos.command('/refresh-prices','POST',{})}>Làm mới giá</Button>}
              {orderId && <Button variant="secondary" disabled={busy} onClick={()=>selectOrder('')}>Đơn mới</Button>}
              {orderId && <Button variant="secondary" disabled={busy} onClick={()=>pos.detail.refetch()}>Kiểm tra trạng thái</Button>}
              {paid && pos.detail.data && <Button onClick={()=>setCompletedOrder(receiptData(pos.detail.data!))}>Xem hóa đơn</Button>}
              {pending && <Button onClick={()=>setIsVietQRModalOpen(true)}>Xem chuyển khoản</Button>}
            </div>
            {order?.status === 'DRAFT' && <Button variant="emerald" size="lg" className="w-full font-bold shadow-lg shadow-emerald-950/60"
              disabled={!cart.length || busy || (!activeShift && !pos.pendingCheckout) || (paymentMethod === 'CASH' && !pos.pendingCheckout && (!Number.isSafeInteger(currentReceived) || currentReceived < totalAmount))}
              onClick={handleProceedCheckout}>
              {pos.pendingCheckout ? 'Gửi lại yêu cầu thanh toán' : paymentMethod === 'BANK_TRANSFER' ? 'Tạo yêu cầu chuyển khoản' : 'Thanh Toán & In Hóa Đơn'}
            </Button>}
          </div>
        </div>
      </div>

      {/* Product Management Modal */}
      {isProductModalOpen && canManageProducts && <CoreManager resources={['products','categories','inventory','inventory/transactions']} initialSearch={productToEdit?.code} onClose={()=>setIsProductModalOpen(false)}/>}

      <OrderHistoryModal isOpen={isHistoryModalOpen} onClose={() => setIsHistoryModalOpen(false)}
        onSelect={(id)=>{selectOrder(id);setIsHistoryModalOpen(false);}}/>
      <ReceiptModal isOpen={!!completedOrder} onClose={()=>setCompletedOrder(null)} order={completedOrder}/>
      <VietQRModal isOpen={isVietQRModalOpen && !!pending} onClose={()=>setIsVietQRModalOpen(false)}
        payment={payment} onConfirm={confirmTransfer} busy={busy} error={pos.error}
        canConfirm={hasPermission('PAYMENT_CONFIRM')}/>
    </div>
  );
};
