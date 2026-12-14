"use client";

import { MutationCache, QueryCache, QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState, type ReactNode } from "react";
import { ApiError } from "@/lib/api/client";
import { loginPathFor } from "@/lib/return-path";
import { moveToOpenContext } from "@/lib/api/session";

/**
 * Sunucu verisinin önbelleği. Oturum ve KVKK durumuyla ilgili hatalar burada, tek yerde ele alınır:
 * - 401 context_closed: bu kurumdaki erişim kapandı, hesabın başka kurumu var → o kuruma geçilir (çıkış yok)
 * - 401: oturum geçersiz → önbellek boşaltılır, o alanın giriş ekranı (BFF çerezi zaten temizledi)
 * - 403 consent_required: kullanıcı bilgisi yenilenir, AppShell onay ekranını açar
 */
export function Providers({ children }: { children: ReactNode }) {
  const router = useRouter();
  const [client] = useState(() => {
    const onError = (error: unknown) => {
      if (!(error instanceof ApiError)) return;
      if (error.status === 401 && error.code === "context_closed") {
        void moveToOpenContext(queryClient).then((moved) => {
          if (!moved) router.replace(loginPathFor(window.location.pathname));
          else router.replace("/");
        });
      } else if (error.status === 401) {
        queryClient.clear();
        router.replace(loginPathFor(window.location.pathname));
      } else if (error.code === "consent_required") {
        void queryClient.invalidateQueries({ queryKey: ["me"] });
      }
    };
    const queryClient: QueryClient = new QueryClient({
      queryCache: new QueryCache({ onError }),
      mutationCache: new MutationCache({ onError }),
      defaultOptions: {
        queries: {
          staleTime: 30_000,
          refetchOnWindowFocus: true,
          retry: (failureCount, error) => !(error instanceof ApiError && error.status >= 400 && error.status < 500) && failureCount < 2,
        },
      },
    });
    return queryClient;
  });
  return <QueryClientProvider client={client}>{children}</QueryClientProvider>;
}
