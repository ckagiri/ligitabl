package com.ligitabl.api.ui.pages.components;

public enum BannerKey {
    GUEST,
    CREATE_ENTRY,
    NEXT_SWAP,
    OPENING_SWAP,
    SWAP_AVAILABLE,
    LOCKED,
    SCORING,
    HISTORICAL,
    SETUP_MODE,
    INACTIVE,
    REGISTERED,
    PRE_SEASON_CTA,
    OFF_SEASON;

    String testId() {
        return "banner-" + name().toLowerCase().replace('_', '-');
    }
}
