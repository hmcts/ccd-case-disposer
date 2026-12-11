package uk.gov.hmcts.reform.ccd;

import jakarta.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.core.env.Environment;
import uk.gov.hmcts.reform.ccd.data.entity.CaseDataEntity;
import uk.gov.hmcts.reform.ccd.helper.GlobalSearchIndexCreator;
import uk.gov.hmcts.reform.ccd.model.DocumentField;
import uk.gov.hmcts.reform.ccd.util.ProcessedCasesRecordHolder;
import uk.gov.hmcts.reform.ccd.util.SecurityUtil;
import uk.gov.hmcts.reform.ccd.utils.DatabaseTestUtils;
import uk.gov.hmcts.reform.ccd.utils.DocumentDeleteTestUtils;
import uk.gov.hmcts.reform.ccd.utils.ElasticSearchTestUtils;
import uk.gov.hmcts.reform.ccd.utils.HearingDocumentDeleteTestUtils;
import uk.gov.hmcts.reform.ccd.utils.LauTestUtils;
import uk.gov.hmcts.reform.ccd.utils.RoleDeleteTestUtils;
import uk.gov.hmcts.reform.ccd.utils.SimulationTestUtils;
import uk.gov.hmcts.reform.ccd.utils.TaskDeleteTestUtils;

import java.util.List;
import java.util.Map;

import static uk.gov.hmcts.reform.ccd.parameter.TestParameterResolver.DELETABLE_CASE_TYPES_PROPERTY;
import static uk.gov.hmcts.reform.ccd.parameter.TestParameterResolver.DELETABLE_CASE_TYPES_PROPERTY_SIMULATION;

@SuppressWarnings({"PMD.TestClassWithoutTestCases","PMD.TooManyMethods", "PMD.CouplingBetweenObjects"})
@Slf4j
public class TestDataProvider {

    private static final List<String> CONNECTION_PROPERTIES = List.of(
        "spring.datasource.url",
        "elasticsearch.hosts",
        "idam.api.url",
        "idam.s2s-auth.url",
        "remote.case-definition.host",
        "remote.document.store.host",
        "remote.role.assignment.host",
        "remote.tasks.host",
        "remote.hearing.host",
        "remote.ccd-data-store.host",
        "remote.ccd-definition-store.host",
        "remote.ccd-document-am.host",
        "create.global.search",
        "features.shell-case.enabled"
    );

    @Inject
    private SimulationTestUtils simulationTestUtils;

    @Inject
    private ElasticSearchTestUtils elasticSearchTestUtils;

    @Inject
    private DatabaseTestUtils databaseTestUtils;

    @Inject
    private DocumentDeleteTestUtils documentDeleteTestUtils;

    @Inject
    private HearingDocumentDeleteTestUtils hearingDocumentDeleteTestUtils;

    @Inject
    private RoleDeleteTestUtils roleDeleteTestUtils;

    @Inject
    private TaskDeleteTestUtils taskDeleteTestUtils;

    @Inject
    private LauTestUtils lauTestUtils;

    @Inject
    private GlobalSearchIndexCreator globalSearchIndexCreator;

    @Inject
    private SecurityUtil securityUtil;

    @Inject
    private ProcessedCasesRecordHolder processedCasesRecordHolder;

    @BeforeEach
    void clearProcessedCases() {
        processedCasesRecordHolder.clearState();
    }

    protected static void logHostConfiguration(final Environment environment, final String testClass) {
        System.getenv().entrySet().stream()
            .filter(entry -> entry.getKey().contains("HOST"))
            .sorted(Map.Entry.comparingByKey())
            .forEach(entry -> log.info("{} environment {}={}", testClass, entry.getKey(), entry.getValue()));

        CONNECTION_PROPERTIES.forEach(property -> log.info("{} resolved {}={}", testClass, property,
                                                           environment.getProperty(property)));
    }

    @SuppressWarnings("PMD.SignatureDeclareThrowsException")
    protected void setupData(final String deletableCaseTypes,
                             final String deletableCaseTypesSimulation,
                             final String scriptPath,
                             final Map<Long, List<String>> deletableDocuments,
                             final Map<Long, List<String>> deletableRoles,
                             final List<Long> rowIds,
                             final Map<String, List<Long>> indexedData,
                             final boolean isShellCaseEnabled
    ) throws Exception {
        System.clearProperty(DELETABLE_CASE_TYPES_PROPERTY);
        System.clearProperty(DELETABLE_CASE_TYPES_PROPERTY_SIMULATION);

        securityUtil.generateTokens();

        createGlobalSearchIndex();

        roleDeleteTestUtils.createRoleAssignment(deletableRoles);

        elasticSearchTestUtils.resetIndices(indexedData.keySet());

        setDeletableCaseTypes(deletableCaseTypes);
        setDeletableCaseTypesSimulation(deletableCaseTypesSimulation);
        Map<Long, List<DocumentField>> uploadDocuments  = documentDeleteTestUtils.uploadDocument(
            deletableDocuments,
            deletableCaseTypes.split(",")[0], // use first case type for document upload
            "DISPOSER_MASTER" // use default jurisdiction for document upload
        );
        if (isShellCaseEnabled) {
            for (Map.Entry<Long, List<DocumentField>> entry : uploadDocuments.entrySet()) {
                for (DocumentField documentField : entry.getValue()) {
                    databaseTestUtils.insertDataIntoDatabase(scriptPath, documentField);
                }
            }
        } else {
            databaseTestUtils.insertDataIntoDatabase(scriptPath);
        }

        databaseTestUtils.verifyDatabaseIsPopulated(rowIds);
        elasticSearchTestUtils.verifyCaseDataAreInElasticsearch(indexedData);
    }

    protected void verifyDatabaseDeletion(final List<Long> initialRowIds,
                                          final List<Long> endStateRowIds) {
        databaseTestUtils.verifyDatabaseDeletion(initialRowIds, endStateRowIds);
    }

    protected CaseDataEntity verifyShellCaseCreation(String shellCaseType, List<Long> endStateRowIds) {
        return databaseTestUtils.verifyShellCaseCreation(shellCaseType, endStateRowIds);
    }

    protected void verifyElasticsearchDeletion(final Map<String, List<Long>> deletedFromIndexed,
                                               final Map<String, List<Long>> notDeletedFromIndexed) {
        elasticSearchTestUtils.verifyElasticsearchDeletion(deletedFromIndexed, notDeletedFromIndexed);
    }

    protected void verifyDatabaseDeletionSimulation(final List<Long> simulatedEndStateRowIds) {
        simulationTestUtils.verifyDatabaseDeletionSimulation(simulatedEndStateRowIds);
    }

    protected void verifyDocumentDeletion(final Map<Long, List<String>> deletableDocuments) {
        documentDeleteTestUtils.verifyDocumentStoreDeletion(deletableDocuments);
    }

    protected void verifyOriginalCaseDocumentHasMoved(final Map<Long, List<String>> deletableDocuments) {
        documentDeleteTestUtils.verifyOriginalCaseDocumentHasMoved(deletableDocuments);
    }

    protected void verifyHearingDocumentDeletion(final Map<String, List<Long>> deletedFromIndexed) {
        hearingDocumentDeleteTestUtils.verifyHearingDocumentStoreDeletion(deletedFromIndexed);
    }

    protected void verifyRoleDeletion(final Map<Long, List<String>> deletableRoles) {
        roleDeleteTestUtils.verifyRoleAssignmentDeletion(deletableRoles);
    }

    protected void verifyTaskDeletion(List<Long> deletableRowIds) {
        taskDeleteTestUtils.verifyTasksDeletion(deletableRowIds);
    }

    protected void verifyLauLogs(final List<List<Long>> roleDeletionCaseRefs) {
        lauTestUtils.verifyLauLogs(roleDeletionCaseRefs);
    }

    private void setDeletableCaseTypes(final String value) {
        if (value != null) {
            System.setProperty(DELETABLE_CASE_TYPES_PROPERTY, value);
        }
    }

    private void setDeletableCaseTypesSimulation(final String value) {
        if (value != null) {
            System.setProperty(DELETABLE_CASE_TYPES_PROPERTY_SIMULATION, value);
        }
    }

    private void createGlobalSearchIndex() {
        globalSearchIndexCreator.createGlobalSearchIndex();
    }

    protected void deleteDocument(final String caseRef) {
        documentDeleteTestUtils.deleteDocument(caseRef);
    }

    protected void verifyShellCaseDocument(final CaseDataEntity caseDataEntity,
                                           final Map<Long, List<String>> deletableDocuments) {
        documentDeleteTestUtils.verifyShellCaseDocument(caseDataEntity, deletableDocuments);
    }

}
