package com.pokercafe.tournament;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class TournamentModels {
    private TournamentModels() {}

    public record StageConfig(
            @Size(max = 80) String id,
            @NotBlank @Pattern(regexp = "LEVEL|BREAK") String stageType,
            @Min(1) @Max(500) Integer level,
            @NotNull @Min(1) @Max(1440) Integer durationMinutes,
            @Min(0) Long smallBlind,
            @Min(0) Long bigBlind,
            @Min(0) Long ante,
            @Size(max = 80) String label) {}

    public record StructureConfig(
            @NotNull @Min(1) @Max(100_000_000) Long startingChips,
            @Min(0) Integer rebuyLimit,
            @Min(1) Integer lateRegistrationLevel,
            @Size(max = 80) String buyInCloseBreakId,
            @Size(max = 80) String registrationEndStageId,
            @NotEmpty @Size(min = 1, max = 100) List<@Valid StageConfig> stages) {}

    public record PrizePositionConfig(
            @NotNull @Min(1) @Max(20) Integer place,
            @NotNull @DecimalMin("0.01") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal percentage) {}

    public record PrizeConfiguration(
            @NotNull @DecimalMin("0.00") @Digits(integer = 14, fraction = 2) BigDecimal guaranteedPoints,
            @NotNull @Min(0) Integer entriesThreshold,
            @NotNull @DecimalMin("0.00") @Digits(integer = 14, fraction = 2) BigDecimal additionalPointsPerEntry,
            @NotEmpty @Size(min = 1, max = 20) List<@Valid PrizePositionConfig> positions) {}

    public record BackgroundConfig(
            @Size(max = 500) String imageUrl,
            @Min(0) @Max(95) Integer overlayOpacity) {}

    public record TemplateConfig(
            @Size(max = 150) String name,
            @DecimalMin("0.00") @Digits(integer = 14, fraction = 2) BigDecimal buyInPoints,
            @NotNull @Min(2) @Max(2000) Integer maxPlayers,
            @Size(max = 1000) String description,
            @NotNull @Valid StructureConfig structure,
            @NotNull @Valid PrizeConfiguration prizeConfiguration,
            @Valid BackgroundConfig background) {}

    public record CreateTemplateInput(
            @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9_-]{2,64}") String code,
            @NotBlank @Size(max = 150) String name,
            @NotNull @Valid TemplateConfig configuration) {}

    public record UpdateTemplateInput(
            @Pattern(regexp = "(?s).*\\S.*") @Size(max = 150) String name,
            @Valid TemplateConfig configuration,
            Boolean retired) {}

    public record CopyTemplateInput(
            @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9_-]{2,64}") String code,
            @Size(max = 150) String name) {}

    public record TemplateSummary(
            UUID id, String code, String name, boolean retired, OffsetDateTime retiredAt,
            long version, OffsetDateTime createdAt, OffsetDateTime updatedAt) {}

    public record TemplateDetail(
            UUID id, String code, String name, TemplateConfig configuration, boolean retired,
            OffsetDateTime retiredAt, long version, OffsetDateTime createdAt, OffsetDateTime updatedAt) {}

    public record PrizePayout(int place, BigDecimal percentage, BigDecimal points) {}

    public record FinalResults(
            int entries, int uniquePlayers, int remaining, long startingChips, long totalStack,
            long averageStack, BigDecimal totalPrizePoints, PrizeConfiguration prizeConfiguration,
            List<PrizePayout> payouts, List<RankWinnerView> winners, OffsetDateTime finalizedAt) {}

    public record RankWinnerView(
            int place, UUID participantId, UUID playerId, String fullName, BigDecimal points) {}

    public record ClockView(
            UUID sessionId, String sessionStatus, String clockStatus, int stageIndex,
            StageConfig currentStage, StageConfig nextStage, long remainingSeconds, long elapsedSeconds,
            Long nextBreakSeconds, boolean buyInClosed, OffsetDateTime buyInClosedAt,
            OffsetDateTime serverTime, long version) {}

    public record ParticipantView(
            UUID id, UUID sessionId, UUID playerId, String memberCode, String fullName,
            String entryType, long initialChips, long currentChips, OffsetDateTime checkedInAt,
            OffsetDateTime eliminatedAt, Integer eliminatedRank, UUID seatAssignmentId,
            UUID tableId, String tableLabel, Integer seatNumber, OffsetDateTime createdAt) {}

    public record RewardSummary(
            UUID requestId, String code, String status, BigDecimal totalPoints,
            OffsetDateTime createdAt, OffsetDateTime reviewedAt) {}

    public record SessionView(
            UUID id, String code, UUID templateId, String name, String status,
            int entries, int uniquePlayers, int remaining, long issuedChips, long totalStack,
            long averageStack, BigDecimal totalPrizePoints, boolean buyInClosed,
            OffsetDateTime buyInClosedAt, OffsetDateTime startedAt, OffsetDateTime pausedAt,
            OffsetDateTime endedAt, OffsetDateTime finalizedAt, OffsetDateTime archivedAt,
            UUID resetFromId, long version, OffsetDateTime createdAt) {}

    public record SessionDetail(
            SessionView session, TemplateConfig templateSnapshot, ClockView clock,
            FinalResults finalResults, List<ParticipantView> participants, RewardSummary rewardRequest) {}

    public record SessionHistoryEvent(
            UUID id, String action, UUID actorId, String actorName,
            OffsetDateTime occurredAt, Object details) {}

    public record CreateSessionInput(
            @NotNull UUID templateId,
            @Size(max = 150) String name,
            @Size(max = 1000) String notes) {}

    public record UpdateSessionInput(
            @Pattern(regexp = "(?s).*\\S.*") @Size(max = 150) String name,
            @Size(max = 1000) String notes,
            @Valid TemplateConfig templateSnapshot) {}

    public record CloseBuyInInput(@Size(max = 500) String reason) {}

    public record StatisticsAdjustmentInput(
            @Min(0) Integer entries,
            @Min(0) Integer uniquePlayers,
            @Min(0) Integer remaining,
            @Min(0) Long issuedChips,
            @NotBlank @Size(max = 500) String reason) {}

    public record ResetSessionInput(@NotBlank @Size(max = 500) String reason) {}

    public record CancelSessionInput(@NotBlank @Size(max = 500) String reason) {}

    public record RankAssignmentInput(
            @NotNull @Min(1) @Max(20) Integer place,
            @NotNull UUID playerId) {}

    public record EndSessionInput(
            @Size(max = 500) String reason,
            @Size(max = 500) String rewardReason,
            @Size(max = 20) List<@Valid RankAssignmentInput> rankAssignments) {}

    public record RegisterParticipantInput(
            @NotNull UUID playerId,
            @NotBlank @Pattern(regexp = "BUY_IN|RE_ENTRY") String entryType,
            UUID tableId,
            @Min(1) Integer seatNumber,
            Boolean checkInNow) {}

    public record UpdateParticipantInput(
            Boolean checkedIn,
            @Min(0) Long currentChips,
            @Min(1) Long issueChips,
            @Size(max = 500) String reason) {}

    public record EliminateParticipantInput(
            @Min(1) Integer rank,
            @Size(max = 500) String reason) {}

    public record ClockCommandInput(
            @NotNull Long version,
            @Size(max = 500) String notes) {}
}
