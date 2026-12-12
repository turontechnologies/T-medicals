# Frontend architecture

Next.js 16 (App Router) · React 19 · TypeScript · Tailwind CSS 4 · shadcn/ui (Base UI) · TanStack Query · Zustand · Zod · React Hook Form · Axios

## Folder layout

```
src/
├── app/                      Routes only (App Router). Pages stay thin — compose feature components.
│   ├── (auth)/               Route group: login, password recovery …
│   ├── (dashboard)/          Route group: authenticated app shell
│   ├── layout.tsx            Root layout — mounts <AppProviders>
│   └── globals.css           Tailwind + shadcn theme tokens
├── components/
│   ├── ui/                   shadcn primitives — generated, do not hand-edit (re-add with the CLI)
│   ├── providers/            React context providers (query, theme, app-providers)
│   ├── layouts/              App shells: sidebar, header, page containers
│   ├── shared/               Reusable app-specific components (data-table, empty-state, page-header …)
│   └── features/<feature>/   Components that belong to one feature
├── config/                   env (Zod-validated), site metadata, route map
├── hooks/                    Reusable hooks; data hooks live in hooks/queries/use-<feature>.ts
├── lib/
│   ├── api/                  Axios client, ApiError, endpoint map
│   ├── query/                QueryClient factory, query-key factory
│   ├── validations/          Zod schemas: common.ts + <feature>.schema.ts
│   └── utils.ts              cn() and tiny helpers
├── services/                 <feature>.service.ts — plain async functions that call the API
├── store/                    Zustand stores — client state only
└── types/                    Shared TS types (api.ts mirrors the backend envelope)
```

## Data flow

```
Component → hook (hooks/queries) → service (services/) → api client (lib/api) → backend
                 ↑ TanStack Query           ↑ endpoints.ts         ↑ unwraps ApiResponse<T>, throws ApiError
```

1. **Endpoints** — add the path to `lib/api/endpoints.ts`.
2. **Types & schema** — response types in `types/<feature>.ts`; request validation in `lib/validations/<feature>.schema.ts` (infer the type with `z.infer`).
3. **Service** — `services/<feature>.service.ts` exports plain functions using `api.get/post/...`. No React here.
4. **Query keys** — add a block to `lib/query/query-keys.ts`.
5. **Hooks** — `hooks/queries/use-<feature>.ts` wraps the service in `useQuery` / `useMutation` and handles invalidation.
6. **Components** — use the hooks. Components never call axios or services directly.

### Example (pattern to copy)

```ts
// services/patient.service.ts
export const patientService = {
  list: (params?: PageParams) =>
    api.get<PageResponse<Patient>>(endpoints.patients.list, { params }),
  create: (body: CreatePatientInput) => api.post<Patient>(endpoints.patients.list, body),
};

// hooks/queries/use-patients.ts
export const usePatients = (params?: PageParams) =>
  useQuery({
    queryKey: queryKeys.patients.list(params),
    queryFn: () => patientService.list(params),
  });

export const useCreatePatient = () => {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: patientService.create,
    onSuccess: () => qc.invalidateQueries({ queryKey: queryKeys.patients.all }),
  });
};
```

## State rules

| Kind of state                              | Where it lives                              |
| ------------------------------------------ | ------------------------------------------- |
| Server data (anything from the API)        | TanStack Query — never copy it into Zustand |
| Global client state (auth token, UI prefs) | Zustand (`store/<name>.store.ts`)           |
| Form state                                 | React Hook Form + `zodResolver(schema)`     |
| Local UI state                             | `useState`                                  |
| URL state (filters, pagination, tabs)      | search params                               |

## Conventions

- File names: `kebab-case.tsx`; components `PascalCase`; hooks `use-thing.ts` exporting `useThing`.
- Import via the `@/` alias; no deep relative paths (`../../..`).
- Errors: every API failure is an `ApiError` (`status`, `message`, `fieldErrors`). Map `fieldErrors` onto form fields with `setError`.
- Toasts: `toast.add({ title, description, type })` from `@/components/ui/toast` (the `<Toaster>` is mounted in `AppProviders`).
- Env: read from `@/config/env`, never `process.env` directly.
- Routes: use `routes` from `@/config/routes`, never string literals.
