# Code correction notes — 6 December 2026

Applied to the current email API path:
- Validate recipient, subject, body types, reply-to, tags and scheduled delay before queueing.
- Cap list pagination to 100 and reject invalid offsets safely.
- Enforce strict base64 syntax and inspect SVG active-content vectors more defensively.
- Check Supabase write/read errors rather than silently returning success or zero statistics.
- Use exact-count head queries for stats rather than loading every email row into application memory.
- Add indexes for tenant-scoped email history/status and chronological event retrieval.
- Preserve the existing delivery state meaning: `sent` means accepted by the configured provider; it is not a claim that the mailbox received it. `delivered` remains reserved for authenticated downstream evidence.

Not implemented in this corrective commit:
- Idempotency, suppression, provider webhook signature verification, self-hosted SMTP cutover, or new dashboard features. These need dedicated migrations, provider-specific contracts, and integration tests; enabling them without those checks would risk lost or duplicate mail.
- Runtime TypeScript compilation and live provider/database integration tests could not be executed from the GitLab connector. Run `npm ci && npm run build` and staging send tests before deployment.
