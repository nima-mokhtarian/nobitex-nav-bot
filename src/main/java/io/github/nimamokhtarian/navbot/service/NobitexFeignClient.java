package io.github.nimamokhtarian.navbot.service;

import io.github.nimamokhtarian.navbot.service.dto.NobitexMarketStatsResponse;
import io.github.nimamokhtarian.navbot.service.dto.NobitexWalletListResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "nobitexClient", url = "${nobitex.base-url}")
public interface NobitexFeignClient {

    @GetMapping(path = "/users/wallets/list")
    NobitexWalletListResponse getWallets(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization
    );

    @GetMapping(path = "/market/stats")
    NobitexMarketStatsResponse getMarketStats(
            @RequestParam("srcCurrency") String sourceCurrency,
            @RequestParam("dstCurrency") String destinationCurrency
    );
}
