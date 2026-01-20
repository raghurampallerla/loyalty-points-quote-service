package com.airline.rewardsquote.model;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ExchangeRatePayload(
    @JsonProperty("fromCurrency") String fromCurrency,
    @JsonProperty("toCurrency") String toCurrency,
    @JsonProperty("rate") Double rate,
    @JsonProperty("timestamp") String timestamp
) {}

