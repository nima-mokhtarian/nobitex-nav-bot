package io.github.nimamokhtarian.navbot.service;

import io.github.nimamokhtarian.navbot.service.dto.NobitexMarketStatsResponse;
import io.github.nimamokhtarian.navbot.service.dto.NobitexWalletListResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class NobitexClient {

    private static final String SUCCESS_STATUS = "ok";
    private static final String USDT_SYMBOL = "usdt";
    private static final String RIAL_SYMBOL = "rls";
    private static final int BALANCE_SCALE = 8;

    private final NobitexFeignClient nobitexFeignClient;
    private final ManagerService managerService;

    public Optional<BigDecimal> fetchWalletBalance() {
        Optional<String> apiKey = managerService.getApiKey();
        if (apiKey.isEmpty()) {
            return Optional.empty();
        }
        try {
            Optional<BigDecimal> totalRialBalanceOpt = fetchTotalRialBalance(apiKey.get());
            Optional<BigDecimal> usdtRialPriceOpt = fetchUsdtRialPrice();
            if (totalRialBalanceOpt.isEmpty() || usdtRialPriceOpt.isEmpty()) {
                return Optional.empty();
            }
            BigDecimal price = usdtRialPriceOpt.get();
            if (price.compareTo(BigDecimal.ZERO) <= 0) {
                log.warn("Invalid USDT/Rial price received: {}", price);
                return Optional.empty();
            }
            BigDecimal balanceInUsdt = totalRialBalanceOpt.get()
                    .divide(price, BALANCE_SCALE, RoundingMode.HALF_UP);
            return Optional.of(balanceInUsdt);
        } catch (Exception e) {
            log.error("Failed to fetch wallet balance from Nobitex", e);
            return Optional.empty();
        }
    }

    private Optional<BigDecimal> fetchTotalRialBalance(String apiKey) {
        NobitexWalletListResponse response = nobitexFeignClient.getWallets("Token " + apiKey);
        if (response == null) {
            return Optional.empty();
        }
        if (!SUCCESS_STATUS.equalsIgnoreCase(response.status())) {
            log.warn("Nobitex wallet list API returned status {}", response.status());
            return Optional.empty();
        }
        List<NobitexWalletListResponse.Wallet> wallets = response.wallets();
        if (wallets == null || wallets.isEmpty()) {
            return Optional.of(BigDecimal.ZERO);
        }
        BigDecimal total = wallets.stream()
                .map(NobitexWalletListResponse.Wallet::rialBalance)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return Optional.of(total);
    }

    private Optional<BigDecimal> fetchUsdtRialPrice() {
        NobitexMarketStatsResponse statsResponse = nobitexFeignClient.getMarketStats(USDT_SYMBOL, RIAL_SYMBOL);
        if (statsResponse == null) {
            return Optional.empty();
        }
        if (!SUCCESS_STATUS.equalsIgnoreCase(statsResponse.status())) {
            log.warn("Nobitex market stats API returned status {}", statsResponse.status());
            return Optional.empty();
        }
        Map<String, NobitexMarketStatsResponse.Market> stats = statsResponse.stats();
        if (stats == null || stats.isEmpty()) {
            return Optional.empty();
        }
        String key = "%s-%s".formatted(USDT_SYMBOL, RIAL_SYMBOL);
        NobitexMarketStatsResponse.Market market = stats.get(key);
        if (market == null || market.latest() == null) {
            log.warn("Missing market stats for key {}", key);
            return Optional.empty();
        }
        return Optional.of(market.latest());
    }
}
