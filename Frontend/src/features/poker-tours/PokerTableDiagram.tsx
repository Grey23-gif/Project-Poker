import type { PointerEvent } from 'react';

export interface DragPlayer { playerId:string; name:string; assignmentId?:string }
export interface DiagramSeat { id:string; playerId:string; playerName:string; seatNumber:number }
export function PokerTableDiagram({label,capacity,active,seats,dragging,busy,onDrag,onSelect,buyCount,tableId}:{
  label:string;capacity:number;active:boolean;seats:DiagramSeat[];dragging:boolean;busy:boolean;tableId:string;
  onDrag:(event:PointerEvent,player:DragPlayer)=>void;onSelect:()=>void;buyCount:(id:string)=>number;
}) {
  const width=Math.max(450,capacity*48);
  const height=Math.max(330,capacity*28);
  return <div className="overflow-x-auto py-2" aria-label={'Sơ đồ '+label}>
    <div className={'relative mx-auto '+(!active && dragging?'opacity-40':'')} style={{width,height}}>
      <button type="button" onClick={onSelect}
        className={'absolute rounded-[50%] border-[8px] shadow-inner text-center '+(active?'border-emerald-800 bg-emerald-700/15 text-content':'border-line-strong bg-surface text-muted')}
        style={{left:65,top:66,width:width-130,height:height-132}}>
        <strong className="block">{label}</strong><span>{seats.length} / {capacity}</span>
      </button>
      {Array.from({length:capacity},(_,index)=>{
        const angle=-Math.PI/2+2*Math.PI*index/capacity;
        const seat=seats.find(s=>s.seatNumber===index+1);
        const valid=active && !seat && !busy;
        return <button type="button" key={index} data-seat-table={valid?tableId:undefined} data-seat-number={valid?index+1:undefined}
          aria-label={'Ghế '+(index+1)+' · '+(seat?.playerName ?? 'Trống')}
          title={seat?.playerName ?? 'Ghế trống'}
          style={{position:'absolute',left:width/2+(width/2-55)*Math.cos(angle),top:height/2+(height/2-35)*Math.sin(angle),
            width:94,minHeight:54,transform:'translate(-50%,-50%)',touchAction:seat?'none':undefined}}
          className={'rounded-xl border-2 p-1 text-xs '+(seat?'bg-surface text-content cursor-grab':valid && dragging?'border-emerald-500 border-dashed bg-emerald-100 text-emerald-950':'border-dashed border-line-strong bg-field text-muted')}
          onPointerDown={event=>{if(seat && !busy && active)onDrag(event,{playerId:seat.playerId,name:seat.playerName,assignmentId:seat.id});}}
          onClick={onSelect}>
          <span className="block font-semibold">Ghế {index+1}</span>
          {seat && <><span className="block truncate">{seat.playerName}</span>{buyCount(seat.playerId)>0 && <span>Buy {buyCount(seat.playerId)}</span>}</>}
        </button>;
      })}
    </div>
  </div>;
}
