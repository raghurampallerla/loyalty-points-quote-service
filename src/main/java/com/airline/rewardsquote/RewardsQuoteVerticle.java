package com.airline.rewardsquote;

import com.airline.rewardsquote.handler.StatusProbeHandler;
import com.airline.rewardsquote.handler.QuoteRequestHandler;
import com.airline.rewardsquote.service.ExchangeRateClient;
import com.airline.rewardsquote.service.RewardQuoteService;
import com.airline.rewardsquote.service.PromotionClient;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.prometheus.PrometheusConfig;
import io.micrometer.prometheus.PrometheusMeterRegistry;
import io.vertx.core.AbstractVerticle;
import io.vertx.core.CompositeFuture;
import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.http.HttpServer;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.handler.BodyHandler;
import io.vertx.ext.web.handler.LoggerHandler;
import io.vertx.ext.web.handler.TimeoutHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

/**
 * RewardsQuoteVerticle is the primary deployment unit of the Vert.x application.
 *
 */
public class RewardsQuoteVerticle extends AbstractVerticle {
    private static final Logger logger = LoggerFactory.getLogger(RewardsQuoteVerticle.class);
    private HttpServer server;
    private HttpServer metricsServer;

    @Override
    public void start(Promise<Void> startPromise) {
        JsonObject config = config();
        
        // Initialize metrics
        PrometheusMeterRegistry meterRegistry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        
        // Initialize services
        ExchangeRateClient fxService = new ExchangeRateClient(vertx, config);
        PromotionClient promoService = new PromotionClient(vertx, config);
        RewardQuoteService calculationService = new RewardQuoteService(
            fxService, promoService, config
        );

        // Create routers
        Router router = createMainRouter(calculationService, meterRegistry);
        Router metricsRouter = createMetricsRouter(meterRegistry);

        // Start main server
        JsonObject httpConfig = config.getJsonObject("http");
        int port = httpConfig.getInteger("port");
        String host = httpConfig.getString("host");

        vertx.createHttpServer()
            .requestHandler(router)
            .listen(port, host)
            .onSuccess(s -> {
                server = s;
                logger.info("Points Quote Service listening on {}:{}", host, port);
                
                // Start metrics server
                startMetricsServer(metricsRouter, config, startPromise);
            })
            .onFailure(err -> {
                logger.error("Failed to start server", err);
                startPromise.fail(err);
            });
    }

    private Router createMainRouter(RewardQuoteService calculationService, MeterRegistry meterRegistry) {
        Router router = Router.router(vertx);

        // Global handlers
        router.route().handler(LoggerHandler.create());
        router.route().handler(BodyHandler.create());
        router.route().handler(TimeoutHandler.create(10000));
        router.route().handler(ctx -> {
            String requestId = ctx.request().getHeader("X-Request-ID");
            if (requestId == null || requestId.isEmpty()) {
                requestId = java.util.UUID.randomUUID().toString();
            }

            // Store requestId on the routing context and return it to the caller.
            ctx.put("X-Request-ID", requestId);
            ctx.response().putHeader("X-Request-ID", requestId);

            // Put requestId into MDC for log correlation.
            MDC.put("requestId", requestId);
            ctx.addBodyEndHandler(v -> MDC.remove("requestId"));

            ctx.next();
        });

        // Routes
        router.post("/v1/points/quote").handler(new QuoteRequestHandler(calculationService, meterRegistry));
        router.get("/health").handler(new StatusProbeHandler());

        // Error handler
        router.errorHandler(500, ctx -> {
            logger.error("Unhandled error", ctx.failure());
            // Ensure we always return a JSON payload for unhandled failures.
            // NOTE: ctx.failure() may be null (e.g., when a handler set the status code directly).
            String requestId = ctx.get("X-Request-ID");
            if (requestId == null) {
                requestId = "";
            }

            ctx.response()
                .setStatusCode(500)
                .putHeader("Content-Type", "application/json")
                .end(new JsonObject()
                    .put("error", "INTERNAL_ERROR")
                    .put("message", "An unexpected error occurred")
                    .put("requestId", requestId)
                    .encode());
        });

        return router;
    }

    private Router createMetricsRouter(PrometheusMeterRegistry meterRegistry) {
        Router router = Router.router(vertx);
        router.get("/metrics").handler(ctx -> ctx.response()
            // Prometheus exposition format.
            .putHeader("Content-Type", "text/plain; version=0.0.4; charset=utf-8")
            .end(meterRegistry.scrape()));
        return router;
    }

    private void startMetricsServer(Router metricsRouter, JsonObject config, Promise<Void> startPromise) {
        JsonObject obsConfig = config.getJsonObject("observability", new JsonObject());
        boolean metricsEnabled = obsConfig.getBoolean("metricsEnabled", false);
        if (!metricsEnabled) {
            startPromise.complete();
            return;
        }

        int metricsPort = obsConfig.getInteger("metricsPort", 9090);
        String metricsHost = obsConfig.getString("metricsHost", "0.0.0.0");
        vertx.createHttpServer()
            .requestHandler(metricsRouter)
            .listen(metricsPort, metricsHost)
            .onSuccess(s -> {
                metricsServer = s;
                logger.info("Metrics server listening on {}:{}", metricsHost, metricsPort);
                startPromise.complete();
            })
            .onFailure(err -> {
                logger.warn("Failed to start metrics server, continuing without metrics", err);
                startPromise.complete();
            });
    }

    @Override
    public void stop(Promise<Void> stopPromise) {
        logger.info("Stopping Points Quote Service...");

        Future<Void> mainServerClose = server != null
            ? server.close()
            : Future.succeededFuture();

        Future<Void> metricsServerClose = metricsServer != null
            ? metricsServer.close()
            : Future.succeededFuture();

        CompositeFuture
            .all(mainServerClose, metricsServerClose)
            .onComplete(ar -> {
                if (ar.succeeded()) {
                    logger.info("Servers stopped successfully");
                    stopPromise.complete();
                } else {
                    logger.error("Error stopping servers", ar.cause());
                    stopPromise.fail(ar.cause());
                }
            });
    }
}