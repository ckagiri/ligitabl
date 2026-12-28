package com.ligitabl.app.shared.validation;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.errors.UseCaseError;

public interface Guard<T> {
    Either<UseCaseError, T> validate(T candidate);
}
