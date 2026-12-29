package com.ligitabl.app.ui.testdata;

import org.springframework.beans.factory.ObjectProvider;

import lombok.RequiredArgsConstructor;

/**
 * Where test data starts: {@code a.season()}, {@code a.player()}. On every builder, {@code setXxx}
 * sets one field and always wins; {@code withXxx} records an intent, and {@code build()} derives the
 * fields it implies, then saves.
 */
@RequiredArgsConstructor
public class A {

    private final ObjectProvider<SeasonBuilder> seasonBuilders;
    private final ObjectProvider<RoundBuilder> roundBuilders;
    private final ObjectProvider<UserBuilder> userBuilders;
    private final ObjectProvider<PredictionBuilder> predictionBuilders;
    private final ObjectProvider<RoundResultBuilder> roundResultBuilders;
    private final ObjectProvider<ContestBuilder> contestBuilders;

    /** The active season with its teams, main contest and rounds. */
    public SeasonBuilder season() {
        return seasonBuilders.getObject();
    }

    /** A round to hand to {@link SeasonBuilder#withCurrentRound(RoundBuilder)}, which saves it. */
    public RoundBuilder round() {
        return roundBuilders.getObject();
    }

    public UserBuilder player() {
        return userBuilders.getObject();
    }

    /** A joined player's table, with the main-contest entry that goes with it. */
    public PredictionBuilder prediction() {
        return predictionBuilders.getObject();
    }

    /** A scored past round for a player who has a table. */
    public RoundResultBuilder roundResult() {
        return roundResultBuilders.getObject();
    }

    /** A private contest with its owner and members. */
    public ContestBuilder contest() {
        return contestBuilders.getObject();
    }
}
