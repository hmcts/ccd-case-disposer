package uk.gov.hmcts.reform.ccd.data.model;

import tools.jackson.databind.node.ObjectNode;

public record CasePlan(
    Long originalReference,
    String originalCaseType,
    String shellCaseType,
    ObjectNode caseData,
    CaseActionDecision decision
) {
}
