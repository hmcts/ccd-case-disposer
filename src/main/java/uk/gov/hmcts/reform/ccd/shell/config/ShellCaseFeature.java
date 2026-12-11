package uk.gov.hmcts.reform.ccd.shell.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "features.shell-case")
public record ShellCaseFeature(
    boolean enabled,
    String draftStateCategory,
    String triggerId
) {}
