# Idempotency Keys — Readiness & Implementation

**Status:** Missing in the reviewed send route. High priority.

## Existing code
- `POST /api/emails/send` calls `sendEmail()`, which generates a new UUID for every request.
- BullMQ retries jobs, but this does not prevent duplicate API requests from clients.

## Implementation
1. Accept an `Idempotency-Key` header on the send endpoint; require a bounded, printable value.
2. Create an `idempotency_records` table with tenant/API key ID, key, request hash, email ID, response JSON, status and expiry. Add a unique constraint on (API key ID, key).
3. Hash a canonical representation of the validated request. If a key is reused with a different request hash, return 409.
4. Reserve the key before creating the email record. Use a database transaction/RPC to create the email and idempotency record atomically.
5. Repeated requests with the same key and hash return the original email ID/response without enqueueing again.
6. Define retention (e.g. 24–72 hours) and cleanup policy. Never store raw credentials in the idempotency record.
7. Document behaviour for in-progress requests and queue failures.

## Tests
- Same key/same payload; same key/different payload; concurrent identical requests; queue failure; expired key; cross-tenant key collision.

## Acceptance
Client retries cannot create a second email for the same idempotency key, including under concurrent requests and transient network failures.
