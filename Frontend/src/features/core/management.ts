export type Resource = 'players' | 'products' | 'categories' | 'inventory' | 'inventory/transactions' | 'tables';
export type Row = Record<string, string | number | boolean | null>;
export const labels: Record<string,string> = {
 players:'Hội viên', products:'Sản phẩm', categories:'Danh mục', inventory:'Tồn kho', 'inventory/transactions':'Lịch sử kho', tables:'Bàn Poker',
 id:'ID', userId:'ID tài khoản PLAYER', memberCode:'Mã hội viên', fullName:'Họ và tên', phone:'Điện thoại', balance:'Điểm', active:'Hoạt động',
 code:'Mã', name:'Tên', category:'Mã danh mục', price:'Giá bán', costPrice:'Giá vốn', description:'Mô tả', imageUrl:'URL hình ảnh',
 available:'Đang bán', trackInventory:'Theo dõi tồn kho', stock:'Tồn kho', sortOrder:'Thứ tự', label:'Tên bàn', capacity:'Sức chứa', occupied:'Đang sử dụng',
 operation:'Loại', quantityDelta:'Thay đổi', beforeStock:'Trước', afterStock:'Sau', reason:'Lý do', createdAt:'Thời gian', productId:'ID sản phẩm',
};
interface Definition {columns:string[]; create:string[]; edit:string[]; sorts:string[]; status?:string; remove?:boolean}
export const definitions: Record<Resource,Definition> = {
 players:{columns:['memberCode','fullName','phone','active','balance'],create:['userId'],edit:['fullName','phone','active'],sorts:['fullName','memberCode'],status:'active'},
 categories:{columns:['code','name','sortOrder','active'],create:['code','name','sortOrder'],edit:['name','sortOrder','active'],sorts:['sortOrder','name','code'],status:'active',remove:true},
 products:{columns:['code','name','category','price','stock','available'],create:['code','name','category','price','costPrice','description','imageUrl','available','trackInventory'],edit:['name','category','price','costPrice','description','imageUrl','available'],sorts:['name','code','price','stock'],status:'available',remove:true},
 tables:{columns:['label','capacity','occupied','active'],create:['label','capacity'],edit:['label','capacity','active'],sorts:['label','capacity'],status:'active',remove:true},
 inventory:{columns:['code','name','stock'],create:[],edit:[],sorts:['name','code','stock']},
 'inventory/transactions':{columns:['createdAt','productId','operation','quantityDelta','beforeStock','afterStock','reason'],create:[],edit:[],sorts:['createdAt','quantity']},
};
export function display(key:string, value:Row[string]) {
 if(key==='stock' && value===null) return 'Không theo dõi';
 if(typeof value==='boolean') return value ? 'Có' : 'Không';
 return String(value ?? '—');
}
