package com.pokercafe.tournament;

import com.pokercafe.common.BusinessException;
import com.pokercafe.tournament.TournamentModels.*;
import java.util.*;

public final class TournamentValidation {
    private TournamentValidation() {}

    public static TemplateConfig validateAndNormalize(String templateName, TemplateConfig cfg) {
        if (cfg == null || cfg.structure() == null || cfg.structure().stages() == null
                || cfg.structure().stages().isEmpty()) {
            throw new BusinessException("Tournament template structure must define at least one stage");
        }

        StructureConfig structure = cfg.structure();
        List<StageConfig> rawStages = structure.stages();
        List<StageConfig> normalizedStages = new ArrayList<>(rawStages.size());
        Set<String> seenIds = new HashSet<>();
        Set<Integer> seenLevels = new HashSet<>();
        Set<String> breakIds = new HashSet<>();
        int nextLevel = 1;
        int maxLevel = 0;

        for (int i = 0; i < rawStages.size(); i++) {
            StageConfig s = rawStages.get(i);
            String id = (s.id() == null || s.id().isBlank()) ? ("stage-" + (i + 1)) : s.id().strip();
            if (!seenIds.add(id)) {
                throw new BusinessException("Duplicate stage id: " + id);
            }
            if ("LEVEL".equals(s.stageType())) {
                int level = s.level() != null ? s.level() : nextLevel;
                nextLevel = Math.max(nextLevel, level + 1);
                if (!seenLevels.add(level)) {
                    throw new BusinessException("Duplicate blind level number: " + level);
                }
                maxLevel = Math.max(maxLevel, level);
                if (s.smallBlind() == null || s.bigBlind() == null || s.bigBlind() <= 0
                        || s.bigBlind() < s.smallBlind()) {
                    throw new BusinessException("Level " + level + " requires valid blinds (0 <= smallBlind <= bigBlind, bigBlind > 0)");
                }
                long ante = s.ante() == null ? 0L : s.ante();
                String label = (s.label() == null || s.label().isBlank()) ? ("Level " + level) : s.label().strip();
                normalizedStages.add(new StageConfig(id, "LEVEL", level, s.durationMinutes(),
                        s.smallBlind(), s.bigBlind(), ante, label));
            } else {
                breakIds.add(id);
                if (s.level() != null) {
                    throw new BusinessException("Break stage must not specify a level number");
                }
                String label = (s.label() == null || s.label().isBlank()) ? "Break" : s.label().strip();
                normalizedStages.add(new StageConfig(id, "BREAK", null, s.durationMinutes(), 0L, 0L, 0L, label));
            }
        }

        if (seenLevels.isEmpty()) {
            throw new BusinessException("Tournament structure must include at least one LEVEL stage");
        }

        String closeBreakId = blankToNull(structure.buyInCloseBreakId());
        if (closeBreakId != null && !breakIds.contains(closeBreakId)) {
            throw new BusinessException("buyInCloseBreakId must reference a valid BREAK stage");
        }
        String regEndStageId = blankToNull(structure.registrationEndStageId());
        if (regEndStageId != null && !seenIds.contains(regEndStageId)) {
            throw new BusinessException("registrationEndStageId must reference a valid stage");
        }
        if (structure.lateRegistrationLevel() != null && structure.lateRegistrationLevel() > maxLevel) {
            throw new BusinessException("lateRegistrationLevel exceeds maximum stage level");
        }

        PrizeCalculator.validatePrizeConfiguration(cfg.prizeConfiguration());
        List<PrizePositionConfig> sortedPositions = cfg.prizeConfiguration().positions().stream()
                .sorted(Comparator.comparingInt(PrizePositionConfig::place))
                .toList();
        PrizeConfiguration normalizedPrize = new PrizeConfiguration(
                cfg.prizeConfiguration().guaranteedPoints(),
                cfg.prizeConfiguration().entriesThreshold(),
                cfg.prizeConfiguration().additionalPointsPerEntry(),
                sortedPositions);

        StructureConfig normalizedStructure = new StructureConfig(
                structure.startingChips(),
                structure.rebuyLimit(),
                structure.lateRegistrationLevel(),
                closeBreakId,
                regEndStageId,
                normalizedStages);

        String resolvedName = (templateName != null && !templateName.isBlank())
                ? templateName.strip()
                : (cfg.name() != null && !cfg.name().isBlank() ? cfg.name().strip() : "Tournament");

        BackgroundConfig bg = cfg.background();
        if (bg != null && bg.imageUrl() != null && !bg.imageUrl().isBlank()) {
            String url = bg.imageUrl().strip();
            if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("/")) {
                throw new BusinessException("Background imageUrl must be an HTTP(S) URL or relative path");
            }
            bg = new BackgroundConfig(url, bg.overlayOpacity() == null ? 60 : bg.overlayOpacity());
        } else if (bg != null) {
            bg = new BackgroundConfig(null, bg.overlayOpacity());
        }

        return new TemplateConfig(
                resolvedName,
                cfg.buyInPoints(),
                cfg.maxPlayers(),
                blankToNull(cfg.description()),
                normalizedStructure,
                normalizedPrize,
                bg);
    }

    public static int firstLevelStageIndex(TemplateConfig cfg) {
        List<StageConfig> stages = cfg.structure().stages();
        for (int i = 0; i < stages.size(); i++) {
            if ("LEVEL".equals(stages.get(i).stageType())) {
                return i;
            }
        }
        return 0;
    }

    public static boolean isBuyInThresholdCrossed(TemplateConfig cfg, int stageIndex) {
        StructureConfig structure = cfg.structure();
        List<StageConfig> stages = structure.stages();
        if (structure.buyInCloseBreakId() != null) {
            for (int i = 0; i < stages.size(); i++) {
                if (structure.buyInCloseBreakId().equals(stages.get(i).id())) {
                    return stageIndex > i;
                }
            }
        }
        if (structure.registrationEndStageId() != null) {
            for (int i = 0; i < stages.size(); i++) {
                if (structure.registrationEndStageId().equals(stages.get(i).id())) {
                    return stageIndex >= i;
                }
            }
        }
        return false;
    }

    public static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.strip();
    }
}
