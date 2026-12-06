# Deliverability Center — Readiness & Implementation

**Status:** Partially present. Domain DNS verification exists; a full deliverability center does not.

## Existing code
- `src/routes/domainRoutes.ts` exposes authenticated, API-key-scoped domain create/list/get/verify/delete operations.
- Domain records already include SPF, DKIM and DMARC values and verification flags.
- The dashboard has domain pages and a domain events endpoint using SSE.

## Gaps and corrections
- DNS verification is not the same as sender authorisation or inbox placement.
- Do not display “delivered” or “good reputation” based only on DNS records.
- Keep DKIM private keys secret; never expose them through API responses or logs.
- Add checks for MX/PTR and provider-side sender configuration only where the deployment can verify them reliably.

## Implementation
1. Extend the domain service with structured check results: `spf`, `dkim`, `dmarc`, `mx`, `ptr` (where available), last checked time, severity and remediation.
2. Persist individual check records or a versioned JSON result; keep the domain's existing verification fields for compatibility.
3. Add a scheduled BullMQ job to recheck domains and a manual refresh endpoint with rate limiting.
4. Add aggregate health states: `not_configured`, `needs_attention`, `healthy`, `check_failed`. Do not claim inbox placement.
5. Build a dashboard panel showing DNS record, observed value, expected value, last checked time and copyable fix instructions.
6. Emit a domain-health webhook only after the state is persisted.

## Tests
- Correct, missing, conflicting and malformed DNS records.
- Tenant A cannot read or trigger checks for Tenant B.
- DNS timeout does not crash the API or mark the domain healthy.
- Private DKIM material is absent from every public response.

## Acceptance
A user can see exactly which authentication checks pass, what failed, when checks last ran and how to fix the DNS. The UI clearly distinguishes DNS authentication from delivery reputation.
