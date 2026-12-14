"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type ChangeEvent, type FormEvent } from "react";
import type { BrandingDto, BrandPalette, PaletteTemplate } from "@/api/schema";
import { api, unwrap } from "@/lib/api/client";
import { brandingStyle, contrastProblems, isHex, paletteKeyLabel, paletteKeys, type PaletteKey } from "@/lib/brand";
import { Button } from "@/components/ui/button";
import { ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Card } from "@/components/ui/layout";
import { RemoteImage } from "@/components/ui/remote-image";
import { detailKey, organizationsKey } from "./organizations";

const brandingKey = (organizationId: string) => ["platform-branding", organizationId] as const;
const MAX_LOGO_BYTES = 512 * 1024;

/**
 * Kurumun markası: ad, kuruma özel giriş adresi (kısa ad), logo ve renk paleti. Palet hazır bir şablondan
 * seçilir ya da özel girilir; okunurluk (kontrast) yazarken gösterilir, sunucu kaydederken yeniden denetler.
 * Uygulama ve web markayı her açılışta sunucudan aldığı için değişiklik yeni sürüm gerektirmez.
 */
export function OrganizationBrandingCard({ organizationId, editable }: { organizationId: string; editable: boolean }) {
  const branding = useQuery({
    queryKey: brandingKey(organizationId),
    queryFn: () => unwrap(api.GET("/api/platform/organizations/{organizationId}/branding", { params: { path: { organizationId } } })),
  });
  const templates = useQuery({
    queryKey: ["palette-templates"],
    staleTime: Infinity,
    queryFn: () => unwrap(api.GET("/api/platform/palette-templates")),
  });

  return (
    <Card title="Marka: ad, logo ve renkler" className="lg:col-span-2">
      <QueryView query={branding}>
        {(b) => (
          <QueryView query={templates}>
            {(t) => <BrandingEditor key={organizationId} organizationId={organizationId} branding={b} templates={t} editable={editable} />}
          </QueryView>
        )}
      </QueryView>
    </Card>
  );
}

function BrandingEditor(props: { organizationId: string; branding: BrandingDto; templates: PaletteTemplate[]; editable: boolean }) {
  const { organizationId, branding, templates, editable } = props;
  const queryClient = useQueryClient();
  const [displayName, setDisplayName] = useState(branding.displayName);
  const [slug, setSlug] = useState(branding.slug ?? "");
  const [paletteId, setPaletteId] = useState<string | null>(branding.paletteId ?? null);
  const [palette, setPalette] = useState<BrandPalette>(branding.palette);
  const problems = contrastProblems(palette);

  const refresh = (dto: BrandingDto) => {
    queryClient.setQueryData(brandingKey(organizationId), dto);
    // Kurum adı ayrıntı başlığında ve kurum listesinde de görünür.
    void queryClient.invalidateQueries({ queryKey: detailKey(organizationId) });
    void queryClient.invalidateQueries({ queryKey: organizationsKey });
  };
  const save = useMutation({
    mutationFn: () =>
      unwrap(
        api.PUT("/api/platform/organizations/{organizationId}/branding", {
          params: { path: { organizationId } },
          body: { displayName, slug: slug.trim() || null, paletteId, palette: paletteId ? null : palette },
        }),
      ),
    onSuccess: refresh,
  });
  const logo = useMutation({
    mutationFn: (dataBase64: string | null) =>
      unwrap(api.PUT("/api/platform/organizations/{organizationId}/logo", { params: { path: { organizationId } }, body: { dataBase64 } })),
    onSuccess: refresh,
  });
  const [logoError, setLogoError] = useState<string | null>(null);

  const pickTemplate = (t: PaletteTemplate) => {
    setPaletteId(t.id);
    setPalette(t.palette);
  };
  const setColor = (key: PaletteKey, value: string) => {
    setPaletteId(null);
    setPalette((p) => ({ ...p, [key]: value.trim().toUpperCase() }));
  };
  const onLogo = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    setLogoError(null);
    if (!["image/png", "image/jpeg", "image/webp"].includes(file.type)) return setLogoError("Logo PNG, JPEG ya da WebP olmalı (SVG kabul edilmez).");
    if (file.size > MAX_LOGO_BYTES) return setLogoError("Logo en çok 512 KB olabilir.");
    const bytes = new Uint8Array(await file.arrayBuffer());
    let binary = "";
    bytes.forEach((b) => (binary += String.fromCharCode(b)));
    logo.mutate(btoa(binary));
  };
  const submit = (e: FormEvent) => {
    e.preventDefault();
    save.mutate();
  };
  const loginUrl = slug.trim() ? `/giris?kurum=${slug.trim().toLowerCase()}` : null;

  return (
    <form onSubmit={submit} className="grid gap-6 lg:grid-cols-[1fr_280px]">
      <div className="space-y-4">
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Uygulamada görünen ad">{(id) => <Input id={id} value={displayName} maxLength={80} disabled={!editable} onChange={(e) => setDisplayName(e.target.value)} />}</Field>
          <Field label="Kısa ad (giriş adresi)" hint={loginUrl ? <span className="font-mono">{loginUrl}</span> : "Ör. papatya; küçük harf, rakam ve tire"}>
            {(id) => <Input id={id} value={slug} maxLength={40} disabled={!editable} onChange={(e) => setSlug(e.target.value.toLowerCase())} />}
          </Field>
        </div>

        <div>
          <p className="mb-2 text-sm font-medium">Hazır paletler</p>
          <div className="flex flex-wrap gap-2">
            {templates.map((t) => (
              <button
                key={t.id}
                type="button"
                disabled={!editable}
                onClick={() => pickTemplate(t)}
                aria-pressed={paletteId === t.id}
                className={`flex items-center gap-2 rounded-lg border px-2 py-1.5 text-sm ${paletteId === t.id ? "border-stone-900 ring-1 ring-stone-900" : "border-stone-200 hover:border-stone-400"}`}
              >
                <span className="flex">
                  {[t.palette.primary, t.palette.secondary, t.palette.background].map((c, i) => (
                    <span key={i} className="-ml-1 size-4 rounded-full border border-white first:ml-0" style={{ background: c }} />
                  ))}
                </span>
                {t.name}
              </button>
            ))}
            <span className={`rounded-lg border px-2 py-1.5 text-sm ${paletteId === null ? "border-stone-900 ring-1 ring-stone-900" : "border-dashed border-stone-300 text-stone-500"}`}>
              Özel palet
            </span>
          </div>
        </div>

        <div>
          <p className="mb-2 text-sm font-medium">Renkler</p>
          <div className="grid gap-2 sm:grid-cols-2">
            {paletteKeys.map((key) => (
              <label key={key} className="flex items-center gap-2 text-sm">
                <input
                  type="color"
                  aria-label={`${paletteKeyLabel[key]} seç`}
                  disabled={!editable}
                  value={isHex(palette[key]) ? palette[key] : "#000000"}
                  onChange={(e) => setColor(key, e.target.value)}
                  className="h-8 w-10 shrink-0 cursor-pointer rounded border border-stone-300 bg-white"
                />
                <Input inline value={palette[key]} maxLength={7} disabled={!editable} onChange={(e) => setColor(key, e.target.value)} className="w-24 font-mono" aria-label={paletteKeyLabel[key]} />
                <span className="text-stone-600">{paletteKeyLabel[key]}</span>
              </label>
            ))}
          </div>
        </div>

        {problems.length > 0 ? (
          <div role="alert" className="rounded-lg border border-amber-300 bg-amber-50 p-3 text-sm text-amber-900">
            <p className="font-medium">Okunurluk sorunu, palet kaydedilemez:</p>
            <ul className="mt-1 list-disc pl-5">
              {problems.map((p) => (
                <li key={p}>{p}</li>
              ))}
            </ul>
          </div>
        ) : (
          <p className="text-sm text-emerald-700">Kontrast yeterli (yazılar en az 4.5:1, düğmeler en az 3:1).</p>
        )}

        {save.error && <ErrorNotice error={save.error} />}
        {save.isSuccess && <SuccessNotice>Marka kaydedildi. Uygulama ve web bir sonraki açılışta yeni markayı gösterir.</SuccessNotice>}
        {editable && (
          <Button type="submit" disabled={save.isPending || problems.length > 0 || !displayName.trim()}>
            Markayı kaydet
          </Button>
        )}
      </div>

      <div className="space-y-4">
        <div>
          <p className="mb-2 text-sm font-medium">Önizleme</p>
          <BrandPreview name={displayName || branding.displayName} logoUrl={branding.logoUrl} palette={palette} />
        </div>
        <div className="space-y-2">
          <p className="text-sm font-medium">Logo</p>
          <p className="text-xs text-stone-500">PNG, JPEG ya da WebP; en çok 512 KB. Kare ve şeffaf zeminli logo en iyi görünür.</p>
          {editable && (
            <div className="flex flex-wrap gap-2">
              <label className="inline-flex cursor-pointer items-center rounded-lg border border-stone-300 bg-white px-3 py-1.5 text-sm hover:bg-stone-50">
                {branding.logoUrl ? "Logoyu değiştir" : "Logo yükle"}
                <input type="file" accept="image/png,image/jpeg,image/webp" className="sr-only" onChange={onLogo} disabled={logo.isPending} />
              </label>
              {branding.logoUrl && (
                <Button type="button" size="sm" variant="ghost" disabled={logo.isPending} onClick={() => logo.mutate(null)}>
                  Logoyu kaldır
                </Button>
              )}
            </div>
          )}
          {logoError && <p className="text-sm text-red-700">{logoError}</p>}
          {logo.error && <ErrorNotice error={logo.error} />}
        </div>
      </div>
    </form>
  );
}

/** Uygulama ve web'in kurumun paletiyle nasıl görüneceğinin küçük örneği. */
function BrandPreview({ name, logoUrl, palette }: { name: string; logoUrl?: string | null; palette: BrandPalette }) {
  const style = brandingStyle({ palette });
  if (!style) return <p className="text-sm text-stone-500">Geçersiz renk var; önizleme için düzeltin.</p>;
  return (
    <div style={style} className="overflow-hidden rounded-xl border border-stone-200 bg-brand-bg text-brand-ink">
      <div className="flex items-center gap-2 bg-brand px-3 py-2 text-brand-contrast">
        {logoUrl && <RemoteImage src={logoUrl} alt="" className="size-6 rounded bg-white object-contain" />}
        <span className="truncate text-sm font-semibold">{name}</span>
      </div>
      <div className="space-y-2 p-3">
        <div className="rounded-lg bg-brand-surface p-3 shadow-sm">
          <p className="text-sm font-semibold">Bugün</p>
          <p className="text-xs opacity-80">Elif kahvaltısını bitirdi, öğle uykusunda.</p>
          <span className="mt-2 inline-block rounded-full bg-brand-secondary px-2 py-0.5 text-xs text-brand-on-secondary">Geldi</span>
        </div>
        <span className="inline-block rounded-lg bg-brand px-3 py-1.5 text-xs font-medium text-brand-contrast">Kaydet</span>
      </div>
    </div>
  );
}
