package com.ligitabl.api.ui.pages.components;

import lombok.Builder;

/** What the server told the page the player may do. Unset flags are false. */
@Builder
public record EditorFlags(
        String accessMode,
        boolean roundOpen,
        boolean canSwap,
        boolean canInteract,
        boolean initialPrediction,
        boolean openingRound,
        boolean preSeasonRegistration,
        boolean lastRound) {}
