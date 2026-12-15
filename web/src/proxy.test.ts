import { NextRequest } from "next/server";
import { describe, expect, it } from "vitest";
import { PLATFORM_SESSION_COOKIE, SESSION_COOKIE } from "@/lib/session-cookie";
import { proxy } from "./proxy";

function visit(path: string, cookie?: string) {
  const request = new NextRequest(`http://localhost${path}`);
  if (cookie) request.cookies.set(cookie, "token");
  return proxy(request);
}

describe("proxy", () => {
  it("tanıtım sitesi oturumsuz açılır, girişe yönlenmez", () => {
    for (const path of ["/", "/yasal"]) {
      const response = visit(path);
      expect(response.headers.get("location"), path).toBeNull();
    }
  });

  it("oturum çerezi olsa da tanıtım sitesi olduğu gibi açılır", () => {
    expect(visit("/", SESSION_COOKIE).headers.get("location")).toBeNull();
    expect(visit("/", PLATFORM_SESSION_COOKIE).headers.get("location")).toBeNull();
  });

  it("Platform Yönetimi oturumsuz girişe yönlenir, Talepler sayfası dahil", () => {
    const response = visit("/platform/talepler");
    expect(new URL(response.headers.get("location")!).pathname).toBe("/platform/giris");
    expect(visit("/platform/talepler", PLATFORM_SESSION_COOKIE).headers.get("location")).toBeNull();
  });
});
