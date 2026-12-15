package com.example.qa.reporting;

import com.example.qa.QaToolkitException;

/**
 * Échec de publication, correspondance introuvable ou réponse illisible.
 * L’exception d’origine est conservée en cause.
 */
public final class ReportingException extends QaToolkitException {

    ReportingException(String message) {
        super(message);
    }

    ReportingException(String message, Throwable cause) {
        super(message, cause);
    }
}
