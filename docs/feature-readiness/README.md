# E-NVOY Feature Readiness & Implementation Plan

This folder records the code-reviewed implementation plan for E-NVOY. It is based on the current `main` branch, not a generic starter template.

## Current architecture observed
- Express + TypeScript API in `src/`.
- Supabase is used by the email, API-key, domain and webhook services; PostgreSQL is also initialised by `src/database/db.ts` for local/legacy features.
- BullMQ + Redis queue email jobs through `src/queue/emailQueue.ts`.
- `src/services/emailService.ts` persists queued email records and events.
- `src/workers/emailWorker.ts` currently delivers through `src/services/brevo.ts`.
- Domain CRUD and SPF/DKIM/DMARC DNS checks already exist in `src/routes/domainRoutes.ts` and the domain service.
- Webhook signing/retry and dashboard pages already exist in parts of the project.

## Code-review corrections before feature work
1. **Database consistency:** the repository has both Supabase migrations and runtime PostgreSQL migrations. New feature tables must be added to the authoritative Supabase migration set and the runtime schema only if that runtime database is genuinely used for the same feature. Avoid silently creating two competing sources of truth.
2. **Delivery state accuracy:** the worker's successful provider API response currently records `sent`; that is not proof the recipient server accepted or delivered the message. Only a verified provider event or SMTP delivery response should set a stronger state such as `delivered`.
3. **Bounce and complaint evidence:** no provider event-ingestion route or suppression service was found in the reviewed email path. Do not mark messages bounced based on a generic send error; parse authenticated provider events and persist the source event.
4. **Idempotency:** `sendEmail()` creates a new UUID for every request. Retries from clients can therefore enqueue duplicate messages. Add a tenant-scoped idempotency record and unique constraint before advertising safe retries.
5. **Domain verification vs sending:** SPF/DKIM/DMARC DNS checks exist, but a DNS pass alone does not prove provider-side sender authorisation, reverse DNS, IP reputation or mailbox placement.
6. **Secrets:** the historical repository contained credential-like values in setup/test material. If any were real and have not already been rotated, rotate them. Removing a value from the latest file does not remove it from Git history.
7. **README drift:** the root README still describes SQLite and generic SMTP, while the inspected runtime uses Supabase/PostgreSQL, BullMQ/Redis and Brevo HTTPS. Update it before public release.

## Feature status summary

| Feature | Current state | Implementation priority |
|---|---|---|
| Deliverability Center | Domain DNS verification exists; no complete deliverability health model | P1 |
| Bounce & complaint handling | Not complete in reviewed email path | P1 |
| Suppression list | Not found in reviewed email path | P1 |
| Email templates | Template table/dashboard areas exist; API integration needs verification | P2 |
| Scheduling | `scheduleInMs` and BullMQ delay already exist | P2 hardening |
| Idempotency keys | Not found | P1 |
| SMTP relay | Dashboard page and SMTP-related code exist; production relay readiness unverified | P2 |
| Email analytics | Basic status counts and event logs exist | P2 |
| Customer quotas | Rate limits exist; durable plan quotas need implementation | P2 |
| Email testing tool | Test scripts and a dashboard test-send area exist; safe productised test workflow needs review | P3 |

## Recommended implementation order
1. Idempotency + suppression list + authenticated bounce/complaint ingestion.
2. Correct event/state model and deliverability monitoring.
3. Usage quotas and analytics.
4. Templates and scheduling improvements.
5. SMTP relay production hardening and a customer-facing test tool.

Each feature file explains the existing code, required corrections, implementation steps, database changes, tests and acceptance criteria. Do not deploy a feature until its migration, tenant isolation, retry behaviour and tests are complete.
