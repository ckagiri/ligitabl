package com.ligitabl.app.usecase.auth.googlesignin;

public sealed interface SignInWithGoogleError {
    /** The email's account is already linked to a different Google account. */
    record EmailLinkedToOtherGoogleAccount(String email) implements SignInWithGoogleError {}
}
