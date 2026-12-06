# Customer Usage & Quotas — Readiness & Implementation

**Status:** Rate limiting exists; durable plan quotas are not established in the reviewed email path.

## Existing code
- Global Express rate limit in `src/index.ts`.
- Per-key send rate limit via `src/services/rateLimiter.ts`.
- API key usage counter increment exists in the worker.
- Email worker has concurrency limits.

## Implementation
1. Add tenant plan and quota records: monthly email allowance, per-second rate, max recipients, max attachment size, max scheduled horizon and feature flags.
2. Track usage by UTC billing period in a durable usage ledger or atomic counter table.
3. Reserve quota before queueing; release reservation if enqueue fails. Finalise usage when provider accepts the message.
4. Prevent concurrent overrun with a database transaction/RPC or atomic update condition.
5. Define whether failed, bounced, test and suppressed emails count; publish the policy.
6. Add API response headers and stable 429/402-style quota error codes (choose one consistent billing policy).
7. Add dashboard usage meter and admin plan controls with audit logs.

## Tests
- Concurrent sends at quota boundary; period rollover; enqueue failure reservation release; tenant isolation; plan downgrade; rate limit vs monthly quota.

## Acceptance
Quota enforcement is durable across restarts and multiple server instances, with transparent usage and predictable API errors.
