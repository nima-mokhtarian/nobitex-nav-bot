package io.github.nimamokhtarian.navbot.service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record NobitexMarketStatsResponse(String status,
                                         String detail,
                                         String message,
                                         Map<String, Market> stats,
                                         Map<String, Object> global) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Market(Boolean isClosed,
                         BigDecimal bestSell,
                         BigDecimal bestBuy,
                         BigDecimal volumeSrc,
                         BigDecimal volumeDst,
                         BigDecimal latest,
                         BigDecimal mark,
                         BigDecimal dayLow,
                         BigDecimal dayHigh,
                         BigDecimal dayOpen,
                         BigDecimal dayClose,
                         BigDecimal dayChange) {
    }
}
