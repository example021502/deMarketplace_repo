package com.demarket.common.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Refuses to run a production profile with development defaults and warns about risky settings, so a misconfigured
 * deployment fails loudly at startup instead of silently running with a publicly known signing key.
 */
@Component
public class StartupSafetyCheck {

    private static final Logger log = LoggerFactory.getLogger(StartupSafetyCheck.class);
    private static final String DEV_JWT_PREFIX = "dev-only-secret";

    private final AppProperties props;
    private final Environment env;

    public StartupSafetyCheck(AppProperties props, Environment env) {
        this.props = props;
        this.env = env;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void check() {
        boolean prod = env.acceptsProfiles(Profiles.of("prod", "production"));
        boolean devSecret = props.getJwt().getSecret() != null && props.getJwt().getSecret().startsWith(DEV_JWT_PREFIX);

        if (prod) {
            if (devSecret) throw new IllegalStateException("JWT_SECRET must be set to a private value in production.");
            if (!props.getSecurity().isRequireHttps()) throw new IllegalStateException("REQUIRE_HTTPS must stay true in production.");
            if (props.getOtp().isLogCodes()) throw new IllegalStateException("OTP_LOG_CODES must be false in production.");
            return;
        }
        if (devSecret) log.warn("Using the development JWT secret - set JWT_SECRET before deploying anywhere reachable.");
        if (!props.getSecurity().isRequireHttps()) log.warn("HTTPS enforcement is OFF (demarket.security.require-https=false).");
        if (props.getOtp().isLogCodes()) log.warn("OTP codes are being written to the log (development only).");
    }
}
