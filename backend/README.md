# T-Medicals — Backend

Spring Boot 4.2 REST API (Java 21).

## Prerequisites

- JDK 21
- Docker (for the local SQL Server), or an existing SQL Server instance

Maven is not required — use the bundled wrapper (`mvnw` / `mvnw.cmd`).

## Getting started

```bash
cp .env.example .env            # fill in DB_PASSWORD and JWT_SECRET
docker compose up -d            # starts SQL Server on :1433
./mvnw spring-boot:run          # starts the API on :8080
```

Spring Boot does not read `.env` by itself: export the variables in your shell, or use your IDE's run configuration
(IntelliJ: EnvFile plugin; VS Code: `envFile` in launch.json).

## Commands

| Command | What it does |
|---|---|
| `./mvnw spring-boot:run` | Run locally (dev profile) |
| `./mvnw test` | Run tests (H2, no DB needed) |
| `./mvnw verify` | Compile + test |
| `./mvnw package` | Build `target/t-medicals-backend.jar` |
| `docker build -t t-medicals-backend .` | Build production image |

## Useful URLs (dev)

- API base: `http://localhost:8080/api/v1`
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- Health: `http://localhost:8080/actuator/health`

## Documentation

- [Architecture & conventions](docs/architecture.md)
- [Migrations](src/main/resources/db/migration/README.md)
