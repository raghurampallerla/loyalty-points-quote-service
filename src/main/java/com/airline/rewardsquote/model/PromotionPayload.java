package com.airline.rewardsquote.model;



import com.fasterxml.jackson.annotation.JsonProperty;

public record PromotionPayload(
    @JsonProperty("promoCode") String promoCode,
    @JsonProperty("bonusMultiplier") Double bonusMultiplier,
    @JsonProperty("expiryDate") String expiryDate,
    @JsonProperty("active") Boolean active
) {}