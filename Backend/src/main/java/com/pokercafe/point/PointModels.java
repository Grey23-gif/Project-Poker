package com.pokercafe.point;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class PointModels {
    private PointModels() {}

    public record ManualItemInput(
            @NotNull UUID playerId,
            @NotNull @Digits(integer = 14, fraction = 2) BigDecimal amount) {}

    public record TourRewardRankInput(
            @NotNull @Min(1) @Max(20) Integer topRank,
            @NotNull UUID playerId) {}

    public record CreatePointRequestInput(
            @NotBlank @Pattern(regexp = "MANUAL_BONUS|EVENT|PENALTY|TOUR_REWARD") String kind,
            @NotBlank @Size(max = 500) String reason,
            UUID sessionId,
            UUID playerId,
            @Digits(integer = 14, fraction = 2) BigDecimal amount,
            @Size(min = 1, max = 20) List<@Valid TourRewardRankInput> tourRewards) {}

    public record ApprovePointRequestInput(@Size(max = 500) String reviewNotes) {}

    public record RejectPointRequestInput(@NotBlank @Size(max = 500) String reviewNotes) {}

    public record PointRequestItemView(
            UUID id, UUID playerId, String memberCode, String fullName,
            BigDecimal amount, Integer topRank, BigDecimal balanceAfter) {}

    public record PointRequestSummary(
            UUID id, String code, String kind, String status, String reason,
            UUID sessionId, String sessionCode, String sessionName,
            UUID requesterId, String requesterName, UUID reviewerId, String reviewerName,
            boolean systemGenerated, BigDecimal totalAmount, int itemCount,
            OffsetDateTime createdAt, OffsetDateTime reviewedAt) {}

    public record PointRequestDetail(
            PointRequestSummary request, String reviewNotes, Object rewardSnapshot,
            List<PointRequestItemView> items) {}

    public record PointTransactionView(
            UUID requestItemId, UUID requestId, String requestCode, String kind,
            UUID sessionId, UUID playerId, String memberCode, String playerName,
            Integer topRank, BigDecimal amount, BigDecimal balanceAfter,
            String reason, UUID reviewerId, String reviewerName, OffsetDateTime createdAt) {}

    public record PlayerPointsSummary(
            UUID playerId, String memberCode, String fullName, BigDecimal balance,
            String tier, long toursWon, long totalToursPlayed,
            com.pokercafe.common.CoreQueries.Page<PointTransactionView> transactions) {}

    public record LeaderboardEntry(
            long rank, UUID playerId, String memberCode, String fullName, String avatarUrl,
            BigDecimal balance, String tier, long toursWon, long totalToursPlayed) {}

    public record LeaderboardMeView(
            LeaderboardEntry me, long totalRankedPlayers) {}
}
