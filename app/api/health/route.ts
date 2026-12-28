import { NextResponse } from "next/server";

export async function GET() {
  return NextResponse.json({
    status: "ok",
    service: "anishos-web",
    version: "2.2.1",
    timestamp: new Date().toISOString()
  });
}
