package com.airline.rewardsquote.service;


import com.airline.rewardsquote.exception.RequestValidationException;
import com.airline.rewardsquote.model.*;
import io.vertx.core.Future;
import io.vertx.core.json.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * RewardQuoteService is responsible for calculating and managing
 * point-based values according to defined business rules.
 *
 */
public class RewardQuoteService {
    private static final Logger logger = LoggerFactory.getLogger(RewardQuoteService.class);
    /**
     * Default currency used when no configuration is provided.
     *
     * NOTE: This is a fallback only. For multi-region deployments, set the base
     * currency via configuration (business.baseCurrency) or an environment
     * variable (REWARDS_BASE_CURRENCY or BASE_CURRENCY).
     */
    private static final String DEFAULT_BASE_CURRENCY = "USD";
    private final String baseCurrency;
    
    private final ExchangeRateClient fxService;
    private final PromotionClient promoService;
    private final int maxPoints;
    private final int expiryWarningDays;

    public RewardQuoteService(ExchangeRateClient fxService, PromotionClient promoService, JsonObject config) {
        this.fxService = fxService;
        this.promoService = promoService;
        JsonObject businessConfig = config.getJsonObject("business", new JsonObject());
        this.baseCurrency = resolveBaseCurrency(businessConfig);
        this.maxPoints = businessConfig.getInteger("maxPoints");
        this.expiryWarningDays = businessConfig.getInteger("expiryWarningDays");
    }

    /**
     * Resolves base currency in the following order (highest precedence first):
     * 1) Environment variable REWARDS_BASE_CURRENCY
     * 2) Environment variable BASE_CURRENCY
     * 3) JSON config: business.baseCurrency
     * 4) DEFAULT_BASE_CURRENCY
     */
    private String resolveBaseCurrency(JsonObject businessConfig) {
        String fromEnv = firstNonBlank(
            System.getenv("REWARDS_BASE_CURRENCY"),
            System.getenv("BASE_CURRENCY")
        );

        String candidate = firstNonBlank(
            fromEnv,
            businessConfig.getString("baseCurrency"),
            DEFAULT_BASE_CURRENCY
        );

        candidate = candidate.trim().toUpperCase();
        if (candidate.length() != 3) {
            logger.warn("Invalid base currency '{}' (expected 3-letter code). Falling back to {}", candidate, DEFAULT_BASE_CURRENCY);
            return DEFAULT_BASE_CURRENCY;
        }

        if (fromEnv != null && !fromEnv.isBlank()) {
            logger.info("Base currency set via environment: {}", candidate);
        } else if (businessConfig.containsKey("baseCurrency")) {
            logger.info("Base currency set via config.json: {}", candidate);
        } else {
            logger.info("Base currency defaulted to: {}", candidate);
        }

        return candidate;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) return null;
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    public Future<RewardComputation> computeQuote(QuoteRequestDto request) {
        try {
            assertRequestIsValid(request);
        } catch (RequestValidationException e) {
            return Future.failedFuture(e);
        }

        return normalizeToBaseCurrency(request.fareAmount(), request.currency())
            .compose(convertedAmount -> {
                int basePoints = (int) Math.floor(convertedAmount);
                double fxRate = convertedAmount / request.fareAmount();
                
                return computeLevelBonus(basePoints, request.customerTier())
                    .compose(tierBonus -> computeCampaignBonus(basePoints, request.promoCode())
                        .map(promoResult -> {
                            int totalBeforeCap = basePoints + tierBonus + promoResult.bonus();
                            int finalTotal = Math.min(totalBeforeCap, maxPoints);
                            
                            List<String> warnings = new ArrayList<>(promoResult.warnings());
                            if (finalTotal < totalBeforeCap) {
                                warnings.add("POINTS_CAPPED_AT_MAX");
                                logger.info("Points capped: {} -> {}", totalBeforeCap, finalTotal);
                            }

                            return RewardComputation.builder()
                                .basePoints(basePoints)
                                .tierBonus(tierBonus)
                                .promoBonus(promoResult.bonus())
                                .totalPoints(finalTotal)
                                .effectiveFxRate(Math.round(fxRate * 100.0) / 100.0)
                                .warnings(warnings)
                                .build();
                        })
                    );
            });
    }

    private void assertRequestIsValid(QuoteRequestDto request) {
        if (request.fareAmount() == null || request.fareAmount() <= 0) {
            throw new RequestValidationException("Fare amount must be greater than zero");
        }
        
        if (request.currency() == null || request.currency().length() != 3) {
            throw new RequestValidationException("Invalid currency code");
        }

        try {
            TravelCabin.valueOf(request.cabinClass());
        } catch (Exception e) {
            throw new RequestValidationException("Invalid cabin class: " + request.cabinClass());
        }

        try {
            MemberLevel.valueOf(request.customerTier());
        } catch (Exception e) {
            throw new RequestValidationException("Invalid customer tier: " + request.customerTier());
        }
    }

    private Future<Double> normalizeToBaseCurrency(double amount, String currency) {
        if (baseCurrency.equals(currency)) {
            return Future.succeededFuture(amount);
        }

        return fxService.fetchRate(currency, baseCurrency)
            .map(rate -> amount * rate);
    }

    private Future<Integer> computeLevelBonus(int basePoints, String tierName) {
        MemberLevel tier = MemberLevel.valueOf(tierName);
        int bonus = (int) Math.floor(basePoints * tier.getMultiplier());
        logger.debug("Tier bonus calculated: {} * {} = {}", basePoints, tier.getMultiplier(), bonus);
        return Future.succeededFuture(bonus);
    }

    private Future<CampaignBonus> computeCampaignBonus(int basePoints, String promoCode) {
        return promoService.fetchPromotion(promoCode)
            .map(promoOpt -> {
                if (promoOpt.isEmpty()) {
                    return new CampaignBonus(0, List.of());
                }

                PromotionPayload promo = promoOpt.get();
                if (!promo.active()) {
                    logger.info("Promo {} is inactive", promoCode);
                    return new CampaignBonus(0, List.of("PROMO_INACTIVE"));
                }

                int bonus = (int) Math.floor(basePoints * promo.bonusMultiplier());
                List<String> warnings = new ArrayList<>();

                if (promo.expiryDate() != null) {
                    LocalDate expiryDate = LocalDate.parse(promo.expiryDate(), DateTimeFormatter.ISO_DATE);
                    long daysUntilExpiry = ChronoUnit.DAYS.between(LocalDate.now(), expiryDate);
                    
                    if (daysUntilExpiry <= expiryWarningDays && daysUntilExpiry > 0) {
                        warnings.add("PROMO_EXPIRES_SOON");
                        logger.info("Promo {} expires in {} days", promoCode, daysUntilExpiry);
                    } else if (daysUntilExpiry <= 0) {
                        warnings.add("PROMO_EXPIRED");
                        logger.info("Promo {} has expired", promoCode);
                        return new CampaignBonus(0, warnings);
                    }
                }

                logger.debug("Promo bonus calculated: {} * {} = {}", basePoints, promo.bonusMultiplier(), bonus);
                return new CampaignBonus(bonus, warnings);
            });
    }

    private record CampaignBonus(int bonus, List<String> warnings) {}
}
