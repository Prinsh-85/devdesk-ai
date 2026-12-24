package com.devdesk.auth.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Optional environment-supplied bootstrap admin credentials (never hardcoded).
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "auth.bootstrap")
public class AuthBootstrapProperties {

    private boolean seedEnabled = true;

    private String superAdminEmail;

    private String superAdminPassword;

    private String superAdminName = "Platform Super Admin";

    private String demoAdminEmail;

    private String demoAdminPassword;

    private String demoAdminName = "Demo Company Admin";
}
