# Flyway migrations

Naming: `V<version>__<description>.sql`, e.g. `V1__create_users_table.sql`.

- Never edit a migration that has been merged — add a new one.
- One logical change per file.
- Hibernate runs with `ddl-auto: validate`, so every entity change needs a migration.
