package com.ligitabl.app.usecase.shared.email;

import java.util.Map;

import com.ligitabl.app.shared.Either;

public interface EmailTemplateRenderer {
    Either<EmailError, EmailContent> render(EmailCommand.EmailType emailType, Map<String, Object> templateData);
}
