# E-NVOY: Independent Email Delivery Infrastructure

## Project decision

E-NVOY is moving away from Brevo and toward an email delivery platform operated and controlled by E-NVOY. The goal is to own the outbound delivery path while retaining E-NVOY's API, dashboard, customer accounts, API keys, database, queue and delivery-event history.

**Status:** This document defines the target architecture and migration plan. It does not mean the production migration is complete. The current worker still uses the Brevo adapter until the code is changed and tested.

## Target architecture

```text
Customer applications
        |
        | HTTPS API + E-NVOY API key
        v
E-NVOY API (Express)
        |
        +------ Supabase (messages, customers, events)
        |
        v
Redis / BullMQ queue
        |
        v
E-NVOY delivery worker
        |
        v
E-NVOY SMTP transport (Nodemailer)
        |
        | authenticated TLS submission
        v
Our own mail server (Postfix)
        |
        v
Recipient mail servers
```

The worker will send through E-NVOY's own SMTP infrastructure, not through Brevo's HTTPS API. The SMTP server must not be an open relay.

## Migration plan

### Phase 1 — Mail server foundation

- Provision a dedicated server with a stable public IP address.
- Confirm the host permits outbound SMTP, especially TCP port 25. Some providers block it or require approval.
- Configure Postfix for outbound delivery and authenticated submission.
- Set a mail hostname such as `smtp.example.com`, with matching forward DNS and reverse DNS (PTR).
- Install a valid TLS certificate and require TLS for authenticated submission.
- Restrict relay access to authenticated E-NVOY services and authorized sender domains.
- Patch the server, restrict administration access and monitor mail queues and logs.

Replace `example.com` with a domain E-NVOY controls. Do not publish example DNS values as production records.

### Phase 2 — Domain authentication

Configure and verify:

- **SPF:** authorize the actual sending IP/hosts.
- **DKIM:** sign outbound messages; keep the private key on the server and publish only the public key in DNS.
- **DMARC:** start in monitoring mode, inspect aggregate reports, then move to enforcement when legitimate senders are aligned.
- **A/AAAA and PTR:** ensure forward and reverse DNS are consistent.
- **MX:** configure only if E-NVOY will receive mail on the domain.

Check authentication results in real recipient message headers. Do not assume DNS is correct merely because records were added.

### Phase 3 — Replace the delivery adapter

Current integration identified in the repository:

- `src/workers/emailWorker.ts` imports `sendViaBrevo` from `src/services/brevo`.
- The worker currently delegates outbound delivery to that adapter.

Implementation tasks:

1. Add `src/services/smtpTransport.ts` using a maintained SMTP client such as Nodemailer.
2. Read SMTP settings from validated environment variables only.
3. Map sender, recipient, subject, HTML, text, reply-to and supported attachments.
4. Return the SMTP message ID and record SMTP acceptance in the event history.
5. Treat temporary SMTP failures as retryable and permanent failures appropriately.
6. Make retries idempotent where possible to reduce duplicate sends.
7. Add automated tests using a local SMTP test server.
8. Keep SMTP credentials and DKIM private keys out of source control and logs.

Important: SMTP acceptance means the receiving SMTP server accepted the message for onward processing. It does not prove final inbox delivery. Track later bounces and deferrals separately.

### Phase 4 — Environment configuration

Use the deployment platform's secret manager. Never commit real values.

Example variable names (placeholders only):

```env
SMTP_HOST=smtp.example.com
SMTP_PORT=587
SMTP_SECURE=false
SMTP_USER=envoy-relay
SMTP_PASS=REPLACE_WITH_A_STRONG_SECRET
SMTP_REQUIRE_TLS=true
DEFAULT_FROM_EMAIL=noreply@example.com
DEFAULT_FROM_NAME=E-NVOY
```

For port 465, use implicit TLS (`SMTP_SECURE=true`). For port 587, use STARTTLS (`SMTP_SECURE=false`) and require TLS. Always validate the server certificate; never disable TLS certificate verification in production.

The final variable names must match the implemented transport and configuration schema.

### Phase 5 — Bounces, complaints and abuse prevention

Build provider-independent processing for:

- SMTP accepted / queued
- Delivered (only when supported by reliable downstream evidence)
- Deferred / temporary failure
- Permanent bounce
- Complaint
- Unsubscribe / suppression

Implement a bounce mailbox or equivalent inbound processing pipeline. Maintain a suppression list for hard bounces, complaints and unsubscribed recipients. Enforce API-key rate limits, sender-domain authorization, recipient validation and abuse monitoring. Follow applicable privacy, anti-spam and recipient-provider rules.

### Phase 6 — Staging and verification

Before production cutover, verify:

- SMTP authentication and TLS certificate validation.
- Messages reach controlled test inboxes.
- SPF, DKIM and DMARC pass and align.
- Invalid recipients and permanent errors are handled correctly.
- Temporary outages retry without uncontrolled duplicate sends.
- HTML, text, reply-to and attachments work.
- Bounce and complaint processing updates message records and suppression.
- Rate limits and authentication prevent unauthorized sending.
- Server queue, logs, disk, CPU, memory and IP reputation are monitored.

Start with low-volume mail to addresses E-NVOY controls. Increase volume gradually while monitoring deferrals, bounces, complaints and reputation.

### Phase 7 — Cutover and retire Brevo

Only after staging passes:

1. Deploy the SMTP adapter and securely configure production secrets.
2. Send controlled production tests and inspect raw message headers.
3. Verify authentication and server logs.
4. Switch the worker to the E-NVOY SMTP transport.
5. Monitor delivery outcomes, retries, queue depth, bounces and reputation.
6. Keep a tested rollback release during the observation window.
7. Remove the Brevo adapter, `BREVO_API_KEY` configuration and Brevo-specific docs only after confirming no production code path still uses them.

Do not remove old deployment variables or infrastructure until the new path is verified and the rollback window has ended.

## Security requirements

A previous setup/troubleshooting log in this repository contains credential-like values. Treat any real credentials committed to the repository or its history as exposed:

- Rotate SMTP passwords, API keys, deploy tokens and other exposed credentials.
- Remove secrets from tracked files and, where appropriate, clean Git history.
- Remember that deleting a secret from the latest file does not invalidate it or erase historical copies.
- Store production secrets only in a secret manager.
- Use separate credentials for development, staging and production.
- Never print secrets in logs, CI output or issue reports.
- Review runner/deploy credentials and restrict their permissions.
- Ensure Postfix cannot relay mail for unauthenticated external users.

## Files expected to change

- `src/workers/emailWorker.ts` — call the E-NVOY SMTP transport instead of Brevo.
- `src/services/smtpTransport.ts` — new SMTP transport implementation.
- `src/services/brevo.ts` — remove after all references are retired.
- `src/config/index.ts` — add validated SMTP settings; remove Brevo settings after cutover.
- `package.json` and lockfile — add the SMTP client dependency.
- `.env.example` — document placeholder variable names only.
- Tests — cover SMTP success, errors, retries, TLS and message mapping.
- Deployment configuration — securely supply SMTP secrets and document required networking.

## Definition of done

Brevo is fully retired only when:

- No production code imports or calls the Brevo adapter.
- Production no longer requires `BREVO_API_KEY`.
- The E-NVOY worker sends through its own authenticated SMTP infrastructure.
- SPF, DKIM, DMARC, TLS, bounce processing and suppression are operational.
- Tests and controlled production sends pass.
- The server is not an open relay.
- Exposed credentials have been rotated and secrets are stored securely.

## Operational reality

Owning the SMTP server does not guarantee inbox placement, unrestricted volume or acceptance by every recipient provider. E-NVOY remains responsible for IP/domain reputation, abuse prevention, bounce and complaint rates, security, availability and compliance. Some hosting providers restrict SMTP traffic.

---

**Project:** E-NVOY  
**GitLab project:** `maskedes233/email-resending-service`  
**Goal:** Operate E-NVOY's own outbound email delivery infrastructure instead of depending on Brevo.
