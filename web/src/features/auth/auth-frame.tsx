"use client";

import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { api, unwrap } from "@/lib/api/client";
import { appName, brandStyle } from "@/lib/brand";
import { RemoteImage } from "@/components/ui/remote-image";

/**
 * Giriş ve davet ekranlarının çerçevesi. Kuruma özel (white label) derlemede
 * NEXT_PUBLIC_ORGANIZATION_ID verilir ve ekran o kurumun adı, rengi ve logosuyla açılır.
 */
const organizationId = process.env.NEXT_PUBLIC_ORGANIZATION_ID || null;

export function AuthFrame({ title, children }: { title: string; children: ReactNode }) {
  const branding = useQuery({
    queryKey: ["branding", organizationId],
    enabled: organizationId !== null,
    queryFn: () => unwrap(api.GET("/api/organizations/{organizationId}/branding", { params: { path: { organizationId: organizationId! } } })),
  });
  const name = branding.data?.displayName ?? appName;

  return (
    <div style={brandStyle(branding.data?.primaryColor)} className="flex min-h-screen items-center justify-center bg-brand-soft p-4">
      <main className="w-full max-w-md rounded-2xl bg-white p-6 shadow-lg sm:p-8">
        <div className="mb-6 flex items-center gap-3">
          {branding.data?.logoUrl && <RemoteImage src={branding.data.logoUrl} alt="" className="size-12 rounded object-contain" />}
          <div>
            <p className="text-sm font-medium text-brand">{name}</p>
            <h1 className="text-xl font-semibold">{title}</h1>
          </div>
        </div>
        {children}
      </main>
    </div>
  );
}
