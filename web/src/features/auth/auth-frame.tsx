"use client";

import { useQuery } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { api, unwrap } from "@/lib/api/client";
import { appName, brandingStyle } from "@/lib/brand";
import { useBrandSlug } from "@/lib/brand-slug";
import { RemoteImage } from "@/components/ui/remote-image";
import { PageHeader } from "@/components/ui/layout";
import { SekerBulutRoot } from "@/components/ui/root";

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
    <SekerBulutRoot style={brandingStyle(branding.data)}>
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
      </main>
    </SekerBulutRoot>
  );
}
