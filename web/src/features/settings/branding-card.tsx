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
    <Card title="Logo ve kurum rengi" className="lg:col-span-2">
      <div className="flex flex-wrap items-center gap-4">
        <div className="flex size-16 items-center justify-center rounded-xl border border-stone-200 bg-white">
          {branding.logoUrl ? <RemoteImage src={branding.logoUrl} alt="Kurum logosu" className="size-14 object-contain" /> : <span className="text-xs text-stone-400">Logo yok</span>}
        </div>
        <div className="space-y-1 text-sm">
          <div className="flex flex-wrap gap-2">
            <label className="inline-flex cursor-pointer items-center rounded-lg border border-stone-300 bg-white px-3 py-1.5 hover:bg-stone-50">
              {branding.logoUrl ? "Logoyu değiştir" : "Logo yükle"}
              <input type="file" accept="image/png,image/jpeg,image/webp" className="sr-only" onChange={onLogo} disabled={busy} />
            </label>
            {branding.logoUrl && (
              <Button size="sm" variant="ghost" disabled={busy} onClick={() => logo.mutate(null)}>
                Logoyu kaldır
              </Button>
            )}
          </div>
          <p className="text-xs text-stone-500">PNG, JPEG ya da WebP; en çok 512 KB.</p>
          {branding.logoColor && (
            <p className="flex items-center gap-1.5 text-xs text-stone-600">
              Logonun rengi <span className="inline-block size-3 rounded-full border border-stone-300" style={{ background: branding.logoColor }} />
              <span className="font-mono">{branding.logoColor}</span>
            </p>
          )}
        </div>
      </div>

      <p className="mt-5 mb-2 text-sm font-medium">Renk</p>
      <QueryView query={templates}>
        {(list) => (
          <div className="flex flex-wrap gap-2" role="radiogroup" aria-label="Kurum rengi">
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
      <p className="mt-3 text-xs text-stone-500">
        Uygulama simgesi ve açılış ekranı her kurumda aynıdır; kurum rengi ve logo uygulamanın ve panelin içinde görünür.
      </p>
      <div className="mt-3 space-y-2">
        {logoError && <p className="text-sm text-red-700">{logoError}</p>}
        {palette.error && <ErrorNotice error={palette.error} />}
        {logo.error && <ErrorNotice error={logo.error} />}
      </div>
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
    <button
      type="button"
      role="radio"
      aria-checked={selected}
      disabled={disabled}
      onClick={onSelect}
      className={`flex items-center gap-2 rounded-lg border px-2 py-1.5 text-sm ${selected ? "border-stone-900 ring-1 ring-stone-900" : "border-stone-200 hover:border-stone-400"}`}
    >
      {colors ? (
        <span className="flex">
          {colors.map((c, i) => (
            <span key={i} className="-ml-1 size-4 rounded-full border border-white first:ml-0" style={{ background: c }} />
          ))}
        </span>
      ) : (
        <span aria-hidden className="size-4 rounded-full border border-dashed border-stone-400" />
      )}
      {label}
      {hint && <span className="text-xs text-stone-500">({hint})</span>}
    </button>
  );
}
