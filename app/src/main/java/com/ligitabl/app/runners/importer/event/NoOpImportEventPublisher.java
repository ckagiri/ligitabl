package com.ligitabl.app.runners.importer.event;

import com.ligitabl.app.runners.importer.model.entities.ImportSummary;
import com.ligitabl.app.runners.importer.model.entities.MatchImportResult;
import com.ligitabl.app.runners.importer.model.errors.ImportError;
import com.ligitabl.app.runners.importer.model.valueobjects.ExternalId;

public class NoOpImportEventPublisher implements ImportEventPublisher {

    @Override
    public void publishMatchCreated(MatchImportResult result) {
        // No-op
    }

    @Override
    public void publishMatchUpdated(MatchImportResult result) {
        // No-op
    }

    @Override
    public void publishMatchFailed(ExternalId matchId, ImportError error) {
        // No-op
    }

    @Override
    public void publishImportCompleted(ImportSummary summary) {
        // No-op
    }
}
