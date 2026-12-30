package com.ligitabl.app.usecase.prediction.ensureregistered;

import java.util.UUID;

/** Why a user has no table in the active season and can't be given one now. */
public sealed interface RegistrationError {
    record SeasonNotFound() implements RegistrationError {}

    record Completed() implements RegistrationError {}

    record SeasonInSetupMode() implements RegistrationError {}

    /** Neither pre-season nor in play. */
    record SeasonNotOpen() implements RegistrationError {}

    record Ended(int currentRound, int maxRounds) implements RegistrationError {}

    record CurrentRoundNotFound(UUID seasonId) implements RegistrationError {}

    /** The season's initial rankings aren't loaded, and there are no standings to start from instead. */
    record NoStartingTable(UUID seasonId) implements RegistrationError {}
}
