# Publishes an Android gateway build for over-the-air updates.
#
#   .\scripts\publish-gateway-update.ps1 -VersionCode 3 -VersionName 1.0.2 -Notes "Fixed ..."
#
# It copies the signed release APK to dashboard/public/gateway/ and updates
# dashboard/lib/gateway-update.ts, so the manifest and the hosted APK always
# match. Deploy the dashboard afterwards (vercel deploy --prod).
param(
    [Parameter(Mandatory = $true)][int]$VersionCode,
    [Parameter(Mandatory = $true)][string]$VersionName,
    [string]$Notes = ""
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$apk = Join-Path $root "android-gateway\app\build\outputs\apk\release\app-release.apk"
$destDir = Join-Path $root "dashboard\public\gateway"
$manifest = Join-Path $root "dashboard\lib\gateway-update.ts"

if (-not (Test-Path $apk)) {
    throw "Release APK not found: $apk (run gradle assembleRelease first)"
}
New-Item -ItemType Directory -Force -Path $destDir | Out-Null
Copy-Item $apk (Join-Path $destDir "app-release.apk") -Force

$notes = $Notes.Replace("'", "\'")
$content = @"
/**
 * Latest Android gateway build, served at /api/gateway/update.
 *
 * Publish a new build with scripts/publish-gateway-update.ps1: it copies the
 * signed APK to public/gateway/ and updates these values in one step, so the
 * manifest can never point at a different APK than the one hosted.
 */
export const GATEWAY_UPDATE = {
  versionCode: $VersionCode,
  versionName: '$VersionName',
  notes: '$notes',
};
"@
Set-Content -Path $manifest -Value $content -Encoding UTF8

$hash = (Get-FileHash (Join-Path $destDir "app-release.apk") -Algorithm SHA256).Hash
Write-Output "Published gateway $VersionName (versionCode $VersionCode)"
Write-Output "APK: dashboard\public\gateway\app-release.apk  SHA256 $hash"
Write-Output "Manifest: dashboard\lib\gateway-update.ts"
Write-Output "Next: cd repo root; vercel deploy --prod --yes --scope maskedes233-9070s-projects"
