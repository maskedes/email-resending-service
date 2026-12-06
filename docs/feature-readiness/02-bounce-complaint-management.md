# Bounce & Complaint Management — Readiness & Implementation

**Status:** Not complete in the reviewed delivery path.

## Existing code
- `src/workers/emailWorker.ts` sends via `sendViaBrevo()`.
- `src/services/emailService.ts` records `sent` and `failed` events.
- `src/services/webhookService.ts` supports webhook event delivery and retries.

## Gaps and corrections
A provider API success means accepted for processing, not delivered. A transient API error is not automatically a recipient bounce. Bounce/complaint events must come from an authenticated provider event or a trusted SMTP DSN.

## Implementation
1. Add a provider event endpoint, e.g. `POST /api/provider-events/brevo`, with signature/token verification, timestamp tolerance and replay protection.
2. Verify the exact provider's current webhook signing contract before implementing its signature validator.
3. Normalize provider payloads to internal events: `email.delivered`, `email.bounced`, `email.complained`, `email.deferred`.
4. Persist the raw event ID with a unique constraint so provider retries are idempotent.
5. Update the email record and append an `email_events` row in one transaction/RPC where possible.
6. Classify bounces as `hard`, `soft`, `blocked`, or `unknown`; keep provider response codes and diagnostic text.
7. Publish normalized events through the existing webhook service after persistence.

## Tests
- Valid and invalid provider signatures.
- Duplicate event delivery.
- Hard bounce, soft bounce, complaint, defer and malformed payload.
- Event for unknown email; event for another tenant.
- Provider retries do not duplicate state changes or customer webhooks.

## Acceptance
A sent message can later transition to delivered, bounced or complained based on authenticated evidence. Provider retries are safe and every transition is auditable.
