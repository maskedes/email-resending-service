'use client';

import { useEffect, useState } from 'react';

import EnvoyBrandLockup from './EnvoyBrandLockup';

/** sessionStorage flag so the splash only plays once per browser session. */
const STORAGE_KEY = 'envoy-splash-shown';
const MIN_VISIBLE_MS = 950;
const FADE_MS = 420;

/**
 * Branded first-load splash screen.
 *
 * Shows the E-NVOY lockup while the app boots, then fades out to reveal the
 * page. Rendered once per tab/session (subsequent client navigations skip it),
 * and skipped instantly for reduced-motion users and repeat visits.
 */
export default function SplashScreen() {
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
    const showFor = reduceMotion ? 200 : MIN_VISIBLE_MS;
    const fadeFor = reduceMotion ? 0 : FADE_MS;

    let doneTimer: ReturnType<typeof setTimeout> | undefined;
    const leaveTimer = setTimeout(() => {
      setLeaving(true);
      doneTimer = setTimeout(() => {
        html.classList.add('envoy-splash-done');
        try {
          sessionStorage.setItem(STORAGE_KEY, '1');
        } catch {
          // ignore storage failures
        }
        setHidden(true);
      }, fadeFor);
    }, showFor);

    return () => {
      clearTimeout(leaveTimer);
      if (doneTimer) clearTimeout(doneTimer);
    };
  }, []);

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
        <EnvoyBrandLockup className="envoy-splash-lockup" markClassName="envoy-splash-mark" />
        <div className="envoy-splash-bar" aria-hidden="true">
          <span />
        </div>
        <p className="envoy-splash-hint">Preparing your workspace…</p>
      </div>
    </div>
  );
}
