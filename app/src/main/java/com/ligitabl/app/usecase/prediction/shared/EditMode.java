package com.ligitabl.app.usecase.prediction.shared;

/** What a player can submit for their table right now. The page's script maps each to its endpoint. */
public enum EditMode {
    /** The one-time setup, with any number of swaps. */
    SETUP(null),

    /** One swap before the season starts: the setup is used and the cooldown is over. */
    PRE_SEASON_SWAP(1),

    /** The opening window of the round they play next. */
    OPENING(2),

    /** One swap: the cooldown is over, or they have never swapped. */
    REGULAR(1),

    /** Nothing. The table may still be rearranged to plan ahead. */
    NONE(0);

    private final Integer swapLimit;

    EditMode(Integer swapLimit) {
        this.swapLimit = swapLimit;
    }

    /** The most swaps one submission may hold, or null for no limit. */
    public Integer swapLimit() {
        return swapLimit;
    }
}
