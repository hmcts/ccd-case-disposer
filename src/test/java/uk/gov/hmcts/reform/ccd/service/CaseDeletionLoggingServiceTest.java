package uk.gov.hmcts.reform.ccd.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import uk.gov.hmcts.reform.ccd.data.model.CaseActionDecision;
import uk.gov.hmcts.reform.ccd.data.model.CaseData;
import uk.gov.hmcts.reform.ccd.data.model.CasePlan;
import uk.gov.hmcts.reform.ccd.parameter.ParameterResolver;
import uk.gov.hmcts.reform.ccd.util.ProcessedCasesRecordHolder;
import uk.gov.hmcts.reform.ccd.util.SummaryStringLogBuilder;
import uk.gov.hmcts.reform.ccd.util.log.CaseDataViewBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.reform.ccd.fixture.TestData.DELETABLE_CASE_DATA4_WITH_PAST_TTL;
import static uk.gov.hmcts.reform.ccd.fixture.TestData.DELETABLE_CASE_DATA_WITH_PAST_TTL;
import static uk.gov.hmcts.reform.ccd.fixture.TestData.DELETABLE_CASE_DATA_WITH_PAST_TTL_SIMULATION_1;
import static uk.gov.hmcts.reform.ccd.fixture.TestData.DELETABLE_CASE_DATA_WITH_PAST_TTL_SIMULATION_2;

@ExtendWith(MockitoExtension.class)
class CaseDeletionLoggingServiceTest {

    @Mock
    private ParameterResolver parameterResolver;

    private final ProcessedCasesRecordHolder processedCasesRecordHolder = new ProcessedCasesRecordHolder();
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(CaseDeletionLoggingService.class);

    private CaseDeletionLoggingService caseDeletionLoggingService;

    @BeforeEach
    void setUp() {
        appender.start();
        logger.addAppender(appender);
        when(parameterResolver.getAppInsightsLogSize()).thenReturn(10);
        caseDeletionLoggingService = new CaseDeletionLoggingService(
            new CaseDataViewBuilder(), parameterResolver, new SummaryStringLogBuilder(), processedCasesRecordHolder);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void shouldIncludeLiveDeletionsAndFailuresInTheSummary() {
        CaseData failedDeletion = DELETABLE_CASE_DATA4_WITH_PAST_TTL;
        processedCasesRecordHolder.addProcessedCase(DELETABLE_CASE_DATA_WITH_PAST_TTL);
        processedCasesRecordHolder.addFailedToDeleteCaseRef(failedDeletion);
        processedCasesRecordHolder.addProcessedCase(failedDeletion);
        processedCasesRecordHolder.addSimulatedCase(previewPlan(DELETABLE_CASE_DATA_WITH_PAST_TTL_SIMULATION_1));

        caseDeletionLoggingService.logCases();

        assertThat(loggedMessages())
            .contains("Total cases : 3", "Deleted cases : 1", "Simulated cases : 1", "Failed cases : 1");
    }

    @Test
    void shouldReportSuccessfulAndFailedPreviewsInDetailsAndSummary() {
        CaseData successfulCase = DELETABLE_CASE_DATA_WITH_PAST_TTL_SIMULATION_1;
        CaseData failedCase = DELETABLE_CASE_DATA_WITH_PAST_TTL_SIMULATION_2;
        processedCasesRecordHolder.addSimulatedCase(previewPlan(successfulCase));
        processedCasesRecordHolder.addFailedSimulatedCase(failedCase);

        caseDeletionLoggingService.logCases();

        assertThat(loggedMessages()).contains(
            "Total Simulated Cases: 2",
            "Case ref: " + successfulCase.getReference() + ", Decision: SKIP_SHELL",
            "Case ref: " + failedCase.getReference() + ", Decision: SHELL_FAILED",
            "Total cases : 2",
            "Simulated cases : 2",
            "Deleted cases : 0"
        );
    }

    @Test
    void shouldClearSuccessfulAndFailedPreviewsFromTheSummary() {
        processedCasesRecordHolder.addSimulatedCase(
            previewPlan(DELETABLE_CASE_DATA_WITH_PAST_TTL_SIMULATION_1));
        processedCasesRecordHolder.addFailedSimulatedCase(DELETABLE_CASE_DATA_WITH_PAST_TTL_SIMULATION_2);

        processedCasesRecordHolder.clearState();
        caseDeletionLoggingService.logCases();

        assertThat(loggedMessages()).contains("Total Simulated Cases: 0", "Total cases : 0", "Simulated cases : 0");
    }

    private String loggedMessages() {
        return String.join("\n", appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList());
    }

    private CasePlan previewPlan(CaseData caseData) {
        return new CasePlan(caseData.getReference(), caseData.getCaseType(), null, null, CaseActionDecision.SKIP_SHELL);
    }
}
