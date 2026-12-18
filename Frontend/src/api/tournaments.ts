import { useWrite } from './core';
import { ApiError } from './client';
import type { BlindLevel, Tournament, TourStatus } from '../types/tournament';
import type { TournamentTemplate } from '../types/tournamentTemplate';

export interface Stage {
  id: string; stageType: 'LEVEL' | 'BREAK'; level?: number; durationMinutes: number;
  smallBlind?: number; bigBlind?: number; ante?: number; label?: string;
}
export interface PrizeConfig {
  guaranteedPoints: number; entriesThreshold: number; additionalPointsPerEntry: number;
  positions: {place:number; percentage:number}[];
}
export interface Config {
  buyInPoints?: number; maxPlayers: number; description?: string;
  structure: {startingChips:number; rebuyLimit?:number; lateRegistrationLevel?:number;
    buyInCloseBreakId?:string; registrationEndStageId?:string; stages:Stage[]};
  prizeConfiguration: PrizeConfig;
  background?: {imageUrl?:string; overlayOpacity?:number};
}
export interface TemplateRow {id:string;code:string;name:string;retired:boolean;createdAt:string;version:number}
export interface TemplateDetail extends TemplateRow {configuration:Config}
export interface ClockState {
  sessionId:string; sessionStatus:TourStatus; clockStatus:string; stageIndex:number;
  currentStage:Stage; nextStage:Stage | null; remainingSeconds:number; elapsedSeconds:number;
  nextBreakSeconds:number | null; buyInClosed:boolean; buyInClosedAt:string | null; serverTime:string; version:number;
}
export interface SessionRow {
  id:string; code:string; name:string; status:TourStatus; entries:number; uniquePlayers:number;
  remaining:number; issuedChips:number; totalStack:number; averageStack:number; totalPrizePoints:number;
  archivedAt?:string; startedAt?:string; endedAt?:string; createdAt:string; buyInClosed:boolean; version:number;
}
export interface Participant {
  id:string; sessionId:string; playerId:string; memberCode:string; fullName:string; entryType:'BUY_IN'|'RE_ENTRY';
  initialChips:number; currentChips:number; checkedInAt?:string; eliminatedAt?:string; eliminatedRank?:number;
  seatAssignmentId?:string; tableId?:string; tableLabel?:string; seatNumber?:number;
  createdAt?:string;
}
export interface FinalResults {
  entries:number; uniquePlayers:number; remaining:number; totalStack:number; averageStack:number;
  totalPrizePoints:number; prizeConfiguration:PrizeConfig; finalizedAt:string;
  payouts:{place:number;percentage:number;points:number}[];
  winners:{place:number;playerId:string;fullName:string;points:number}[];
}
export interface SessionDetail {
  session:SessionRow; templateSnapshot:Config; clock:ClockState; finalResults:FinalResults | null;
  participants:Participant[];
  rewardRequest: {requestId:string;code:string;status:string;totalPoints:number} | null;
}
export interface HistoryEvent {id:string;action:string;actorName:string;occurredAt:string}
export interface Member {id:string;memberCode:string;fullName:string;active:boolean;balance:number}
export const terminal = (status:TourStatus) => ['COMPLETED','CANCELLED','FINISHED'].includes(status);
export const stats = (row:SessionRow) => ({entries:row.entries,uniquePlayers:row.uniquePlayers,playersRemaining:row.remaining,totalStack:row.totalStack});
export const pointsText = (value:number) => new Intl.NumberFormat('vi-VN',{maximumFractionDigits:2}).format(value);
export function stageModel(stage:Stage):BlindLevel {
  return {id:stage.id,stageType:stage.stageType,levelNumber:stage.level,smallBlind:stage.smallBlind,bigBlind:stage.bigBlind,
    ante:stage.ante,durationMinutes:stage.durationMinutes,name:stage.label || stage.stageType};
}
export function templateModel(row:TemplateDetail):TournamentTemplate {
  const config=row.configuration, structure=config.structure, background=config.background;
  const image=background?.imageUrl ? { source:'url' as const,url:background.imageUrl,overlay:background.overlayOpacity ?? 60 } : undefined;
  return {...row,buyInPoints:config.buyInPoints,rebuyLimit:structure.rebuyLimit,lateRegistrationLevel:structure.lateRegistrationLevel, createdBy:'', startingChips:structure.startingChips,maxPlayers:config.maxPlayers,description:config.description,
    structure:{stages:structure.stages.map(stageModel),preBreakDurationMinutes:20,postBreakDurationMinutes:15,initialSmallBlind:0,initialBigBlind:0},
    buyInCloseBreakId:structure.buyInCloseBreakId,registrationEndStageId:structure.registrationEndStageId,
    prizeConfiguration:config.prizeConfiguration, tourBackground:image,clockBackground:image};
}
export function displayTournament(detail:SessionDetail, clock:ClockState):Tournament {
  const {session,templateSnapshot,finalResults} = detail;
  const config=templateModel({ ...session, retired:false, configuration:templateSnapshot });
  return {...config,...session,status:clock.sessionStatus,registeredCount:session.uniquePlayers,statistics:stats(session),
    currentStageIndex:clock.stageIndex,stageRemainingSeconds:clock.remainingSeconds,totalElapsedSeconds:clock.elapsedSeconds,
    buyInClosedAt:clock.buyInClosedAt ?? undefined,participants:detail.participants.map(player=>({
      id:player.id,playerId:player.playerId,playerName:player.fullName,initialChips:player.initialChips,currentChips:player.currentChips,
      isEliminated:!!player.eliminatedAt,eliminatedRank:player.eliminatedRank,eliminatedAt:player.eliminatedAt,
    })), finalResults:finalResults ? {...finalResults,
      statistics:{entries:finalResults.entries,uniquePlayers:finalResults.uniquePlayers,playersRemaining:finalResults.remaining,totalStack:finalResults.totalStack},
      finalizedBy:{id:'',name:'',role:''}} : undefined};
}
export function tourError(error:unknown) {
  if (!(error instanceof ApiError)) return 'Không thể xác minh thao tác. Hãy tải lại trạng thái.';
  if (!error.status) return 'Mất kết nối hoặc hết thời gian chờ. Hãy kiểm tra trạng thái máy chủ.';
  if (error.status===403) return 'Bạn không có quyền thực hiện thao tác.';
  if (error.status===409) {
    if (/version|clock state changed concurrently/i.test(error.message)) return 'Thiết bị khác đã thay đổi đồng hồ. Hãy kiểm tra trạng thái mới trước khi thao tác.';
    if (/balance/i.test(error.message)) return 'Số dư không đủ để ghi sổ giao dịch.';
    if (/own point request/i.test(error.message)) return 'Người gửi không thể tự duyệt hoặc từ chối yêu cầu này.';
    return 'Máy chủ từ chối vì trạng thái hoặc dữ liệu đã thay đổi. Hãy kiểm tra lại điều kiện giải và ghế trống.';
  }
  return 'Yêu cầu chưa hợp lệ. Hãy kiểm tra thông tin và điều kiện của thao tác.';
}
export function useTournamentWrite<T>() {
  return useWrite<T>(['/tournament-templates','/tournaments','/players','/point-requests'], true,
    ({ path }) => path.startsWith('/tournaments')
      ? ['/dashboard', '/dashboard/player', '/reports/tournaments', '/reports/tournaments/participants', '/reports/players', '/reports/points']
      : []);
}
