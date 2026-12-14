"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type ChangeEvent } from "react";
import type { BrandingDto, PaletteTemplate } from "@/api/schema";
import { meQueryKey } from "@/components/app/app-shell";
import { api, unwrap } from "@/lib/api/client";
import { Button } from "@/components/ui/button";
import { ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Card } from "@/components/ui/layout";
import { RemoteImage } from "@/components/ui/remote-image";

const MAX_LOGO_BYTES = 512 * 1024;

/**
 * Kurum rengi ve logosu (müdür). Varsayılan "Logodan otomatik": logonun baskın rengi bizim hazır paletlerimizden
 * en yakınına oturtulur; müdür isterse başka bir hazır palet seçer. Özel renk girilemez: her palet okunurluk
 * denetiminden geçmiştir. Kayıttan sonra tema hemen değişir (menü ve başlık yeni renklere kısa bir geçişle döner).
 */
export function BrandingCard({ branding }: { branding: BrandingDto }) {
  const queryClient = useQueryClient();
  const templates = useQuery({
    queryKey: ["organization-palettes"],
    queryFn: () => unwrap(api.GET("/api/organization/branding/palettes")),
  });
  const refresh = () => queryClient.invalidateQueries({ queryKey: meQueryKey });
  const palette = useMutation({
    mutationFn: (paletteId: string | null) => unwrap(api.PUT("/api/organization/branding/palette", { body: { paletteId } })),
    onSuccess: refresh,
  });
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

  const auto = branding.paletteAuto ?? false;
  const busy = palette.isPending || logo.isPending;

  return (
    <Card title="Logo ve kurum rengi">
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
          {branding.logoColor && (
            <p className="note row" style={{ gap: 6 }}>
              Logonun rengi <span className="inline-block size-3 rounded-full" style={{ background: branding.logoColor, boxShadow: "0 0 0 1px var(--line)" }} />
              <span className="font-mono">{branding.logoColor}</span>
            </p>
          )}
        </div>
      </div>

      <div className="lbl">Renk</div>
      <QueryView query={templates}>
        {(list) => (
          <div className="chips" style={{ flexWrap: "wrap" }} role="radiogroup" aria-label="Kurum rengi">
            <PaletteChoice label="Logodan otomatik" hint={auto ? matched(list, branding.paletteId) : undefined} selected={auto} disabled={busy} onSelect={() => palette.mutate(null)} />
            {list.map((t) => (
              <PaletteChoice
                key={t.id}
                label={t.name}
                colors={[t.palette.primary, t.palette.secondary, t.palette.background]}
                selected={!auto && branding.paletteId === t.id}
                disabled={busy}
                onSelect={() => palette.mutate(t.id)}
              />
            ))}
          </div>
        )}
      </QueryView>
      <p className="note">
        Uygulama simgesi ve açılış ekranı her kurumda aynıdır; kurum rengi ve logo uygulamanın ve panelin içinde görünür.
      </p>
      {logoError && (
        <p role="alert" style={{ color: "var(--danger)", fontWeight: 700 }}>
          {logoError}
        </p>
      )}
      {palette.error && <ErrorNotice error={palette.error} />}
      {logo.error && <ErrorNotice error={logo.error} />}
    </Card>
  );
}

function matched(list: PaletteTemplate[], id: string | null | undefined) {
  const name = list.find((t) => t.id === id)?.name;
  return name ? `şu an: ${name}` : undefined;
}

function PaletteChoice(props: { label: string; hint?: string; colors?: string[]; selected: boolean; disabled: boolean; onSelect: () => void }) {
  const { label, hint, colors, selected, disabled, onSelect } = props;
  return (
    <button type="button" role="radio" aria-checked={selected} disabled={disabled} onClick={onSelect} className={`chip${selected ? " on" : ""}`}>
      {colors ? (
        <span className="flex">
          {colors.map((c, i) => (
            <span key={i} className="-ml-1 size-4 rounded-full first:ml-0" style={{ background: c, boxShadow: "0 0 0 2px var(--surface)" }} />
          ))}
        </span>
      ) : (
        <span aria-hidden className="size-4 rounded-full border-2 border-dashed" style={{ borderColor: "currentColor" }} />
      )}
      {label}
      {hint && <span style={{ fontWeight: 600, opacity: 0.8 }}>({hint})</span>}
    </button>
  );
}
