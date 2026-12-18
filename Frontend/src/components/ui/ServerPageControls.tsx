import { Button } from './Button';

export function ServerPageControls({page,total,size=20,onPage}:{page:number;total:number;size?:number;onPage:(page:number)=>void}) {
  if (!page && total <= size) return null;
  return <div className="flex items-center gap-3">
    <Button size="sm" disabled={page===0} onClick={()=>onPage(page-1)}>Trước</Button>
    <span>Trang {page+1}</span>
    <Button size="sm" disabled={(page+1)*size>=total} onClick={()=>onPage(page+1)}>Sau</Button>
  </div>;
}
