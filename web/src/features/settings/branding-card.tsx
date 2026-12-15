"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState, type ChangeEvent } from "react";
import type { BrandingDto } from "@/api/schema";
import { meQueryKey } from "@/components/app/app-shell";
import { api, unwrap } from "@/lib/api/client";
import { Button } from "@/components/ui/button";
import { ErrorNotice } from "@/components/ui/feedback";
import { Card } from "@/components/ui/layout";
import { RemoteImage } from "@/components/ui/remote-image";

const MAX_LOGO_BYTES = 512 * 1024;

/**
 * Kurum logosu (müdür). Renk seçimi yoktur: uygulama ve panel her kurumda aynı sabit Şeker Bulut paletini kullanır;
 * logo yalnız logo olarak görünür, rengi uygulamaya taşınmaz.
 */
export function BrandingCard({ branding }: { branding: BrandingDto }) {
  const queryClient = useQueryClient();
  const refresh = () => queryClient.invalidateQueries({ queryKey: meQueryKey });
  const logo = useMutation({
    mutationFn: (dataBase64: string | null) => unwrap(api.PUT("/api/organization/branding/logo", { body: { dataBase64 } })),
    onSuccess: refresh,
  });
  const [logoError, setLogoError] = useState<string | null>(null);

  const onLogo = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    setLogoError(null);
    if (!["image/png", "image/jpeg", "image/webp"].includes(file.type)) return setLogoError("Logo PNG, JPEG ya da WebP olmalı.");
    if (file.size > MAX_LOGO_BYTES) return setLogoError("Logo en çok 512 KB olabilir.");
    const bytes = new Uint8Array(await file.arrayBuffer());
    let binary = "";
    bytes.forEach((b) => (binary += String.fromCharCode(b)));
    logo.mutate(btoa(binary));
  };

  const busy = logo.isPending;

  return (
    <Card title="Kurum logosu">
      <div className="row" style={{ gap: 14, flexWrap: "nowrap" }}>
        {branding.logoUrl ? (
          <RemoteImage src={branding.logoUrl} alt="Kurum logosu" className="sb-logo sb-logo-l" />
        ) : (
          <span className="sb-avatar sb-logo-l note" style={{ borderRadius: 16 }}>
            Logo yok
          </span>
        )}
        <div className="grid min-w-0 gap-1">
          <div className="btns">
            <label className={`btn s sm${busy ? " opacity-60" : ""}`} style={{ cursor: busy ? "default" : "pointer" }}>
              <span>{branding.logoUrl ? "Logoyu değiştir" : "Logo yükle"}</span>
              <input type="file" accept="image/png,image/jpeg,image/webp" className="sr-only" onChange={onLogo} disabled={busy} />
            </label>
            {branding.logoUrl && (
              <Button size="sm" variant="ghost" disabled={busy} onClick={() => logo.mutate(null)}>
                Logoyu kaldır
              </Button>
            )}
          </div>
          <p className="note">PNG, JPEG ya da WebP; en çok 512 KB.</p>
        </div>
      </div>
      <p className="note">Uygulamanın renkleri her kurumda aynıdır; kurum adı ve logo uygulamanın ve panelin içinde görünür.</p>
      {logoError && (
        <p role="alert" style={{ color: "var(--danger)", fontWeight: 700 }}>
          {logoError}
        </p>
      )}
      {logo.error && <ErrorNotice error={logo.error} />}
    </Card>
  );
}
