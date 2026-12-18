import { useWrite } from './core';
export interface PointRequest {
  id:string; code:string; kind:string; status:string; reason:string; sessionId?:string; sessionName?:string;
  requesterId:string; requesterName:string; reviewerName?:string; systemGenerated:boolean;
  totalAmount:number; itemCount:number; createdAt:string; reviewedAt?:string;
}
export interface PointDetail {
  request:PointRequest; reviewNotes?:string;
  items:{id:string;playerId:string;fullName:string;amount:number;topRank?:number;balanceAfter?:number}[];
}
export interface Transaction {
  requestItemId:string;requestCode:string;kind:string;playerId:string;playerName:string;amount:number;
  balanceAfter:number;reviewerName:string;createdAt:string;reason:string;
}
export interface Ranking {
  rank:number; playerId:string; memberCode:string; fullName:string; balance:number; tier:string;
  toursWon:number; totalToursPlayed:number;
}
export interface PlayerPoints {playerId:string;balance:number;tier:string;totalToursPlayed:number;toursWon:number}
export function usePointWrite() {
  return useWrite<PointDetail>(['/point-requests','/point-transactions','/me/point-transactions','/players','/leaderboard','/tournaments'], true,
    ({ path }) => path.endsWith('/approve')
      ? ['/dashboard', '/dashboard/player', '/reports/points', '/reports/players', '/reports/tournaments', '/reports/tournaments/participants']
      : ['/dashboard', '/reports/points', '/reports/tournaments']);
}
