import "server-only";
import { NextResponse } from "next/server";
import { apiBaseUrl } from "./config";

/** Ktor'a ulaşılamadığında istemciye sözleşmedeki ErrorResponse biçiminde yanıt veririz. */
export function backendUnreachable() {
  return NextResponse.json(
    { code: "backend_unreachable", message: "Sunucuya şu anda ulaşılamıyor. Biraz sonra yeniden deneyin." },
    { status: 502 },
  );
}

export async function callBackend(path: string, init: RequestInit): Promise<Response | null> {
  try {
    return await fetch(`${apiBaseUrl()}${path}`, { ...init, cache: "no-store", redirect: "manual" });
  } catch (error) {
    console.error(`API isteği başarısız: ${init.method ?? "GET"} ${path}`, error);
    return null;
  }
}
