package com.ligitabl.app.runners.importer.event;

import com.ligitabl.app.runners.importer.model.entities.ImportSummary;
import com.ligitabl.app.runners.importer.model.entities.MatchImportResult;
import com.ligitabl.app.runners.importer.model.errors.ImportError;
import com.ligitabl.app.runners.importer.model.valueobjects.ExternalId;

public interface ImportEventPublisher {

    void publishMatchCreated(MatchImportResult result);

    void publishMatchUpdated(MatchImportResult result);

    void publishMatchFailed(ExternalId matchId, ImportError error);

    void publishImportCompleted(ImportSummary summary);
}
