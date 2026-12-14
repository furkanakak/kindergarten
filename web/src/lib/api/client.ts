import createClient from "openapi-fetch";
import type { ErrorResponse, paths } from "@/api/schema";

/**
 * Tip güvenli API istemcisi. Yollar, parametreler ve gövdeler sözleşmeden üretilen `paths` tipinden gelir.
 * İstekler aynı kökene, Next.js'in /bff vekiline gider (oturum çerezi orada token'a çevrilir).
 */
export const api = createClient<paths>({ baseUrl: "/bff" });

/** Sunucunun döndürdüğü hata. `message` Türkçedir ve kullanıcıya gösterilebilir. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

type Result<T> = { data?: T; error?: unknown; response: Response };

/** openapi-fetch sonucunu açar: başarılıysa veriyi döndürür, değilse [ApiError] fırlatır. */
export async function unwrap<T>(request: Promise<Result<T>>): Promise<T> {
  let result: Result<T>;
  try {
    result = await request;
  } catch {
    throw new ApiError(0, "network", "İnternet bağlantınızı kontrol edip yeniden deneyin.");
  }
  if (result.response.ok && result.data !== undefined) return result.data;
  throw toApiError(result.response.status, result.error);
}

function toApiError(status: number, body: unknown): ApiError {
  if (isErrorResponse(body)) return new ApiError(status, body.code, body.message);
  return new ApiError(status, "unknown", "Beklenmeyen bir hata oluştu.");
}

function isErrorResponse(value: unknown): value is ErrorResponse {
  return typeof value === "object" && value !== null && "code" in value && "message" in value;
}

export function errorMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : "Beklenmeyen bir hata oluştu.";
}
