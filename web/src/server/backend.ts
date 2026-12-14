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

/**
 * [client] verilirse barındırma katmanının eklediği istemci adresi (X-Forwarded-For) Ktor'a iletilir.
 * Ktor oturumsuz isteklerde (giriş, davet, ön kayıt) istek sınırını bu adrese göre sayar; bu sunucunun adresi
 * Ktor'da RATE_LIMIT_TRUSTED_PROXIES listesinde olmalıdır, yoksa başlık yok sayılır.
 */
export async function callBackend(path: string, init: RequestInit, client?: Request): Promise<Response | null> {
  const forwardedFor = client?.headers.get("x-forwarded-for");
  const headers = new Headers(init.headers);
  if (forwardedFor) headers.set("X-Forwarded-For", forwardedFor);
  try {
    return await fetch(`${apiBaseUrl()}${path}`, { ...init, headers, cache: "no-store", redirect: "manual" });
  } catch (error) {
    console.error(`API isteği başarısız: ${init.method ?? "GET"} ${path}`, error);
    return null;
  }
}
