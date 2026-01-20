# Loyalty Points Quote Service

A Java service that generates loyalty points quotes for purchases/bookings, including currency conversion and promotional adjustments.

## Features
- Quote loyalty points for a request payload
- Configurable base currency (multi-region friendly)
- Health/Status probe endpoint for readiness/liveness checks
- Optional metrics endpoint (Prometheus-style)
- Request ID correlation for logs (MDC)

## Tech Stack
- Java
- Maven (`pom.xml`)
- Vert.x (HTTP server / routing)

## Repository Contents
- `src/` — application source code
- `pom.xml` — Maven build descriptor
- `API_DOCUMENTATION.md` — API usage and examples

## Quick Start

### Prerequisites
- Java 17+ (or the version configured in `pom.xml`)
- Maven 3.8+

### Build
```bash
mvn clean test
mvn clean package
