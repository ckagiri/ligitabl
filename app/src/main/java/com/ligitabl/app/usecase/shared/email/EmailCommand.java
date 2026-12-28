package com.ligitabl.app.usecase.shared.email;

public interface EmailCommand {
    enum EmailType {
        PASSWORD_RESET,
        PASSWORD_RESET_CONFIRMATION,
        EMAIL_VERIFICATION,
        ROUND_RESULTS,
        JOIN_REMINDER,
        SEASON_WELCOME,
        SEGMENT_RESULTS
    }

    enum Priority {
        NORMAL,
        HIGH
    }
}
