# API Documentation (OpenAPI)

This project includes an OpenAPI 3.0 specification at:

- `src/main/resources/openapi.yaml`

## Endpoints

- `POST /v1/points/quote` – compute a loyalty points quote
- `GET /health` – health probe
- `GET /metrics` – Prometheus metrics (served on the metrics port when enabled)

## Viewing the spec

You can paste the contents of `openapi.yaml` into any OpenAPI viewer (for example, Swagger Editor) to render interactive documentation.
