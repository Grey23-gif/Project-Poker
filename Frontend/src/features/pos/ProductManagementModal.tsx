import React, { useState } from 'react';
import { Modal } from '../../components/ui/Modal';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { useDebounce, useRead, useWrite, type Page } from '../../api/core';
import type { Row } from '../core/management';

export function ProductManagementModal({productToEdit,onClose}:{productToEdit:Row|null;onClose:()=>void}) {
  const text = (key:string) => String(productToEdit?.[key] ?? '');
  const [code,setCode] = useState(text('code'));
  const [name,setName] = useState(text('name'));
  const [category,setCategory] = useState(text('category'));
  const [price,setPrice] = useState(text('price'));
  const [costPrice,setCostPrice] = useState(text('costPrice'));
  const [description,setDescription] = useState(text('description'));
  const [image,setImage] = useState(text('imageUrl'));
  const [track,setTrack] = useState(true);
  const [available,setAvailable] = useState(productToEdit?.available !== false);
  const [categorySearch,setCategorySearch] = useState('');
  const [categoryPage,setCategoryPage] = useState(0);
  const categories = useRead<Page<{code:string;name:string}>>('/categories',{active:'true',q:useDebounce(categorySearch),page:String(categoryPage),size:'20'});
  const save = useWrite(['/products','/inventory']);
  const error = save.error || categories.error;
  async function handleSubmit(event:React.FormEvent) {
    event.preventDefault();
    const fields = { name, price:Number(price), costPrice:costPrice ? Number(costPrice) : undefined, description,imageUrl:image,available,
      category:productToEdit && productToEdit.category===category ? undefined : category };
    save.mutate(productToEdit ? {path:'/products/'+productToEdit.id,method:'PATCH',body:fields} :
      {path:'/products',method:'POST',body:{...fields,code,trackInventory:track}}, {onSuccess:onClose});
  }
  return (
    <Modal isOpen onClose={onClose} maxWidth="md" title={productToEdit ? 'Chỉnh Sửa Sản Phẩm Cafe' : 'Thêm Món Mới Vào Menu Cafe'}>
      <form onSubmit={handleSubmit} className="space-y-4">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-[var(--component-gap)]">
          <Input
            label="Mã sản phẩm (SKU)"
            required disabled={!!productToEdit} value={code}
            onChange={(e) => setCode(e.target.value)}
            placeholder="CF-01, TEA-02..."
          />
          <Select
            label="Danh mục món"
            value={category}
            required onChange={(e) => setCategory(e.target.value)}
          >
            <option value="">Chọn danh mục</option>
            {category && !categories.data?.items.some(c=>c.code===category) && <option value={category}>{category}</option>}
            {categories.data?.items.map(c=><option key={c.code} value={c.code}>{c.name}</option>)}
          </Select>
        </div>

        <Input label="Tìm danh mục" value={categorySearch} onChange={e=>{setCategorySearch(e.target.value);setCategoryPage(0);}}/>
        {(categoryPage>0 || (categories.data?.totalElements || 0)>20) && <div>
          <Button type="button" disabled={!categoryPage} onClick={()=>setCategoryPage(categoryPage-1)}>Trước</Button>
          <Button type="button" disabled={(categoryPage+1)*20 >= (categories.data?.totalElements || 0)} onClick={()=>setCategoryPage(categoryPage+1)}>Sau</Button>
        </div>}
        <Input required
          label="Tên sản phẩm *"
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="Cà phê Muối, Bạc Xỉu, Khô Bò..."
        />

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-[var(--component-gap)]">
          <Input
            label="Giá bán (VND) *"
            type="number"
            required min={0} step={1} value={price}
            onChange={(e) => setPrice(e.target.value)}
            placeholder="35000"
          />
          <Input
            label="Giá vốn ước tính (VND)"
            type="number"
            min={0} step={1} value={costPrice}
            onChange={(e) => setCostPrice(e.target.value)}
            placeholder="15000"
          />
          {!productToEdit && <label><input type="checkbox" checked={track} onChange={e=>setTrack(e.target.checked)}/> Theo dõi tồn kho</label>}
          <label><input type="checkbox" checked={available} onChange={e=>setAvailable(e.target.checked)}/> Đang bán</label>
        </div>

        <Input
          label="URL hình ảnh món"
          value={image}
          onChange={(e) => setImage(e.target.value)}
          placeholder="https://images.unsplash.com/..."
        />

        <div>
          <label className="block text-xs font-medium text-secondary mb-1.5">Mô tả món</label>
          <textarea
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            className="w-full bg-field border border-line-strong/80 rounded-lg p-2.5 text-xs text-content placeholder-muted focus:outline-none focus:border-emerald-500 focus:ring-1 focus:ring-emerald-500"
            rows={2}
            placeholder="Mô tả hương vị hoặc thành phần..."
          />
        </div>

        {error && <p role="alert" className="text-xs text-danger font-medium">{String(error)}</p>}

        <div className="flex items-center justify-end gap-2 pt-2 border-t border-line">
          <Button variant="secondary" type="button" onClick={onClose}>
            Hủy Bỏ
          </Button>
          <Button variant="primary" type="submit" disabled={save.isPending}>
            {productToEdit ? 'Cập Nhật' : 'Tạo Mới Món'}
          </Button>
        </div>
      </form>
    </Modal>
  );
};

