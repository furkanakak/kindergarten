"use client";

import { useSyncExternalStore, type ReactNode } from "react";
import { readResolved, subscribeResolved, type ResolvedTheme } from "@/lib/landing-theme";
import { SekerBulutRoot } from "@/components/ui/root";

/** Geçerli tema (Sistem / Açık / Koyu seçimi ve sistem teması); sunucuda açık sayılır. */
export function useResolvedTheme(): ResolvedTheme {
  return useSyncExternalStore(subscribeResolved, readResolved, () => "light" as ResolvedTheme);
}

/**
 * Platform Yönetimi'nin Şeker Bulut kökü (`#sb-app.t-a.pf`). Koyu temanın renk değişkenleri `<html data-lp-theme="dark">`
 * özniteliğinden gelir (head betiği boyamadan önce yazar, beyaz parlama olmaz); `dark` sınıfı tarayıcıda eklenir ve
 * tasarımın koyu temaya özgü gölge / cam ayrıntılarını (`.t-a.dark …`) açar. Uygulama ekranlarının kökü etkilenmez.
 */
export function PlatformRoot({ children }: { children: ReactNode }) {
  const theme = useResolvedTheme();
  return <SekerBulutRoot className={theme === "dark" ? "pf dark" : "pf"}>{children}</SekerBulutRoot>;
}
