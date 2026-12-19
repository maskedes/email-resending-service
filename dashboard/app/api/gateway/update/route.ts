import { NextResponse, type NextRequest } from 'next/server';
import { GATEWAY_UPDATE } from '@/lib/gateway-update';

// Public manifest polled by the Android gateway for over-the-air updates.
export async function GET(request: NextRequest) {
  const apkUrl = new URL('/gateway/app-release.apk', request.nextUrl.origin).toString();
  return NextResponse.json(
    { ...GATEWAY_UPDATE, apkUrl },
    { headers: { 'Cache-Control': 'public, max-age=300' } }
  );
}
