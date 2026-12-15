package com.example.qa.reporting;

/**
 * Adaptateur interne de publication (D13). La référence est une clé logique du socle.
 * Seul l’adaptateur connaît sa traduction en coordonnées propres au gestionnaire de tests.
 * Les appels de tests distincts peuvent s’entrelacer.
 */
interface ReportingManager {

    /** Signale le début d’exécution du cas référencé. */
    void publishStart(String caseReference);

    /** Transmet le verdict pour la même référence. */
    void publishEnd(TestExecutionReport result);
}
