package uk.gov.hmcts.reform.ccd.service;


import com.google.common.collect.Lists;
import jakarta.inject.Named;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import uk.gov.hmcts.reform.ccd.data.model.CaseDataView;
import uk.gov.hmcts.reform.ccd.data.model.SimulationResult;
import uk.gov.hmcts.reform.ccd.parameter.ParameterResolver;
import uk.gov.hmcts.reform.ccd.util.ProcessedCasesRecordHolder;
import uk.gov.hmcts.reform.ccd.util.SummaryStringLogBuilder;
import uk.gov.hmcts.reform.ccd.util.log.CaseDataViewBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static uk.gov.hmcts.reform.ccd.util.LogConstants.DELETED_STATE;
import static uk.gov.hmcts.reform.ccd.util.LogConstants.FAILED_STATE;
import static uk.gov.hmcts.reform.ccd.util.LogConstants.SIMULATED_STATE;

@Named
@Slf4j
@RequiredArgsConstructor
public class CaseDeletionLoggingService {

    private final CaseDataViewBuilder caseDataViewBuilder;
    private final ParameterResolver parameterResolver;
    private final SummaryStringLogBuilder summaryStringLogBuilder;
    private final ProcessedCasesRecordHolder processedCasesRecordHolder;


    public void logCases() {

        List<SimulationResult> simulationResults = List.copyOf(processedCasesRecordHolder.getSimulationResults());
        logSimulatedCases(simulationResults);

        final List<CaseDataView> caseDataViews = buildCaseDataViews(simulationResults);

        if (caseDataViews.isEmpty()) {
            logDataIfNoDeletableOrSimulatedCasesFound();
        } else {
            final String summaryString = summaryStringLogBuilder.buildSummaryString(caseDataViews);
            log.info(summaryString);
        }
    }

    private void logSimulatedCases(List<SimulationResult> simulationResults) {
        Integer partitionSize = parameterResolver.getAppInsightsLogSize();
        log.info("Total Simulated Cases: {}", simulationResults.size());
        for (List<SimulationResult> partition : Lists.partition(simulationResults, partitionSize)) {
            String batchLog = partition.stream()
                .map(result -> String.format(
                    "Simulated case type: %s, Case ref: %s, Decision: %s",
                    result.caseType(),
                    result.caseReference(),
                    result.decision()
                ))
                .collect(Collectors.joining(System.lineSeparator()));

            log.info(batchLog);
        }
    }

    private void logDataIfNoDeletableOrSimulatedCasesFound() {
        final String summaryString = summaryStringLogBuilder
                .buildSummaryString(0, 0, 0, 0, Collections.emptyMap());
        log.info(summaryString);
    }

    private List<CaseDataView> buildCaseDataViews(List<SimulationResult> simulationResults) {
        final List<CaseDataView> caseDataViews = new ArrayList<>();

        caseDataViewBuilder.buildCaseDataViewList(
            processedCasesRecordHolder.getSuccessfullyDeletedCases(), caseDataViews, DELETED_STATE);
        simulationResults.forEach(result ->
            caseDataViews.add(new CaseDataView(result.caseType(), result.caseReference(), SIMULATED_STATE)));
        caseDataViewBuilder.buildCaseDataViewList(
            processedCasesRecordHolder.getFailedToDeleteDeletedCases(), caseDataViews, FAILED_STATE);

        return caseDataViews;
    }
}
