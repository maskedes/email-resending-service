-- Correctness and query support for the email lifecycle.
-- This migration intentionally does not claim provider acceptance is delivery.
CREATE INDEX IF NOT EXISTS idx_emails_api_key_created
  ON public.emails(api_key_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_emails_api_key_status
  ON public.emails(api_key_id, status);
CREATE INDEX IF NOT EXISTS idx_email_events_email_timestamp
  ON public.email_events(email_id, "timestamp" ASC);
