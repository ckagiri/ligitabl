package com.ligitabl.app.runners.importer.model.valueobjects;

import static com.ligitabl.app.shared.Either.left;
import static com.ligitabl.app.shared.Either.right;

import com.ligitabl.app.runners.importer.model.errors.ImportError;
import com.ligitabl.app.runners.importer.model.errors.ValidationError;
import com.ligitabl.app.shared.Either;

import lombok.Value;

@Value
public class ExternalId {
    Integer value;

    public static Either<ImportError, ExternalId> of(Integer id) {
        if (id == null) {
            return left(ValidationError.missingField("externalId"));
        }
        if (id <= 0) {
            return left(ValidationError.invalidData("externalId", "Must be positive"));
        }
        return right(new ExternalId(id));
    }
}
