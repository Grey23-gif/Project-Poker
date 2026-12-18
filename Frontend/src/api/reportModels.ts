import type { Page } from './core';

export interface PeriodComparison {
  previousFromDate: string;
  previousToDate: string;
  previousNetRevenue: number;
  previousPaidOrderCount: number;
  deltaAmount: number;
  changePercent: number | null;
  comparisonStatus: string;
}

export interface RevenueSummary {
  fromDate: string;
  toDate: string;
  timezone: string;
  grossSales: number;
  discountAmount: number;
  netRevenue: number;
  paidOrderCount: number;
  averageOrderValue: number;
  cashRevenue: number;
  cashOrderCount: number;
  bankRevenue: number;
  bankOrderCount: number;
  cancelledOrderCount: number;
  cancelledAmount: number;
  pendingOrderCount: number;
  pendingAmount: number;
  comparison: PeriodComparison;
}

export interface RevenueTrendPoint {
  bucketDate: string;
  label: string;
  grossSales: number;
  discountAmount: number;
  netRevenue: number;
  cashRevenue: number;
  bankRevenue: number;
  paidOrderCount: number;
}

export interface RevenueTrendReport {
  fromDate: string;
  toDate: string;
  groupBy: string;
  timezone: string;
  totalNetRevenue: number;
  totalPaidOrderCount: number;
  series: Array<RevenueTrendPoint>;
}

export interface PaymentMethodBreakdownRow {
  method: string;
  orderCount: number;
  netRevenue: number;
  sharePercent: number;
}

export interface PendingPaymentInfo {
  count: number;
  totalAmount: number;
}

export interface PaymentReport {
  fromDate: string;
  toDate: string;
  timezone: string;
  confirmedTransactionCount: number;
  confirmedTotalAmount: number;
  byMethod: Array<PaymentMethodBreakdownRow>;
  pendingPayments: PendingPaymentInfo;
}

export interface CategoryRevenueRow {
  categoryCode: string;
  categoryName: string;
  orderCount: number;
  quantitySold: number;
  grossSales: number;
  discountAllocated: number;
  netRevenue: number;
  sharePercent: number;
}

export interface CategoryRevenueReport {
  fromDate: string;
  toDate: string;
  timezone: string;
  totalNetRevenue: number;
  categories: Array<CategoryRevenueRow>;
}

export interface ShiftReportRow {
  shiftId: string;
  shiftCode: string;
  templateName: string;
  businessDate: string;
  status: string;
  reconciled: boolean;
  cashierId: string;
  cashierName: string;
  openedAt: string;
  closedAt: string | null;
  openingCash: number;
  cashRevenue: number;
  bankTransferRevenue: number;
  totalRevenue: number;
  paidOrderCount: number;
  pendingOrderCount: number;
  expectedCash: number;
  countedCash: number | null;
  cashDifference: number | null | null;
  handoverNotes: string | null;
}

export interface ShiftReportSummary {
  shiftCount: number;
  openShiftCount: number;
  closedShiftCount: number;
  totalCashRevenue: number;
  totalBankTransferRevenue: number;
  totalRevenue: number;
  totalPaidOrderCount: number;
}

export interface ProductSalesRow {
  rank: number;
  productId: string;
  productCode: string;
  productName: string;
  categoryCode: string;
  categoryName: string;
  orderCount: number;
  quantitySold: number;
  grossSales: number;
  discountAllocated: number;
  netRevenue: number;
  sharePercent: number;
}

export interface InventoryStockRow {
  productId: string;
  productCode: string;
  productName: string;
  categoryCode: string;
  categoryName: string;
  trackInventory: boolean;
  currentStock: number | null;
  stockStatus: string;
  periodReceived: number;
  periodPosSales: number;
  periodAdjustments: number;
}

export interface InventoryReportSummary {
  totalProducts: number;
  trackedProducts: number;
  untrackedProducts: number;
  outOfStockCount: number;
  lowStockCount: number;
  lowStockThreshold: number;
  periodReceivedTotal: number;
  periodPosSalesTotal: number;
  periodAdjustmentNet: number;
}

export interface InventoryReport {
  fromDate: string;
  toDate: string;
  timezone: string;
  summary: InventoryReportSummary;
  items: Page<InventoryStockRow>;
}

export interface InventoryMovementRow {
  id: string;
  productId: string;
  productCode: string;
  productName: string;
  operation: string;
  quantityDelta: number;
  beforeStock: number | null;
  afterStock: number | null;
  reason: string | null;
  actorId: string | null;
  actorName: string | null;
  createdAt: string;
}

export interface TournamentReportSessionRow {
  sessionId: string;
  code: string;
  name: string;
  status: string;
  createdAt: string;
  startedAt: string | null;
  endedAt: string | null;
  archivedAt: string | null;
  entries: number;
  uniquePlayers: number;
  reEntries: number;
  remaining: number;
  totalStack: number;
  snapshotTotalPrizePoints: number;
  approvedRewardPoints: number;
  rewardStatus: string;
}

export interface TournamentReportSummary {
  totalSessions: number;
  completedSessions: number;
  activeSessions: number;
  cancelledSessions: number;
  resetHistorySessions: number;
  totalEntries: number;
  uniquePlayerEntries: number;
  reEntryCount: number;
  totalProposedPoints: number;
  totalApprovedPoints: number;
}

export interface TournamentReport {
  fromDate: string;
  toDate: string;
  timezone: string;
  summary: TournamentReportSummary;
  sessions: Page<TournamentReportSessionRow>;
}

export interface TournamentParticipantReportRow {
  playerId: string;
  memberCode: string;
  fullName: string;
  tournamentsPlayed: number;
  totalEntries: number;
  buyIns: number;
  reEntries: number;
  wins: number;
  totalApprovedRewardPoints: number;
}

export interface TierBreakdownRow {
  tier: string;
  memberCount: number;
}

export interface PlayerReportMemberRow {
  playerId: string;
  memberCode: string;
  fullName: string;
  active: boolean;
  tier: string;
  balance: number;
  tournamentsPlayed: number;
  totalEntries: number;
  wins: number;
  joinedAt: string;
}

export interface PlayerReport {
  fromDate: string;
  toDate: string;
  timezone: string;
  totalMembers: number;
  activeMembers: number;
  inactiveMembers: number;
  newMembersInPeriod: number;
  participatedMembersInPeriod: number;
  tierBreakdown: Array<TierBreakdownRow>;
  members: Page<PlayerReportMemberRow>;
}

export interface PointReportRow {
  requestItemId: string;
  requestCode: string;
  kind: string;
  reason: string;
  sessionId: string | null;
  playerId: string;
  memberCode: string;
  fullName: string;
  topRank: number | null;
  amount: number;
  balanceAfter: number;
  reviewerId: string;
  reviewerName: string;
  createdAt: string;
}

export interface PointReportSummary {
  fromDate: string;
  toDate: string;
  timezone: string;
  totalCredited: number;
  totalDeducted: number;
  netChange: number;
  approvedTransactionCount: number;
  pendingRequestCount: number;
  approvedRequestCount: number;
  rejectedRequestCount: number;
  tournamentRewardsApproved: number;
  manualAdjustmentsNet: number;
  currentTotalPlayerBalances: number;
  ledgerReconciliationDiff: number;
}

export interface PointReport {
  summary: PointReportSummary;
  transactions: Page<PointReportRow>;
}

export interface ActiveShiftSnapshot {
  shiftId: string;
  code: string;
  templateName: string;
  cashierName: string;
  openedAt: string;
  openingCash: number;
  cashSales: number;
  bankSales: number;
  paidOrderCount: number;
}

export interface RunningTournamentSnapshot {
  sessionId: string;
  code: string;
  name: string;
  status: string;
  entries: number;
  uniquePlayers: number;
  remaining: number;
  currentStageLabel: string | null;
  smallBlind: number | null;
  bigBlind: number | null;
}

export interface RecentPaidOrderSnapshot {
  orderId: string;
  orderNumber: string;
  tableLabel: string | null;
  customerName: string | null;
  total: number;
  paymentMethod: string;
  status: string;
  paidAt: string;
}

export interface PendingPointRequestSnapshot {
  requestId: string;
  code: string;
  kind: string;
  reason: string;
  requesterName: string;
  totalAmount: number;
  itemCount: number;
  createdAt: string;
}

export interface MemberGrowthPoint {
  bucketDate: string;
  newMembers: number;
}

export interface DashboardReport {
  businessDate: string;
  fromDate: string;
  toDate: string;
  timezone: string;
  todayRevenue: number;
  todayOrderCount: number;
  todayComparison: PeriodComparison;
  periodRevenue: number;
  periodOrderCount: number;
  averageOrderValue: number;
  cashRevenue: number;
  bankRevenue: number;
  totalMembers: number;
  activeMembers: number;
  totalTournaments: number;
  activeTournaments: number;
  runningTournament: RunningTournamentSnapshot | null;
  activeTableCount: number;
  totalTableCount: number;
  occupiedSeatsCount: number;
  totalCapacitySeats: number;
  tableUtilizationPercent: number;
  lowStockCount: number;
  outOfStockCount: number;
  pendingPointRequestCount: number;
  activeShift: ActiveShiftSnapshot | null;
  revenueTrend: Array<RevenueTrendPoint>;
  revenueByPaymentMethod: Array<PaymentMethodBreakdownRow>;
  topSellingProducts: Array<ProductSalesRow>;
  tournamentStatistics: TournamentReportSummary;
  memberGrowth: Array<MemberGrowthPoint>;
  recentOrders: Array<RecentPaidOrderSnapshot>;
  pendingPointRequests: Array<PendingPointRequestSnapshot>;
}

export interface PlayerParticipationSnapshot {
  sessionId: string;
  code: string;
  name: string;
  status: string;
  currentChips: number;
  eliminatedRank: number | null;
  eliminated: boolean;
  joinedAt: string;
}

export interface PlayerTransactionSnapshot {
  requestItemId: string;
  requestCode: string;
  kind: string;
  reason: string;
  amount: number;
  balanceAfter: number;
  createdAt: string;
}

export interface PlayerDashboardReport {
  playerId: string;
  memberCode: string;
  fullName: string;
  balance: number;
  tier: string;
  leaderboardRank: number | null;
  totalRankedPlayers: number;
  toursWon: number;
  totalToursPlayed: number;
  winRatePercent: number;
  runningTournament: RunningTournamentSnapshot | null;
  participatedTournaments: Array<PlayerParticipationSnapshot>;
  recentTransactions: Array<PlayerTransactionSnapshot>;
}

export interface ShiftReportResponse {
  fromDate: string;
  toDate: string;
  timezone: string;
  summary: ShiftReportSummary;
  shifts: Page<ShiftReportRow>;
}

export interface ProductSalesReportResponse {
  fromDate: string;
  toDate: string;
  timezone: string;
  totalNetRevenue: number;
  totalQuantitySold: number;
  products: Page<ProductSalesRow>;
}
