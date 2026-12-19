/**
 * Latest Android gateway build, served at /api/gateway/update.
 *
 * Publish a new build with scripts/publish-gateway-update.ps1: it copies the
 * signed APK to public/gateway/ and updates these values in one step, so the
 * manifest can never point at a different APK than the one hosted.
 */
export const GATEWAY_UPDATE = {
  versionCode: 2,
  versionName: '1.0.1',
  notes: 'Bottom navigation (Home, Logs, Permissions, Settings), over-the-air updates and signed release builds.',
};
