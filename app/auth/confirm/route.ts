import { NextResponse, type NextRequest } from "next/server";

// Legacy Supabase Auth callback. MOAGONGGU accounts use the Spring session.
export function GET(request: NextRequest) {
  return NextResponse.redirect(new URL("/auth/login?auth=unsupported", request.url));
}
