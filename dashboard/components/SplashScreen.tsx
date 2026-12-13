'use client';

import { usePathname } from 'next/navigation';
import { useEffect, useState } from 'react';

import EnvoyBrandLockup from './EnvoyBrandLockup';

/** sessionStorage flag so the splash only plays once per browser session. */
const STORAGE_KEY = 'envoy-splash-shown';
/** Keep the splash on screen at least this long (avoids a flash). */
const MIN_VISIBLE_MS = 350;
/** Never block the page longer than this while validating the session. */
const MAX_VISIBLE_MS = 2500;
const FADE_MS = 280;

/** Cheap local check: does a Supabase auth cookie exist? No network involved. */
function hasSessionCookie(): boolean {
  try {
    return /(?:^|;\s*)sb-[^=;]*-auth-token/.test(document.cookie);
  } catch {
    return false;
  }
}

/**
 * Branded first-load splash screen with a determinate loader.
 *
 * The bar fills through the background auth bootstrap:
 *   8%  → mounted
 *   45% → local session cookie found (no network)
 *   100% → server session check (/api/auth/me) resolved, or none needed
 *
 * It fades out as soon as the check resolves (min 350 ms, max 2.5 s), so the
 * splash never adds fixed latency to the page. Shown once per tab/session.
 */
export default function SplashScreen() {
  const pathname = usePathname();
  const [progress, setProgress] = useState(8);
  const [leaving, setLeaving] = useState(false);
  const [hidden, setHidden] = useState(false);

  useEffect(() => {
    const html = document.documentElement;
    let alreadyShown = false;
    try {
      alreadyShown = sessionStorage.getItem(STORAGE_KEY) === '1';
    } catch {
      // sessionStorage unavailable (private mode) — just show the splash.
    }

    if (alreadyShown) {
      // The pre-paint script already added this class; keep them in sync.
      html.classList.add('envoy-splash-done');
      setHidden(true);
      return;
    }

    const reduceMotion =
      typeof window.matchMedia === 'function' &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    const startedAt = performance.now();
    const timers: ReturnType<typeof setTimeout>[] = [];
    const controller = new AbortController();
    let cancelled = false;

    const finish = (to: number) => {
      if (cancelled) return;
      setProgress(to);
      const wait = Math.max(0, (reduceMotion ? 0 : MIN_VISIBLE_MS) - (performance.now() - startedAt));
      timers.push(
        setTimeout(() => {
          if (cancelled) return;
          setLeaving(true);
          timers.push(
            setTimeout(() => {
              if (cancelled) return;
              html.classList.add('envoy-splash-done');
              try {
                sessionStorage.setItem(STORAGE_KEY, '1');
              } catch {
                // ignore storage failures
              }
              setHidden(true);
            }, reduceMotion ? 0 : FADE_MS)
          );
        }, wait)
      );
    };

    // Stage 1: local session presence (instant, no network).
    if (!hasSessionCookie()) {
      finish(100);
    } else {
      setProgress(45);
      // Stage 2: validate the session server-side in the background; the bar
      // fills while it runs and the splash leaves as soon as it resolves.
      timers.push(setTimeout(() => finish(100), reduceMotion ? 600 : MAX_VISIBLE_MS));
      fetch('/api/auth/me', { cache: 'no-store', signal: controller.signal })
        .catch(() => undefined)
        .finally(() => finish(100));
    }

    return () => {
      cancelled = true;
      controller.abort();
      timers.forEach(clearTimeout);
    };
  }, [pathname]);

  if (hidden) return null;

  return (
    <div
      id="envoy-splash"
      className="envoy-splash"
      data-leaving={leaving ? 'true' : 'false'}
      role="status"
      aria-live="polite"
    >
      <div className="envoy-splash-glow" aria-hidden="true" />
      <div className="envoy-splash-inner">
        <EnvoyBrandLockup className="envoy-splash-lockup envoy-splash-mark" />
        <div
          className="envoy-splash-bar"
          aria-hidden="true"
          role="progressbar"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={progress}
        >
          <span style={{ width: `${progress}%` }} />
        </div>
        <p className="envoy-splash-hint">Preparing your workspace…</p>
      </div>
    </div>
  );
}
