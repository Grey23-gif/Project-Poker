package com.pokercafe.point;

import com.pokercafe.common.CoreQueries.Page;
import com.pokercafe.point.PointModels.LeaderboardEntry;
import com.pokercafe.point.PointModels.LeaderboardMeView;
import static com.pokercafe.common.CoreQueries.actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Leaderboard")
@RestController
@RequestMapping("/api/v1/leaderboard")
@SecurityRequirement(name = "bearer")
public class LeaderboardController {
    private final PointService pointService;

    public LeaderboardController(PointService pointService) {
        this.pointService = pointService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('TOUR_VIEW', 'POINT_VIEW')")
    @Operation(summary = "Leaderboard - Public ranked leaderboard without PII")
    public Page<LeaderboardEntry> leaderboard(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "rank,asc") String sort,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tier) {
        return pointService.leaderboard(page, size, sort, q, tier);
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('PLAYER')")
    @Operation(summary = "Leaderboard - Read own current global rank")
    public LeaderboardMeView me() {
        return pointService.leaderboardMe(actor());
    }
}
