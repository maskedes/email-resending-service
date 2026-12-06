# Email Testing Tool — Readiness & Implementation

**Status:** Test scripts and a dashboard test-send area exist, but a safe, tenant-aware product feature needs verification.

## Existing code
- Repository includes test-send scripts and a dashboard test-send route under sites/links.
- The normal send pipeline supports API-key authentication, rate limits and queued delivery.

## Corrections
- Remove hardcoded test API keys and credentials from scripts. If any committed values were real and remain active, rotate them.
- Do not disable TLS certificate verification in production test clients.
- Never allow the tool to bypass suppression, tenant limits or sender-domain verification.

## Implementation
1. Add a dashboard-only “Send test” action using the authenticated user's own API key and the normal send pipeline.
2. Restrict recipient to a verified test address or require explicit confirmation for external recipients.
3. Add a sandbox mode that captures messages without external delivery, clearly marked as simulated.
4. Add preview/render checks for HTML, text fallback, links, images and attachments before sending.
5. Show queue ID, provider response, normalized events and diagnostic guidance without exposing secrets.
6. Apply rate limits, suppression checks and quotas exactly as for normal sends.
7. Add safe test fixtures and automated integration tests.

## Tests
- Unauthenticated request; cross-tenant access; suppressed recipient; unverified sender; sandbox mode; provider outage; malicious HTML; oversized attachment.

## Acceptance
A user can preview and send a controlled test email, inspect its lifecycle and troubleshoot it without bypassing production safeguards.
