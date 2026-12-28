package com.ligitabl.app.usecase.match.syncmatches;

import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.usecase.shared.matchfeed.MatchFeedError;

public sealed interface SyncMatchesError {
    record HierarchyError(UseCaseError error) implements SyncMatchesError {}

    record DataAccessError(MatchFeedError error) implements SyncMatchesError {}
}
