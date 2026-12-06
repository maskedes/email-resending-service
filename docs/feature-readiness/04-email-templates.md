# Email Templates — Readiness & Implementation

**Status:** Partially present. A `templates` table and dashboard routes/pages are present in the repository; the reviewed Express email route does not accept a template ID.

## Existing code
- Supabase schema includes `templates` with `api_key_id`, name, subject, HTML and text.
- Dashboard contains template UI/API paths.
- `SendEmailInput` currently accepts subject/html/text directly.

## Implementation
1. Inspect and consolidate existing dashboard template handlers before adding duplicate Express routes.
2. Ensure all template reads/writes are scoped by authenticated user/API key; enforce unique name per tenant if desired.
3. Add template versioning or immutable revisions so a template edit cannot silently change a scheduled message.
4. Add a safe variable renderer with an explicit allowlist and HTML escaping by default. Do not use eval or arbitrary expressions.
5. Add `template_id` and `template_data` to send input; resolve the template, render subject/text/HTML, then pass the rendered content through the existing `sendEmail()` queue path.
6. Store the resolved template ID/version in email metadata for audit.
7. Validate missing required variables before enqueueing.

## Tests
- Tenant isolation; missing/deleted template; invalid variables.
- HTML escaping and safe rendering.
- Template edit after scheduled send does not unexpectedly alter already-rendered content.

## Acceptance
Customers can create, preview, version and send templates through the same queue pipeline without cross-tenant access or unsafe interpolation.
