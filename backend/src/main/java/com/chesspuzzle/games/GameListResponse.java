package com.chesspuzzle.games;

import java.util.List;

public record GameListResponse(GameSource platform, String username, List<ImportedGame> games) {
}
