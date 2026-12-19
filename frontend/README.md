# T-Medical — Frontend

**Author:** Adedara Samuel

Web app for the T-Medical hospital management platform: hospital workspaces (patients, consultation, pharmacy,
laboratory, finance, staff, roster, settings) and the T-Medical Super Admin console (hospitals, commission, platform users).

Next.js 16 · React 19 · TypeScript · Tailwind 4 · shadcn/ui (Base UI) · TanStack Query · Zustand · Zod

## Getting started

```bash
pnpm install
cp .env.example .env.local
pnpm dev                 # http://localhost:3000
```

Every screen works today on a built-in demo store, so no backend is needed. Sign in at `/login` with any password:

| Email                               | Role                  |
| ----------------------------------- | --------------------- |
| `tunde.bakare@harmonyspecialist.ng` | Hospital Global Admin |
| `grace.eze@harmonyspecialist.ng`    | Receptionist          |
| `ifeoma.nwosu@harmonyspecialist.ng` | Doctor                |
| `bisi.lawal@harmonyspecialist.ng`   | Pharmacist            |
| `yusuf.bello@harmonyspecialist.ng`  | Lab Scientist         |
| `ngozi.okafor@harmonyspecialist.ng` | Accountant            |
| `temitope@tmedical.ng`              | T-Medical Super Admin |

To change role without signing out, open the menu under your name in the sidebar.

## Scripts

| Script           | What it does               |
| ---------------- | -------------------------- |
| `pnpm dev`       | Dev server                 |
| `pnpm build`     | Production build           |
| `pnpm start`     | Serve the production build |
| `pnpm lint`      | ESLint                     |
| `pnpm format`    | Prettier (writes)          |
| `pnpm typecheck` | TypeScript, no emit        |

## Adding UI components

All shadcn components are installed in `src/components/ui`. To add or refresh one:

```bash
pnpm dlx shadcn@latest add <component>
```

`ui/select.tsx` and `ui/popover.tsx` carry a small local change (a `container` prop for popups inside dialogs).
Re-apply it if you regenerate them.

## Documentation

| Document                                         | For                                                     |
| ------------------------------------------------ | ------------------------------------------------------- |
| [Backend handoff](docs/backend-handoff.md)       | **Start here** if you are building the API              |
| [Domain model](docs/domain-model.md)             | Entities, fields, enums, suggested SQL Server tables    |
| [Business rules](docs/business-rules.md)         | Everything the server must enforce                      |
| [API contract](docs/api-contract.md)             | One endpoint per user action, permissions, side effects |
| [Screens and routes](docs/screens-and-routes.md) | Every screen, who sees it, what it needs                |
| [Architecture](docs/architecture.md)             | Folder layout, data flow, UI conventions                |
