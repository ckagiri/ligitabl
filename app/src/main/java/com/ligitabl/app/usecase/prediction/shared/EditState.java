package com.ligitabl.app.usecase.prediction.shared;

import java.time.Instant;

/**
 * @param regularSwapBlock why a regular swap would be refused; null exactly when the mode is REGULAR
 * @param nextSwapAt when the cooldown ends; null unless it is what stops the next swap. Set in
 *     pre-season too, where a regular swap would be refused for the season
 */
public record EditState(EditMode mode, RegularSwapBlock regularSwapBlock, Instant nextSwapAt) {

    /** The names are part of the REST response. */
    public enum RegularSwapBlock {
        NO_PREDICTION,
        SEASON_COMPLETED,
        SEASON_NOT_IN_PLAY,
        SEASON_IN_SETUP_MODE,
        ROUND_NOT_OPEN,
        USE_SETUP_FIRST,
        USE_OPENING_WINDOW_FIRST,
        COOLDOWN_ACTIVE
    }

    static EditState regular() {
        return new EditState(EditMode.REGULAR, null, null);
    }

    static EditState of(EditMode mode, RegularSwapBlock regularSwapBlock) {
        return new EditState(mode, regularSwapBlock, null);
    }

    static EditState coolingDownInPreSeason(Instant nextSwapAt) {
        return new EditState(EditMode.NONE, RegularSwapBlock.SEASON_NOT_IN_PLAY, nextSwapAt);
    }

    static EditState coolingDown(Instant nextSwapAt) {
        return new EditState(EditMode.NONE, RegularSwapBlock.COOLDOWN_ACTIVE, nextSwapAt);
    }
}
