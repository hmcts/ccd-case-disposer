package uk.gov.hmcts.reform.ccd.data.model;

public record SimulationResult(
    Long caseReference,
    String caseType,
    CaseActionDecision decision
) {
}
