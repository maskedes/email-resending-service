# SMTP Relay — Readiness & Implementation

**Status:** Dashboard route/page and SMTP-related source exist, but a production-ready public SMTP relay is not established by the reviewed code.

## Existing code
- Dashboard contains `/smtp-relay`.
- Email queue worker currently calls Brevo HTTPS API.
- Project has inbound mail support and a self-hosted setup guide.

## Critical deployment checks
A relay needs a stable outbound IP, provider/host permission for outbound TCP 25, correct PTR/reverse DNS, HELO/EHLO identity, TLS, SPF, DKIM signing, DMARC alignment, abuse controls and monitoring. A dashboard page or local Postfix installation alone is not proof of readiness.

## Implementation
1. Decide whether SMTP is a separate Postfix relay service or an SMTP listener inside the product. Prefer a separate service boundary.
2. Authenticate SMTP clients with per-tenant credentials; store only strong password hashes and support rotation/revocation.
3. Enforce sender-domain ownership, recipient limits, per-tenant rate/volume quotas and abuse detection.
4. Route accepted SMTP messages into the same durable email record + queue pipeline; do not create a second independent delivery state machine.
5. Require TLS for authenticated submission; never expose an open relay. Restrict relay destinations to authenticated, authorised senders.
6. Sign outbound mail with DKIM and publish SPF/DMARC guidance; configure PTR with the IP provider.
7. Add queue depth, deferral, rejection, bounce and reputation monitoring.

## Tests
- Unauthenticated relay denied; authenticated authorised sender accepted; spoofed From rejected; tenant quota enforced; TLS required; no open-relay path.

## Acceptance
Independent security review confirms no open relay, tenant isolation works, and a real external test confirms DNS alignment and outbound connectivity before production is enabled.
