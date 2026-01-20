package com.airline.rewardsquote.testutils;

import com.airline.rewardsquote.model.QuoteRequestDto;

public class QuoteRequestBuilder {

    private Double fareAmount = 1000.0;
    private String currency = "USD";
    private String cabinClass = "ECONOMY";
    private String customerTier = "SILVER";
    private String promoCode = null;

    public QuoteRequestBuilder withFareAmount(Double fareAmount) {
        this.fareAmount = fareAmount;
        return this;
    }

    public QuoteRequestBuilder withCurrency(String currency) {
        this.currency = currency;
        return this;
    }

    public QuoteRequestBuilder withCabinClass(String cabinClass) {
        this.cabinClass = cabinClass;
        return this;
    }

    public QuoteRequestBuilder withCustomerTier(String customerTier) {
        this.customerTier = customerTier;
        return this;
    }

    public QuoteRequestBuilder withPromoCode(String promoCode) {
        this.promoCode = promoCode;
        return this;
    }

    // Build the record
    public QuoteRequestDto build() {
        return new QuoteRequestDto(fareAmount, currency, cabinClass, customerTier, promoCode);
    }
}
