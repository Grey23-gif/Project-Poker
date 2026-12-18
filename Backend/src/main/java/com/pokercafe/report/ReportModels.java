package com.pokercafe.report;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class ReportModels {
    private ReportModels() {}

    public record PeriodComparison(
            LocalDate previousFromDate, LocalDate previousToDate,
            long previousNetRevenue, long previousPaidOrderCount,
            long deltaAmount, BigDecimal changePercent, String comparisonStatus) {}

    public record RevenueSummary(
            LocalDate fromDate, LocalDate toDate, String timezone,
            long grossSales, long discountAmount, long netRevenue,
            long paidOrderCount, BigDecimal averageOrderValue,
            long cashRevenue, long cashOrderCount,
            long bankRevenue, long bankOrderCount,
            long cancelledOrderCount, long cancelledAmount,
            long pendingOrderCount, long pendingAmount,
            PeriodComparison comparison) {}

    public record RevenueTrendPoint(
            LocalDate bucketDate, String label,
            long grossSales, long discountAmount, long netRevenue,
            long cashRevenue, long bankRevenue, long paidOrderCount) {}

    public record RevenueTrendReport(
            LocalDate fromDate, LocalDate toDate, String groupBy, String timezone,
            long totalNetRevenue, long totalPaidOrderCount,
            List<RevenueTrendPoint> series) {}

    public record PaymentMethodBreakdownRow(
            String method, long orderCount, long netRevenue, BigDecimal sharePercent) {}

    public record PendingPaymentInfo(
            long count, long totalAmount) {}

    public record PaymentReport(
            LocalDate fromDate, LocalDate toDate, String timezone,
            long confirmedTransactionCount, long confirmedTotalAmount,
            List<PaymentMethodBreakdownRow> byMethod,
            PendingPaymentInfo pendingPayments) {}

    public record CategoryRevenueRow(
            String categoryCode, String categoryName,
            long orderCount, long quantitySold,
            long grossSales, long discountAllocated, long netRevenue,
            BigDecimal sharePercent) {}

    public record CategoryRevenueReport(
            LocalDate fromDate, LocalDate toDate, String timezone,
            long totalNetRevenue, List<CategoryRevenueRow> categories) {}

    public record ShiftReportRow(
            UUID shiftId, String shiftCode, String templateName,
            LocalDate businessDate, String status, boolean reconciled,
            UUID cashierId, String cashierName,
            OffsetDateTime openedAt, OffsetDateTime closedAt,
            long openingCash, long cashRevenue, long bankTransferRevenue,
            long totalRevenue, long paidOrderCount, long pendingOrderCount,
            long expectedCash, Long countedCash, Long cashDifference,
            String handoverNotes) {}

    public record ShiftReportSummary(
            long shiftCount, long openShiftCount, long closedShiftCount,
            long totalCashRevenue, long totalBankTransferRevenue,
            long totalRevenue, long totalPaidOrderCount) {}

    public record ProductSalesRow(
            int rank, UUID productId, String productCode, String productName,
            String categoryCode, String categoryName,
            long orderCount, long quantitySold,
            long grossSales, long discountAllocated, long netRevenue,
            BigDecimal sharePercent) {}

    public record InventoryStockRow(
            UUID productId, String productCode, String productName,
            String categoryCode, String categoryName,
            boolean trackInventory, Integer currentStock, String stockStatus,
            long periodReceived, long periodPosSales, long periodAdjustments) {}

    public record InventoryReportSummary(
            long totalProducts, long trackedProducts, long untrackedProducts,
            long outOfStockCount, long lowStockCount, int lowStockThreshold,
            long periodReceivedTotal, long periodPosSalesTotal, long periodAdjustmentNet) {}

    public record InventoryReport(
            LocalDate fromDate, LocalDate toDate, String timezone,
            InventoryReportSummary summary,
            com.pokercafe.common.CoreQueries.Page<InventoryStockRow> items) {}

    public record InventoryMovementRow(
            UUID id, UUID productId, String productCode, String productName,
            String operation, int quantityDelta, Integer beforeStock, Integer afterStock,
            String reason, UUID actorId, String actorName, OffsetDateTime createdAt) {}

    public record TournamentReportSessionRow(
            UUID sessionId, String code, String name, String status,
            OffsetDateTime createdAt, OffsetDateTime startedAt, OffsetDateTime endedAt,
            OffsetDateTime archivedAt, int entries, int uniquePlayers, int reEntries,
            int remaining, long totalStack, BigDecimal snapshotTotalPrizePoints,
            BigDecimal approvedRewardPoints, String rewardStatus) {}

    public record TournamentReportSummary(
            long totalSessions, long completedSessions, long activeSessions,
            long cancelledSessions, long resetHistorySessions,
            long totalEntries, long uniquePlayerEntries, long reEntryCount,
            BigDecimal totalProposedPoints, BigDecimal totalApprovedPoints) {}

    public record TournamentReport(
            LocalDate fromDate, LocalDate toDate, String timezone,
            TournamentReportSummary summary,
            com.pokercafe.common.CoreQueries.Page<TournamentReportSessionRow> sessions) {}

    public record TournamentParticipantReportRow(
            UUID playerId, String memberCode, String fullName,
            long tournamentsPlayed, long totalEntries, long buyIns, long reEntries,
            long wins, BigDecimal totalApprovedRewardPoints) {}

    public record TierBreakdownRow(String tier, long memberCount) {}

    public record PlayerReportMemberRow(
            UUID playerId, String memberCode, String fullName,
            boolean active, String tier, BigDecimal balance,
            long tournamentsPlayed, long totalEntries, long wins,
            OffsetDateTime joinedAt) {}

    public record PlayerReport(
            LocalDate fromDate, LocalDate toDate, String timezone,
            long totalMembers, long activeMembers, long inactiveMembers,
            long newMembersInPeriod, long participatedMembersInPeriod,
            List<TierBreakdownRow> tierBreakdown,
            com.pokercafe.common.CoreQueries.Page<PlayerReportMemberRow> members) {}

    public record PointReportRow(
            UUID requestItemId, String requestCode, String kind, String reason,
            UUID sessionId, UUID playerId, String memberCode, String fullName,
            Integer topRank, BigDecimal amount, BigDecimal balanceAfter,
            UUID reviewerId, String reviewerName, OffsetDateTime createdAt) {}

    public record PointReportSummary(
            LocalDate fromDate, LocalDate toDate, String timezone,
            BigDecimal totalCredited, BigDecimal totalDeducted, BigDecimal netChange,
            long approvedTransactionCount,
            long pendingRequestCount, long approvedRequestCount, long rejectedRequestCount,
            BigDecimal tournamentRewardsApproved, BigDecimal manualAdjustmentsNet,
            BigDecimal currentTotalPlayerBalances, BigDecimal ledgerReconciliationDiff) {}

    public record PointReport(
            PointReportSummary summary,
            com.pokercafe.common.CoreQueries.Page<PointReportRow> transactions) {}

    public record ActiveShiftSnapshot(
            UUID shiftId, String code, String templateName, String cashierName,
            OffsetDateTime openedAt, long openingCash, long cashSales, long bankSales, long paidOrderCount) {}

    public record RunningTournamentSnapshot(
            UUID sessionId, String code, String name, String status,
            int entries, int uniquePlayers, int remaining,
            String currentStageLabel, Long smallBlind, Long bigBlind) {}

    public record RecentPaidOrderSnapshot(
            UUID orderId, String orderNumber, String tableLabel, String customerName,
            long total, String paymentMethod, String status, OffsetDateTime paidAt) {}

    public record PendingPointRequestSnapshot(
            UUID requestId, String code, String kind, String reason,
            String requesterName, BigDecimal totalAmount, int itemCount, OffsetDateTime createdAt) {}

    public record MemberGrowthPoint(LocalDate bucketDate, long newMembers) {}

    public record DashboardReport(
            LocalDate businessDate, LocalDate fromDate, LocalDate toDate, String timezone,
            long todayRevenue, long todayOrderCount, PeriodComparison todayComparison,
            long periodRevenue, long periodOrderCount, BigDecimal averageOrderValue,
            long cashRevenue, long bankRevenue,
            long totalMembers, long activeMembers,
            long totalTournaments, long activeTournaments, RunningTournamentSnapshot runningTournament,
            long activeTableCount, long totalTableCount, long occupiedSeatsCount,
            long totalCapacitySeats, BigDecimal tableUtilizationPercent,
            long lowStockCount, long outOfStockCount, long pendingPointRequestCount,
            ActiveShiftSnapshot activeShift,
            List<RevenueTrendPoint> revenueTrend,
            List<PaymentMethodBreakdownRow> revenueByPaymentMethod,
            List<ProductSalesRow> topSellingProducts,
            TournamentReportSummary tournamentStatistics,
            List<MemberGrowthPoint> memberGrowth,
            List<RecentPaidOrderSnapshot> recentOrders,
            List<PendingPointRequestSnapshot> pendingPointRequests) {}

    public record PlayerParticipationSnapshot(
            UUID sessionId, String code, String name, String status,
            long currentChips, Integer eliminatedRank, boolean eliminated, OffsetDateTime joinedAt) {}

    public record PlayerTransactionSnapshot(
            UUID requestItemId, String requestCode, String kind, String reason,
            BigDecimal amount, BigDecimal balanceAfter, OffsetDateTime createdAt) {}

    public record PlayerDashboardReport(
            UUID playerId, String memberCode, String fullName,
            BigDecimal balance, String tier, Long leaderboardRank, long totalRankedPlayers,
            long toursWon, long totalToursPlayed, BigDecimal winRatePercent,
            RunningTournamentSnapshot runningTournament,
            List<PlayerParticipationSnapshot> participatedTournaments,
            List<PlayerTransactionSnapshot> recentTransactions) {}
}
