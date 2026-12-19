# T-Medicals

T-Medicals application — frontend and backend in one repository.

**Author:** Adedara Samuel

```
T-medicals/
├── frontend/   Next.js 16 · React 19 · TypeScript · shadcn/ui · TanStack Query · Zustand · Zod
└── backend/    Spring Boot 4.2 · Java 21 · SQL Server · Flyway · Spring Security (JWT)
```

## Quick start

**Backend** (port 8080)

```bash
cd backend
cp .env.example .env        # set DB_PASSWORD and JWT_SECRET, then export them
docker compose up -d        # local SQL Server
./mvnw spring-boot:run
```

**Frontend** (port 3000)

```bash
cd frontend
pnpm install
cp .env.example .env.local
pnpm dev
```

## Documentation

- [Frontend README](frontend/README.md) · [Frontend architecture](frontend/docs/architecture.md)
- **Building the API?** Start with [frontend/docs/backend-handoff.md](frontend/docs/backend-handoff.md), then the
  [domain model](frontend/docs/domain-model.md), [business rules](frontend/docs/business-rules.md) and
  [API contract](frontend/docs/api-contract.md).
- [Backend README](backend/README.md) · [Backend architecture](backend/docs/architecture.md)

## API contract

All endpoints live under `/api/v1` and return the same envelope:

```json
{ "success": true, "message": null, "data": {}, "timestamp": "..." }
```

The backend defines it in `common/api/ApiResponse.java`; the frontend mirrors it in `src/types/api.ts`
and unwraps it in `src/lib/api/client.ts`.
