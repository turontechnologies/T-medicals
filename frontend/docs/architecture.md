# Frontend architecture

**Author:** Adedara Samuel

Next.js 16 (App Router, Cache Components) · React 19 · TypeScript · Tailwind CSS 4 · shadcn/ui (Base UI) · TanStack Query · Zustand · Zod · React Hook Form · Axios

> Building the backend? Start with [backend-handoff.md](backend-handoff.md).

## Folder layout

```
src/
├── app/                      Routes only (App Router). Pages stay thin and render one screen component.
│   ├── login/                Sign-in
│   ├── (app)/                Signed-in area: layout = <AppShell> (sidebar + topbar), loading.tsx = <PageSkeleton>
│   │   ├── dashboard, patients, consultation, pharmacy, laboratory, finance, staff, roster, settings, notifications
│   │   └── admin/            Super Admin area (dashboard, hospitals, patients, finance, settings)
│   ├── layout.tsx            Root layout: fonts, <AppProviders>
│   └── globals.css           Tailwind + shadcn tokens, plus T-Medical overrides (cursor, selects, loading)
├── components/
│   ├── ui/                   shadcn primitives (generated; select/popover gained a `container` prop, see below)
│   ├── providers/            React context providers (query, theme, app-providers)
│   ├── tm/                   T-Medical building blocks: app shell, screen, data table, charts, overlay
│   │                         (dialogs and toasts), fields (Select/DatePicker/TimePicker), payment, loading, icons
│   └── screens/<area>.tsx    One file per area holding its screens and dialogs (patients, consultation, admin …)
├── config/                   env (Zod-validated), site metadata, route map (routes.ts)
├── hooks/                    Reusable hooks; data hooks go in hooks/queries/use-<feature>.ts
├── lib/
│   ├── api/                  Axios client, ApiError, endpoint map (every backend path)
│   ├── query/                QueryClient factory, query-key factory
│   ├── tm/                   Demo domain layer: core.ts (actions + rules), seed.ts, format, nav, use-tm, use-sticky
│   ├── validations/          Zod schemas: common.ts + <feature>.schema.ts
│   └── utils.ts              cn() and tiny helpers
├── services/                 <feature>.service.ts: plain async functions that call the API
├── store/                    Zustand stores: client state only (auth token)
├── styles/tmedical.css       The design's tokens and component classes (ported from the design file)
└── types/                    domain.ts (entities = API contract), api.ts (envelope, paging)
```

## The T-Medical UI layer

- **Screens** follow one pattern: `XScreen` calls `useTM()` and renders `<Screen title perm>`, which wraps the inner component.
  Pages under `app/(app)` only render the screen. Dynamic pages (`[id]`) await `params` inside `<Suspense fallback={<PageSkeleton/>}>`
  as Cache Components requires. Run `npx next typegen` after adding a route so `PageProps<"/x/[id]">` exists.
- **Actions** go through `act(() => C.someAction(...), "Success message")`. It shows a toast on success and the thrown message
  on failure. Dialogs are imperative: `openDialog(done => <MyDialog done={done} />)`.
- **Form controls:** always use `Select`, `DatePicker` and `TimePicker` from `components/tm/fields.tsx` (shadcn on Base UI),
  never native `<select>` or `<input type="date|time">`. Inside a modal, popups portal into the `<dialog>` element
  through `usePortalHost()`, because the page outside a modal dialog is inert. That is why `ui/select.tsx` and `ui/popover.tsx` accept
  `container`.
- **Loading:** `AppSplash` while the session restores, `PageSkeleton` / `TableSkeleton` for route and Suspense
  fallbacks (`components/tm/loading.tsx`).
- **Interaction:** anything clickable has `cursor: pointer` (global rule in `globals.css`), and dialogs are centred.
- **Sticky UI state** (tabs, filters, chosen period) that should survive navigation uses `useSticky(key, initial)`.
  Use `setSticky` to set it from outside React, e.g. to open a hospital on its Transactions tab.
- **Conditional classes:** `cx()` from `@/lib/tm/cx`.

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
