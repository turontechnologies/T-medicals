# T-Medicals — Frontend

Next.js 16 · React 19 · TypeScript · Tailwind 4 · shadcn/ui · TanStack Query · Zustand · Zod

## Getting started

```bash
pnpm install
cp .env.example .env.local
pnpm dev                 # http://localhost:3000
```

The backend should be running on `http://localhost:8080` (see `../backend/README.md`).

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

## Documentation

- [Architecture, folder layout & data flow](docs/architecture.md)
