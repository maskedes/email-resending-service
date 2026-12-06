# Scheduled Email — Readiness & Implementation

**Status:** Core delay support already exists; needs validation and operational controls.

## Existing code
- `SendEmailInput.scheduleInMs` exists in `src/services/emailService.ts`.
- The email row stores `scheduled_at`.
- `enqueueEmail()` passes BullMQ's `delay` option.

## Corrections and implementation
1. Validate `scheduleInMs` as a finite integer within a documented range; reject negative, NaN and excessive delays.
2. Persist a canonical scheduled timestamp and use it to reconcile jobs after Redis loss/restart.
3. Add cancel/reschedule endpoints scoped to the owning API key. Use deterministic job IDs and update DB state atomically with queue operations as far as practical.
4. Add states such as `scheduled`, `queued`, `sending`, `sent`, `failed`, `cancelled`; preserve backward compatibility for existing rows.
5. Add a reconciliation worker that finds scheduled rows without a live BullMQ job and safely re-enqueues them.
6. Ensure retries do not cause duplicate provider submissions; pair with idempotency/provider idempotency where supported.

## Tests
- Immediate send; valid future send; invalid delay; cancel before execution; reschedule; Redis restart; duplicate job delivery.

## Acceptance
Scheduled emails survive worker restarts and can be safely cancelled/rescheduled with a clear status and audit trail.
