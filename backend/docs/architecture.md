# Backend architecture

Spring Boot 4.2 · Java 21 · SQL Server · Flyway · Spring Security (JWT) · springdoc OpenAPI

## Package layout

```
com.turontechnologies.tmedicals
├── TMedicalsBackendApplication.java
├── config/          Framework configuration (security, CORS, OpenAPI, JPA auditing, AppProperties)
├── common/          Code shared by every module — no business logic
│   ├── api/         ApiResponse<T>, PageResponse<T>
│   ├── entity/      BaseEntity (UUID id, createdAt, updatedAt, version)
│   └── exception/   ApiException hierarchy + GlobalExceptionHandler
├── security/        JWT service, auth filter, current-user helpers
└── modules/         One package per business domain (package-by-feature)
    └── <feature>/
        ├── controller/
        ├── service/
        ├── repository/
        ├── entity/
        ├── dto/
        └── mapper/
```

## Rules

1. **Controllers are thin.** Validate input (`@Valid`), call one service method, wrap the result in `ApiResponse`.
2. **Services own business logic and transactions** (`@Transactional` on service methods, `readOnly = true` for queries).
3. **Never expose entities.** Controllers accept and return DTOs (Java `record`s).
4. **Errors are thrown, not returned.** Throw an `ApiException` subclass; `GlobalExceptionHandler` builds the response.
5. **Modules talk through services**, never through another module's repository.
6. **Schema changes go through Flyway** (`src/main/resources/db/migration`). Hibernate only validates.
7. **Configuration goes in `AppProperties`**, bound from `app.*` in `application.yml`. Secrets only via env vars.
8. **All routes are under `/api/v1`.**

## Response contract

Every endpoint returns:

```json
{ "success": true, "message": null, "data": { ... }, "timestamp": "2026-01-01T00:00:00Z" }
```

Validation errors return `400` with `data` = `{ "field": "message" }`. Paginated endpoints return `PageResponse` inside `data`.

## Profiles

| Profile | Use | Notes |
|---|---|---|
| `dev` (default) | local | SQL logging, Swagger on |
| `prod` | deployed | Swagger off, no stack traces |
| `test` | `mvnw test` | H2 in SQL Server mode, Flyway off |

## Ops endpoints

- `GET /actuator/health` — liveness/readiness
- `GET /swagger-ui.html` — API docs (dev only)
