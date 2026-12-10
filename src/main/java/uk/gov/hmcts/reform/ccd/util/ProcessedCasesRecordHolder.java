package uk.gov.hmcts.reform.ccd.util;

import jakarta.inject.Named;
import lombok.Getter;
import uk.gov.hmcts.reform.ccd.data.model.CaseActionDecision;
import uk.gov.hmcts.reform.ccd.data.model.CaseData;
import uk.gov.hmcts.reform.ccd.data.model.CasePlan;
import uk.gov.hmcts.reform.ccd.data.model.SimulationResult;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Named
@Getter
public class ProcessedCasesRecordHolder {

    private final Set<Long> failedToDeleteCaseRefs = ConcurrentHashMap.newKeySet();
    private final Set<CaseData> processedCases = ConcurrentHashMap.newKeySet();

    private final Set<SimulationResult> simulationResults = ConcurrentHashMap.newKeySet();

    public void addFailedToDeleteCaseRef(final CaseData caseData) {
        failedToDeleteCaseRefs.add(caseData.getReference());
    }

    public void addProcessedCase(final CaseData caseData) {
        processedCases.add(caseData);
    }

    public List<CaseData> getSuccessfullyDeletedCases() {
        return processedCases.stream()
            .filter(caseData -> !failedToDeleteCaseRefs.contains(caseData.getReference()))
            .toList();
    }

    public List<CaseData> getFailedToDeleteDeletedCases() {
        return processedCases.stream()
            .filter(caseData -> failedToDeleteCaseRefs.contains(caseData.getReference()))
            .toList();
    }

    public void addSimulatedCase(CasePlan plan) {
        simulationResults.add(new SimulationResult(plan.originalReference(), plan.originalCaseType(), plan.decision()));
    }

    public void addFailedSimulatedCase(CaseData caseData) {
        simulationResults.add(new SimulationResult(
            caseData.getReference(), caseData.getCaseType(), CaseActionDecision.SHELL_FAILED));
    }

    // Clearing state for integration tests
    // This could be done by using @DirtiesContext annotation
    // on the tests, but it slows tests down significantly
    public void clearState() {
        failedToDeleteCaseRefs.clear();
        processedCases.clear();
        simulationResults.clear();
    }

}
