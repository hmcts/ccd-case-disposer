package uk.gov.hmcts.reform.ccd.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.node.ObjectNode;
import uk.gov.hmcts.reform.ccd.data.model.CaseActionDecision;
import uk.gov.hmcts.reform.ccd.data.model.CaseData;
import uk.gov.hmcts.reform.ccd.data.model.CasePlan;
import uk.gov.hmcts.reform.ccd.shell.config.ShellCaseFeature;
import uk.gov.hmcts.reform.ccd.shell.exception.ShellCaseException;
import uk.gov.hmcts.reform.ccd.shell.model.CcdCaseResponse;
import uk.gov.hmcts.reform.ccd.shell.model.ShellMappingResponse;
import uk.gov.hmcts.reform.ccd.shell.service.CcdCaseService;
import uk.gov.hmcts.reform.ccd.shell.service.ShellCaseDataMapper;
import uk.gov.hmcts.reform.ccd.shell.service.ShellDocumentService;
import uk.gov.hmcts.reform.ccd.shell.service.ShellMappingService;

import java.util.Optional;

@RequiredArgsConstructor
@Service
@Slf4j
public class CaseDisposalWorkflow {

    private final ShellMappingService shellMappingService;
    private final CaseDeletionService caseDeletionService;
    private final CcdCaseService ccdCaseService;
    private final ShellCaseFeature shellCaseFeature;
    private final ShellCaseDataMapper shellCaseDataMapper;
    private final ShellDocumentService shellDocumentService;

    public CasePlan preview(CaseData caseData) {
        return prepareCase(caseData, true);
    }

    public DisposalOutcome dispose(CaseData caseData) {
        CasePlan plan = prepareCase(caseData, false);
        return switch(plan.decision()) {
            case SKIP_SHELL, NO_SHELL_MAPPING -> deleteOriginal(caseData);
            case CREATE_SHELL -> {
                shellCaseFlow(plan);
                yield deleteOriginal(caseData);
            }
            case SHELL_ALREADY_EXISTS -> DisposalOutcome.SHELL_ALREADY_EXISTS;
            case SHELL_FAILED -> DisposalOutcome.SHELL_FAILED;
        };
    }

    private DisposalOutcome deleteOriginal(CaseData caseData) {
        caseDeletionService.deleteCaseData(caseData);
        return DisposalOutcome.DELETED;
    }

    private void shellCaseFlow(CasePlan plan) {
        shellDocumentService.appendDocumentHashes(plan.caseData());
        ccdCaseService.createShellCase(plan);
        log.info("Created shell case for original case reference: {}", plan.originalReference());
    }

    private CasePlan prepareCase(CaseData caseData, boolean logMapping) {
        if (!shellCaseFeature.enabled()) {
            return skippedShell(caseData, CaseActionDecision.SKIP_SHELL);
        }

        ShellMappingResponse mapping = shellMappingService.loadMappings(caseData.getCaseType());
        if (!mappingRequireShell(mapping, caseData)) {
            return skippedShell(caseData, CaseActionDecision.NO_SHELL_MAPPING);
        }

        Optional<Long> existingShellCase = ccdCaseService.findShellCase(
            mapping.shellCaseTypeId(), caseData.getReference());

        if (existingShellCase.isPresent()) {
            log.error("Existing shell case reference - {}", existingShellCase.get());
            return skippedShell(caseData, CaseActionDecision.SHELL_ALREADY_EXISTS);
        }

        CcdCaseResponse originalCaseData = ccdCaseService.loadCase(caseData.getReference());

        ObjectNode mappedData = shellCaseDataMapper.map(
            originalCaseData.data(), mapping.shellCaseMappings());
        if (logMapping) {
            shellCaseDataMapper.checkAndLogMapping(originalCaseData.data(), mappedData, mapping.shellCaseMappings());
        }

        if (mappedData.isEmpty()) {
            throw new ShellCaseException(
                "Mapped data is empty for case type " + caseData.getCaseType()
                    + " and case reference " + caseData.getReference()
            );
        }

        return new CasePlan(
            caseData.getReference(),
            caseData.getCaseType(),
            mapping.shellCaseTypeId(),
            mappedData,
            CaseActionDecision.CREATE_SHELL
        );
    }

    private boolean mappingRequireShell(ShellMappingResponse shellMapping, CaseData caseData) {
        String shellCaseType = shellMapping.shellCaseTypeId();
        if (shellCaseType == null) {
            log.info("No shell case mapping found for case type: {}", caseData.getCaseType());
            return false;
        }

        boolean stateMapped = shellMapping.caseStates().stream()
            .anyMatch(caseState -> caseState.name().equals(caseData.getState()));
        if (!stateMapped) {
            log.info("Case state {} is explicitly set to be excluded from shell creation", caseData.getState());
        }
        return stateMapped;
    }

    private CasePlan skippedShell(CaseData caseData, CaseActionDecision decision) {
        return new CasePlan(caseData.getReference(), caseData.getCaseType(), null, null, decision);
    }

    public enum DisposalOutcome {
        DELETED,
        SIMULATED,
        SHELL_ALREADY_EXISTS,
        SHELL_FAILED
    }
}
