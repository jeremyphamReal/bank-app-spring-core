package binhjeremy.bankappspringcore.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/** Temporary account lock after repeated wrong passwords. Override with bank.login-lockout.* properties. */
@ConfigurationProperties(prefix = "bank.login-lockout")
public record LoginLockoutProperties(
        @DefaultValue("5") int maxFailedAttempts,
        @DefaultValue("15m") Duration lockDuration
) {
}
