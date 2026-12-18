import { useState } from 'react';
import { Input } from '../../components/ui/Input';
import { Button } from '../../components/ui/Button';
import { useWrite } from '../../api/core';
import { definitions, labels, type Resource, type Row } from './management';

export function ResourceEditor({resource, row, onDone}:{resource:Resource;row:Row|null;onDone:()=>void}) {
  const write = useWrite(['/' + resource, '/inventory', ...(resource === 'players' ? ['/users'] : [])]);
  const fields = row ? definitions[resource].edit : definitions[resource].create;
  const [values,setValues] = useState<Row>(() => ({active:true, available:true, trackInventory:true, ...row}));
  const [error,setError] = useState('');
  async function submit(e:React.FormEvent) {
    e.preventDefault();
    const body = Object.fromEntries(fields.filter(k => values[k] !== undefined && values[k] !== null && values[k] !== '').map(k => [k,values[k]]));
    try {
      await write.mutateAsync({path:'/'+resource+(row ? '/'+encodeURIComponent(String(row.id ?? row.code)) : ''), method:row?'PATCH':'POST',body});
      onDone();
    } catch(cause) { setError(String(cause)); }
  }
  return <form onSubmit={submit} className="space-y-4">
    <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">{fields.map(key => {
      if(['available','active','trackInventory'].includes(key)) return <label key={key}><input type="checkbox" checked={!!values[key]} onChange={e=>setValues({...values,[key]:e.target.checked})}/> {labels[key]}</label>;
      const numeric = ['price','costPrice','capacity','sortOrder'].includes(key);
      return <Input key={key} label={labels[key]} type={numeric?'number':'text'} min={key==='capacity'?1:0} step={numeric?1:undefined}
        required={['code','name','category','price','capacity','label','userId','fullName'].includes(key)}
        value={String(values[key] ?? '')} onChange={e=>setValues({...values,[key]:numeric && e.target.value!==''?e.target.valueAsNumber:e.target.value})}/>;
    })}</div>
    {error && <p role="alert">{error}</p>}
    <Button type="button" disabled={write.isPending} onClick={onDone}>Quay lại</Button> <Button type="submit" disabled={write.isPending}>Lưu</Button>
  </form>;
}
