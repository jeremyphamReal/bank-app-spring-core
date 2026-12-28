package binhjeremy.bankappspringcore.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;

/** Outgoing transfer limits, in the account currency. Override with bank.transfer-limits.* properties. */
@ConfigurationProperties(prefix = "bank.transfer-limits")
public record TransferLimitProperties(
        @DefaultValue("50000000") BigDecimal perTransaction,
        @DefaultValue("200000000") BigDecimal daily
) {
}
