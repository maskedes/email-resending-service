# Email Analytics — Readiness & Implementation

**Status:** Basic stats and event history exist; analytics are incomplete.

## Existing code
- `getEmailStats()` in `src/services/emailService.ts` counts total, sent, failed and queued rows.
- `email_events` stores events and `GET /api/emails/:id` returns them.
- Webhook delivery events are supported.

## Gaps
- Current stats load every matching row and count in application memory; this will not scale.
- A provider API accepted response is currently labelled sent, not delivered.
- Open/click tracking requires privacy, consent and accurate event attribution; do not silently enable tracking pixels.

## Implementation
1. Add indexed, tenant-scoped aggregate queries or a daily rollup table.
2. Define metrics precisely: accepted, sent-to-provider, delivered, bounced, complained, deferred, opened and clicked.
3. Add date-range, domain, campaign/tag and status filters with bounded pagination.
4. Use provider event ingestion for delivered/bounce metrics; distinguish unknown from zero.
5. Add retention and privacy controls; make open/click tracking configurable and disclosed.
6. Cache expensive aggregates and avoid selecting full HTML/text bodies for analytics.
7. Expose dashboard charts and API stats endpoints from the same metric definitions.

## Tests
- Date boundaries/time zones; large tenant dataset; tenant isolation; event duplicates; unknown delivery status; rollup reconciliation.

## Acceptance
Dashboard and API show consistent, explainable metrics with scalable queries and clear distinction between sent and delivered.
