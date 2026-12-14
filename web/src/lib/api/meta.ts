"use client";

import { useQuery } from "@tanstack/react-query";
import { api, unwrap } from "./client";

/**
 * Sunucunun sabitleri (`GET /api/meta`, oturumsuz): şifre uzunluğu, yükleme kuralları, bildirim türleri.
 * İstemcide kopyalanmaz; oturum boyunca bir kez okunur.
 */
export function useMeta() {
  return useQuery({ queryKey: ["meta"], queryFn: () => unwrap(api.GET("/api/meta")), staleTime: Infinity });
}
