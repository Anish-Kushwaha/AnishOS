import { NextResponse } from "next/server";

export async function GET() {
  return NextResponse.json({
    status: "ok",
    service: "anishos-web",
    version: "2.3.0",
    timestamp: new Date().toISOString()
  });
}
