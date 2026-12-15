"use client";

import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { api, unwrap } from "@/lib/api/client";
import { appName } from "@/lib/brand";
import { useBrandSlug } from "@/lib/brand-slug";
import { RemoteImage } from "@/components/ui/remote-image";
import { PageHeader } from "@/components/ui/layout";
import { SekerBulutRoot } from "@/components/ui/root";
import { ThemeControl } from "@/features/landing/theme-control";
import { PlatformRoot } from "@/features/platform/platform-root";

/**
 * Giriş ve davet ekranlarının çerçevesi; kurumun adı ve logosuyla açılır (renk her kurumda aynıdır). Marka sunucudan alınır:
 * - kuruma özel derlemede NEXT_PUBLIC_ORGANIZATION_ID ile,
 * - ortak sitede kurumun kısa adıyla (/giris?kurum=papatya; tarayıcı hatırlar).
 * Marka alınamazsa ekran uygulamanın adıyla çalışır.
 * `platform`: Platform Yönetimi girişi; panelin kökünü (açık / koyu tema) ve tema seçicisini kullanır.
 */
const organizationId = process.env.NEXT_PUBLIC_ORGANIZATION_ID || null;

export function AuthFrame({ title, platform = false, children }: { title: string; platform?: boolean; children: ReactNode }) {
  const Root = platform ? PlatformRoot : SekerBulutRoot;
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
    <Root>
      <main className="sb-main nonav sb-auth">
        <PageHeader
          title={title}
          description={name}
          extra={
            branding.data?.logoUrl ? <RemoteImage src={branding.data.logoUrl} alt="" className="sb-logo sb-logo-l" /> : <span className="sb-avatar sb-logo-l" aria-hidden>{name.slice(0, 1)}</span>
          }
        />
        <div className="card" style={{ gap: 14 }}>
          {children}
        </div>
        <p className="note" style={{ textAlign: "center" }}>
          Kişisel verileriniz KVKK kapsamında korunur.
        </p>
        {platform && <ThemeControl base="sb-theme" className="sb-theme-auth" />}
      </main>
    </Root>
  );
}
