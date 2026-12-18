import React, {useState,useEffect} from 'react';
import { formatSecondsToMMSS } from '../../utils/formatters';
import { clockAge,type ClockSample } from './clockPresentation';

export function ClockReadout({sample, initial, isBreak, nextBreak, secondary=false, plain=false}:{
  sample?: ClockSample; initial:number; isBreak:boolean; nextBreak?:number; secondary?:boolean; plain?:boolean;
}) {
  const [now,setNow]=useState(performance.now.bind(performance));
  const element=React.useRef<HTMLDivElement>(null);
  useEffect(()=>{
    if (sample?.state.clockStatus!=='RUNNING') return;
    const tick=()=>setNow(performance.now());
    tick();
    const timer=window.setInterval(tick,250);
    document.addEventListener('visibilitychange',tick);
    return ()=>{window.clearInterval(timer);document.removeEventListener('visibilitychange',tick);};
  },[sample?.state.clockStatus]);
  const age=clockAge(sample,now);
  const seconds=Math.max(0,initial-age);
  React.useLayoutEffect(()=>{
    const root=element.current?.closest<HTMLElement>('.tournament-clock');
    if(root)root.dataset.clockSeconds=String(seconds);
  },[seconds]);
  if(plain)return <>{formatSecondsToMMSS(seconds)}</>;
  if(secondary) {
    if(!isBreak && nextBreak===undefined)return <>--:--</>;
    const time=isBreak?seconds:Math.max(0,nextBreak!-age);
    return <>{!isBreak && time>=3600 ? Math.floor(time/3600)+':'+formatSecondsToMMSS(time%3600) : formatSecondsToMMSS(time)}</>;
  }
  return <div ref={element} className={`clock-display font-mono font-semibold ${isBreak ? 'text-warning' : seconds<=60 && seconds>0 ? 'text-danger animate-pulse' : 'text-content'}`}>
    {formatSecondsToMMSS(seconds)}
  </div>;
}

