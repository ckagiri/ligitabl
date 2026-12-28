package com.ligitabl.app.usecase.match.syncfromapi;

import com.ligitabl.app.usecase.shared.matchfeed.MatchFeedError;

public sealed interface SyncMatchError {
    record NotFound(int clientId) implements SyncMatchError {}

    record AlreadyFinished(int clientId) implements SyncMatchError {}

    record ApiError(MatchFeedError cause) implements SyncMatchError {}
}
