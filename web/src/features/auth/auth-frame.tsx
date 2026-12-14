"use client";

import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { api, unwrap } from "@/lib/api/client";
import { appName, brandingStyle } from "@/lib/brand";
import { useBrandSlug } from "@/lib/brand-slug";
import { RemoteImage } from "@/components/ui/remote-image";

/**
 * Giriş ve davet ekranlarının çerçevesi; kurumun adı, logosu ve paletiyle açılır. Marka sunucudan alınır:
 * - kuruma özel derlemede NEXT_PUBLIC_ORGANIZATION_ID ile,
 * - ortak sitede kurumun kısa adıyla (/giris?kurum=papatya; tarayıcı hatırlar).
 * Marka alınamazsa ekran varsayılan temayla çalışır.
 */
const organizationId = process.env.NEXT_PUBLIC_ORGANIZATION_ID || null;

export function AuthFrame({ title, children }: { title: string; children: ReactNode }) {
  const slug = useBrandSlug();
  const branding = useQuery({
    queryKey: ["branding", organizationId ?? slug],
    enabled: organizationId !== null || slug !== null,
    retry: false,
    queryFn: () =>
      organizationId
        ? unwrap(api.GET("/api/organizations/{organizationId}/branding", { params: { path: { organizationId } } }))
        : unwrap(api.GET("/api/brand/{slug}", { params: { path: { slug: slug! } } })),
  });
  const name = branding.data?.displayName ?? appName;

  return (
    <div style={brandingStyle(branding.data)} className="flex min-h-screen items-center justify-center bg-brand-soft p-4 text-brand-ink">
      <main className="w-full max-w-md rounded-2xl bg-brand-surface p-6 shadow-lg sm:p-8">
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
