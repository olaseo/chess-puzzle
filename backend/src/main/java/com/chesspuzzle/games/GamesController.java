package com.chesspuzzle.games;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** GET /api/games?platform=LICHESS|CHESSCOM&username=...&max=10 — 형식은 docs/API.md */
@RestController
@RequestMapping("/api")
public class GamesController {
    private final GameImportService service;

    public GamesController(GameImportService service) {
        this.service = service;
    }

    @GetMapping("/games")
    public GameListResponse games(@RequestParam GameSource platform,
                                  @RequestParam String username,
                                  @RequestParam(required = false) Integer max) {
        return service.recentGames(platform, username, max);
    }
}
