package com.airline.rewardsquote.handler;

import com.airline.rewardsquote.exception.RequestValidationException;
import com.airline.rewardsquote.model.ApiErrorPayload;
import com.airline.rewardsquote.model.QuoteRequestDto;
import com.airline.rewardsquote.service.RewardQuoteService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.vertx.core.Handler;
import io.vertx.core.json.Json;
import io.vertx.ext.web.RoutingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;

public class QuoteRequestHandler implements Handler<RoutingContext> {
    private static final Logger logger = LoggerFactory.getLogger(QuoteRequestHandler.class);
    private final RewardQuoteService calculationService;
    private final Counter requestCounter;
    private final Counter errorCounter;
    private final Timer requestTimer;

    public QuoteRequestHandler(RewardQuoteService calculationService, MeterRegistry meterRegistry) {
        this.calculationService = calculationService;
        this.requestCounter = Counter.builder("points_quote_requests_total")
            .description("Total number of points quote requests")
            .register(meterRegistry);
        this.errorCounter = Counter.builder("points_quote_errors_total")
            .description("Total number of points quote errors")
            .tag("type", "unknown")
            .register(meterRegistry);
        this.requestTimer = Timer.builder("points_quote_duration_seconds")
            .description("Points quote request duration")
            .register(meterRegistry);
    }

    @Override
    public void handle(RoutingContext ctx) {
        requestCounter.increment();
        Timer.Sample sample = Timer.start();

        try {
            QuoteRequestDto request = ctx.body().asJsonObject().mapTo(QuoteRequestDto.class);
            logger.info("Processing points quote request for {} {} in {}", 
                request.fareAmount(), request.currency(), request.cabinClass());

            calculationService.computeQuote(request)
                .onSuccess(calculation -> {
                    sample.stop(requestTimer);
                    ctx.response()
                        .setStatusCode(200)
                        .putHeader("Content-Type", "application/json")
                        .end(Json.encode(calculation.asDto()));
                    logger.info("Points quote successful: {} total points", calculation.totalPoints());
                })
                .onFailure(err -> {
                    sample.stop(requestTimer);
                    writeFailure(ctx, err);
                });
        } catch (Exception e) {
            sample.stop(requestTimer);
            writeFailure(ctx, e);
        }
    }

    private void writeFailure(RoutingContext ctx, Throwable err) {
        errorCounter.increment();
        
        if (err instanceof RequestValidationException) {
            logger.warn("Validation error: {}", err.getMessage());
            emitErrorPayload(ctx, 400, "VALIDATION_ERROR", err.getMessage());
        } else {
            logger.error("Unexpected error processing points quote", err);
            emitErrorPayload(ctx, 500, "INTERNAL_ERROR", "An error occurred processing your request");
        }
    }

    private void emitErrorPayload(RoutingContext ctx, int statusCode, String error, String message) {
        ApiErrorPayload errorResponse = new ApiErrorPayload(
            error,
            message,
            Instant.now().toString()
        );
        ctx.response()
            .setStatusCode(statusCode)
            .putHeader("Content-Type", "application/json")
            .end(Json.encode(errorResponse));
    }
}