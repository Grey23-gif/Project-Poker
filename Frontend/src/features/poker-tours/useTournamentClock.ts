import { useCallback, useEffect, useRef, useState } from 'react';
import { useQuery, useMutation } from '@tanstack/react-query';
import { api, queryClient } from '../../api/client';
import { useAuthStore } from '../../stores/authStore';
import { terminal, tourError, type ClockState } from '../../api/tournaments';

import { newestClock, type ClockSample } from './clockPresentation';
export function useTournamentClock(id:string, initial?:ClockState) {
  const user=useAuthStore(s=>s.currentUser?.id);
  const allowed=useAuthStore(s=>s.permissions.includes('TOUR_OPERATE'));
  const key=['core',user,'/tournaments/'+id+'/clock',{}] as const;
  function accept(state:ClockState):ClockSample {
    return newestClock(queryClient.getQueryData<ClockSample>(key),{state,received:performance.now()});
  }
  const query=useQuery({queryKey:key,enabled:!!id && !!user,
    queryFn:async ({signal})=>accept(await api<ClockState>(key[2],{signal})),
    structuralSharing: (oldSample, newSample) => newestClock(oldSample as ClockSample | undefined, newSample as ClockSample),
    refetchInterval: q=> {
      const state=q.state.data?.state;
      return state && terminal(state.sessionStatus) ? false : state?.clockStatus==='RUNNING'?4000:5000;
    }});
  const mutation=useMutation({
    mutationFn:(input:{command:string;version:number})=>api<ClockState>(key[2]+'/'+input.command,{
      method:'POST',body:JSON.stringify({version:input.version}),
    }),
    onSuccess:state=>queryClient.setQueryData(key,accept(state)),
    onSettled:async ()=>{
      await queryClient.invalidateQueries({predicate:({queryKey})=>queryKey[0]==='core' && queryKey[1]===user &&
        (queryKey[2]==='/tournaments' || String(queryKey[2]).startsWith('/tournaments/'+id))});
    },
  });
  const [online,setOnline]=useState(()=>navigator.onLine);
  const state=query.data?.state ?? initial;
  const refetch=query.refetch;
  useEffect(()=>{
    function visible() {
      if(!document.hidden) {
        void refetch();
      }
    }
    function reconnect() {setOnline(true);visible();}
    function disconnect() {setOnline(false);}
    if(!id) return;
    document.addEventListener('visibilitychange',visible);
    window.addEventListener('online',reconnect);
    window.addEventListener('offline',disconnect);
    return ()=>{
      document.removeEventListener('visibilitychange',visible);
      window.removeEventListener('online',reconnect);
      window.removeEventListener('offline',disconnect);
    };
  },[id,refetch]);
  const boundary=useRef('');
  useEffect(()=>{
    const sample=query.data;
    if (!sample || sample.state.clockStatus!=='RUNNING') return;
    const marker=id+':'+sample.state.version+':'+sample.state.stageIndex;
    if (boundary.current===marker) return;
    const delay=sample.received + sample.state.remainingSeconds*1000 - performance.now();
    const timer=window.setTimeout(()=>{
      boundary.current=marker;
      void refetch();
    },Math.max(0,delay));
    return ()=>window.clearTimeout(timer);
  },[id,query.data,refetch]);
  const actionLock=useRef(false);
  const mutate=mutation.mutateAsync;
  const canControl=!!state && !!query.data && allowed && online && !query.error && !terminal(state.sessionStatus) && !mutation.isPending;
  const command=useCallback(async (name:string)=>{
    if(!state || !canControl || actionLock.current || !useAuthStore.getState().hasPermission('TOUR_OPERATE'))return;
    actionLock.current=true;
    try {await mutate({command:name,version:state.version});} catch { /* Mutation exposes the error. */ }
    finally {actionLock.current=false;}
  },[state,canControl,mutate]);
  return {state,sample:query.data,command,canControl,error:!online ? 'Mất kết nối. Đồng hồ chưa được đồng bộ với máy chủ.' : query.error ? tourError(query.error) :
    mutation.error ? tourError(mutation.error) : '',connected:online && query.isSuccess};
}
