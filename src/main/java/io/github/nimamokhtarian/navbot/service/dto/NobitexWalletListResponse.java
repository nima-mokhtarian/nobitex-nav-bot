package io.github.nimamokhtarian.navbot.service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record NobitexWalletListResponse(
        String status,
        String detail,
        String message,
        List<Wallet> wallets
) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Wallet(
            Long id,
            String currency,
            String balance,
            String blockedBalance,
            String activeBalance,
            BigDecimal rialBalance,
            BigDecimal rialBalanceSell,
            String depositAddress,
            String depositTag,
            List<String> depositNetworks,
            java.util.Map<String, DepositInfo> depositInfo
    ) {

        private static java.util.Optional<BigDecimal> parseDecimal(String value) {
            if (value == null || value.isBlank()) {
                return java.util.Optional.empty();
            }
            try {
                return java.util.Optional.of(new BigDecimal(value));
            } catch (NumberFormatException e) {
                return java.util.Optional.empty();
            }
        }

        public java.util.Optional<BigDecimal> balanceValue() {
            return parseDecimal(balance);
        }

        public java.util.Optional<BigDecimal> blockedBalanceValue() {
            return parseDecimal(blockedBalance);
        }

        public java.util.Optional<BigDecimal> activeBalanceValue() {
            return parseDecimal(activeBalance);
        }

        @JsonIgnoreProperties(ignoreUnknown = true)
        public record DepositInfo(String address, String tag) {
        }
    }
}
