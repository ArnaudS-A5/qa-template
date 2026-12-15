package com.example.qa.reporting;

/** Résultat interne du socle. La référence du cas reste opaque et indépendante du fournisseur. */
record TestExecutionReport(String caseReference, ExecutionStatus status) {
    static TestExecutionReport of(String caseReference, ExecutionStatus status) {
        return new TestExecutionReport(caseReference, status);
    }
}
