package com.ligitabl.app.usecase.prediction.getmyseason;

/** The results banner's four bands, as picks per gameweek. */
public record Bands(Trend perfect, Trend closeCalls, Trend nearMisses, Trend bigMisses) {

    /** The most picks any band had in one gameweek, so all four can be drawn to one scale. */
    public int highest() {
        return Math.max(
                Math.max(perfect.highest(), closeCalls.highest()), Math.max(nearMisses.highest(), bigMisses.highest()));
    }
}
