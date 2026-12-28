package com.ligitabl.app.usecase.match.syncfromapi;

import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.usecase.shared.matchfeed.MatchFeedError;

public sealed interface SyncRoundError {
    record HierarchyError(UseCaseError cause) implements SyncRoundError {}

    record ApiError(MatchFeedError cause) implements SyncRoundError {}
}
