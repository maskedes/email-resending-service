# Suppression List — Readiness & Implementation

**Status:** Not found in the reviewed email send path. Required before production bulk/transactional scale.

## Existing code
- `sendEmail()` in `src/services/emailService.ts` records and queues a message.
- API-key authentication and tenant-scoped email history already exist.

## Implementation
1. Add a `suppressions` table with normalized email, scope (`global` or tenant), reason (`hard_bounce`, `complaint`, `unsubscribe`, `manual`), source event, created/updated timestamps and optional expiry.
2. Enforce uniqueness on normalized address + scope + tenant ID.
3. Check suppression before inserting the email row or enqueuing the job. Return a documented 409/422 response with a stable error type; do not reveal another tenant's suppression reason.
4. Add authenticated list, add and remove endpoints. Require elevated permission for global suppression changes.
5. Automatically suppress hard bounces and complaints from the authenticated provider-event processor. Soft bounces should use a threshold/window policy, not immediate permanent suppression.
6. Add an unsubscribe flow with signed, expiring tokens and an audit event.
7. Recheck suppression in the worker immediately before delivery to cover queued messages suppressed after enqueue.

## Tests
- Case-insensitive address matching and whitespace normalization.
- Tenant/global precedence.
- Race between enqueue and suppression insertion.
- Hard bounce and complaint automatically suppress.
- A tenant cannot view or remove another tenant's suppression.

## Acceptance
Suppressed recipients are blocked at both API acceptance and worker execution; all changes are auditable and tenant isolated.
