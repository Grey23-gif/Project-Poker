import { ProductManagementModal } from '../pos/ProductManagementModal';
import { useState } from 'react';
import { Page, useDebounce, useRead, useWrite } from '../../api/core';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Modal } from '../../components/ui/Modal';
import { useAuthStore } from '../../stores/authStore';
import { definitions, display, labels, type Resource, type Row } from './management';
import { ResourceEditor } from './ResourceEditor';
import { StockEditor } from './StockEditor';

export function CoreManager({resources, onClose, initialSearch=''}:{resources:Resource[];onClose:()=>void;initialSearch?:string}) {
  const [selected,setSelected] = useState<Resource>(resources[0]);
  return <Modal isOpen onClose={onClose} maxWidth="4xl" title={labels[selected]}>
    <div className="flex flex-wrap gap-2 mb-4">{resources.map(resource=><Button key={resource} onClick={()=>setSelected(resource)} variant={resource===selected?'primary':'secondary'}>{labels[resource]}</Button>)}</div>
    <ResourceList key={selected} resource={selected} initialSearch={selected==='products'?initialSearch:''}/>
  </Modal>;
}
function ResourceList({resource,initialSearch}:{resource:Resource;initialSearch:string}) {
  const definition = definitions[resource];
  const {currentUser,hasPermission} = useAuthStore();
  const canWrite = resource==='tables' ? currentUser?.role==='ADMIN' : resource==='players'
    ? currentUser?.role==='ADMIN' && hasPermission('ACCOUNT_MANAGE') : hasPermission('POS_PRODUCT_MANAGE');
  const [search,setSearch] = useState(initialSearch);
  const [page,setPage] = useState(0);
  const [sort,setSort] = useState(definition.sorts[0]+(resource==='inventory/transactions'?',desc':',asc'));
  const [filters,setFilters] = useState<Record<string,string>>({});
  const [selected,setSelected] = useState<string|null>(null);
  const [mode,setMode] = useState<'list'|'create'|'edit'|'detail'|'stock'|'delete'>('list');
  const path = '/'+resource;
  const list = useRead<Page<Row>>(path,{...filters,q:useDebounce(search),sort,page:String(page),size:'20'});
  const detail = useRead<Row>(path+'/'+encodeURIComponent(selected || ''),{},!!selected && ['detail','edit','delete'].includes(mode));
  const remove = useWrite([path,'/inventory']);
  const close = () => {setSelected(null);setMode('list');remove.reset();};
  const filter = (key:string,value:string) => {setFilters({...filters,[key]:value});setPage(0);};
  if (mode==='stock' && selected) return <StockEditor productId={selected} onDone={close}/>;
  if (resource==='products' && (mode==='create' || (mode==='edit' && detail.data))) {
    return <ProductManagementModal productToEdit={mode==='create'?null:detail.data!} onClose={close}/>;
  }
  if (mode==='create') return <ResourceEditor resource={resource} row={null} onDone={close}/>;
  if (mode!=='list') return <div className="space-y-3">
    {detail.isPending && <p>Đang tải…</p>}{detail.error && <p role="alert">{String(detail.error)}</p>}
    {detail.data && (mode==='edit'?<ResourceEditor resource={resource} row={detail.data} onDone={close}/>:
      <><dl>{Object.entries(detail.data).map(([k,v])=><div key={k}><dt className="inline text-muted">{labels[k] || k}: </dt><dd className="inline">{display(k,v)}</dd></div>)}</dl>
      {mode==='delete' && <Button disabled={remove.isPending} onClick={()=>remove.mutate({path:path+'/'+encodeURIComponent(selected!),method:'DELETE'},{onSuccess:close})}>Xác nhận xóa</Button>}</>)}
    {remove.error && <p role="alert">{String(remove.error)}</p>}
    {(mode!=='edit' || !detail.data) && <Button onClick={close}>Quay lại</Button>}
  </div>;
  return <div className="space-y-3">
    <div className="flex flex-wrap items-end gap-2">
      <Input label="Tìm kiếm" value={search} onChange={e=>{setSearch(e.target.value);setPage(0);}}/>
      {definition.status && <select aria-label="Trạng thái" value={filters[definition.status] || ''} onChange={e=>filter(definition.status!,e.target.value)}><option value="">Tất cả</option><option value="true">Hoạt động</option><option value="false">Ngừng hoạt động</option></select>}
      {resource==='products' && <Input label="Lọc theo mã danh mục" value={filters.category || ''} onChange={e=>filter('category',e.target.value)}/>}
      {['inventory','products'].includes(resource) && <Input label="Tồn kho tối đa" type="number" value={filters.maxStock || ''} onChange={e=>filter('maxStock',e.target.value)}/>}
      {resource==='inventory/transactions' && <><Input label="ID sản phẩm" value={filters.productId || ''} onChange={e=>filter('productId',e.target.value)}/><select aria-label="Lọc giao dịch" value={filters.operation || ''} onChange={e=>filter('operation',e.target.value)}><option value="">Tất cả</option><option>RECEIPT</option><option>ADJUSTMENT</option></select></>}
      <select aria-label="Sắp xếp" value={sort} onChange={e=>{setSort(e.target.value);setPage(0);}}>{definition.sorts.flatMap(k=>['asc','desc'].map(dir=><option key={k+dir} value={k+','+dir}>{labels[k] || k} {dir==='asc'?'↑':'↓'}</option>))}</select>
      {canWrite && definition.create.length>0 && <Button onClick={()=>setMode('create')}>Thêm mới</Button>}
    </div>
    {list.isPending && <p role="status">Đang tải…</p>}{list.error && <p role="alert">{String(list.error)}</p>}
    {list.isSuccess && <div className="overflow-x-auto"><table className="w-full text-xs text-left"><thead><tr>{definition.columns.map(k=><th className="p-2" key={k}>{labels[k]}</th>)}<th/></tr></thead><tbody>
      {list.data.items.map(row=>{
        const id = String(row.id ?? row.code);
        const open = (action:typeof mode | 'edit'|'delete'|'detail'|'stock')=>{setSelected(id);setMode(action);};
        return <tr key={id} className="border-t border-line">{definition.columns.map(k=><td className="p-2" key={k}>{display(k,row[k])}</td>)}<td>
          {definition.edit.length>0 && <Button size="sm" onClick={()=>open('detail')}>Chi tiết</Button>}
          {canWrite && definition.edit.length>0 && <Button size="sm" onClick={()=>open('edit')}>Sửa</Button>}
          {canWrite && definition.remove && <Button size="sm" onClick={()=>open('delete')}>Xóa</Button>}
          {canWrite && resource==='inventory' && <Button size="sm" onClick={()=>open('stock')}>Giao dịch</Button>}
        </td></tr>;
      })}</tbody></table>{!list.data.items.length && <p>Không có kết quả.</p>}</div>}
    <div className="flex items-center gap-2"><Button disabled={!page} onClick={()=>setPage(page-1)}>Trước</Button>{page+1}<Button disabled={(page+1)*20 >= (list.data?.totalElements || 0)} onClick={()=>setPage(page+1)}>Sau</Button></div>
  </div>;
}
