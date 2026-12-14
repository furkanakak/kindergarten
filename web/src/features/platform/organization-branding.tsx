"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type ChangeEvent, type FormEvent } from "react";
import type { BrandingDto, BrandPalette, PaletteTemplate } from "@/api/schema";
import { api, unwrap } from "@/lib/api/client";
import { brandingStyle, contrastProblems, isHex, paletteKeyLabel, paletteKeys, type PaletteKey } from "@/lib/brand";
import { Button } from "@/components/ui/button";
import { ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { bareControl, Field, Input } from "@/components/ui/form";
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
    <form onSubmit={submit} className="grid gap-[18px] lg:grid-cols-[1fr_280px]">
      <div className="grid gap-[18px]">
        <div className="grid gap-[14px] sm:grid-cols-2">
          <Field label="Uygulamada görünen ad">{(id) => <Input id={id} value={displayName} maxLength={80} disabled={!editable} onChange={(e) => setDisplayName(e.target.value)} />}</Field>
          <Field label="Kısa ad (giriş adresi)" hint={loginUrl ? <span className="font-mono">{loginUrl}</span> : "Ör. papatya; küçük harf, rakam ve tire"}>
            {(id) => <Input id={id} value={slug} maxLength={40} disabled={!editable} onChange={(e) => setSlug(e.target.value.toLowerCase())} />}
          </Field>
        </div>

        <div>
          <p className="lbl mb-2">Hazır paletler</p>
          <div className="chips" style={{ flexWrap: "wrap" }}>
            {templates.map((t) => (
              <button
                key={t.id}
                type="button"
                disabled={!editable}
                onClick={() => pickTemplate(t)}
                aria-pressed={paletteId === t.id}
                className="chip"
              >
                <span className="flex">
                  {[t.palette.primary, t.palette.secondary, t.palette.background].map((c, i) => (
                    <span key={i} className="-ml-1 size-4 rounded-full first:ml-0" style={{ background: c, boxShadow: "0 0 0 2px var(--surface)" }} />
                  ))}
                </span>
                {t.name}
              </button>
            ))}
            <span className={`chip${paletteId === null ? " on" : ""}`} style={{ cursor: "default" }}>
              Özel palet
            </span>
          </div>
        </div>

        <div>
          <p className="lbl mb-2">Renkler</p>
          <div className="grid gap-[10px] sm:grid-cols-2">
            {paletteKeys.map((key) => (
              <label key={key} className="flex items-center gap-2">
                <input
                  type="color"
                  aria-label={`${paletteKeyLabel[key]} seç`}
                  disabled={!editable}
                  value={isHex(palette[key]) ? palette[key] : "#000000"}
                  onChange={(e) => setColor(key, e.target.value)}
                  className="h-10 w-12 shrink-0 cursor-pointer rounded-[12px] border-0 bg-[var(--surface2)] p-1"
                />
                <Input inline value={palette[key]} maxLength={7} disabled={!editable} onChange={(e) => setColor(key, e.target.value)} className={`${bareControl} w-28 font-mono`} aria-label={paletteKeyLabel[key]} />
                <span className="muted" style={{ fontWeight: 700 }}>{paletteKeyLabel[key]}</span>
              </label>
            ))}
          </div>
        </div>

        {problems.length > 0 ? (
          <div role="alert" className="card flat" style={{ background: "color-mix(in srgb,var(--c2) 22%,var(--surface))", gap: 4 }}>
            <b>Okunurluk sorunu, palet kaydedilemez:</b>
            <ul className="mt-1 list-disc pl-5">
              {problems.map((p) => (
                <li key={p}>{p}</li>
              ))}
            </ul>
          </div>
        ) : (
          <p className="sb-ok">Kontrast yeterli (yazılar en az 4.5:1, düğmeler en az 3:1).</p>
        )}

        {save.error && <ErrorNotice error={save.error} />}
        {save.isSuccess && <SuccessNotice>Marka kaydedildi. Uygulama ve web bir sonraki açılışta yeni markayı gösterir.</SuccessNotice>}
        {editable && (
          <Button type="submit" disabled={save.isPending || problems.length > 0 || !displayName.trim()}>
            Markayı kaydet
          </Button>
        )}
      </div>

      <div className="grid content-start gap-[18px]">
        <div>
          <p className="lbl mb-2">Önizleme</p>
          <BrandPreview name={displayName || branding.displayName} logoUrl={branding.logoUrl} palette={palette} />
        </div>
        <div className="grid gap-[10px]">
          <p className="lbl">Logo</p>
          <p className="note">PNG, JPEG ya da WebP; en çok 512 KB. Kare ve şeffaf zeminli logo en iyi görünür.</p>
          {editable && (
            <div className="btns">
              <label className="btn s sm" style={{ cursor: "pointer" }}>
                <span>{branding.logoUrl ? "Logoyu değiştir" : "Logo yükle"}</span>
                <input type="file" accept="image/png,image/jpeg,image/webp" className="sr-only" onChange={onLogo} disabled={logo.isPending} />
              </label>
              {branding.logoUrl && (
                <Button type="button" size="sm" variant="ghost" disabled={logo.isPending} onClick={() => logo.mutate(null)}>
                  Logoyu kaldır
                </Button>
              )}
            </div>
          )}
          {logoError && <p className="text-[var(--danger)]" style={{ fontWeight: 700 }}>{logoError}</p>}
          {logo.error && <ErrorNotice error={logo.error} />}
        </div>
      </div>
    </form>
  );
}

/** Uygulama ve web'in kurumun paletiyle nasıl görüneceğinin küçük örneği. */
function BrandPreview({ name, logoUrl, palette }: { name: string; logoUrl?: string | null; palette: BrandPalette }) {
  const style = brandingStyle({ palette });
  if (!style) return <p className="muted">Geçersiz renk var; önizleme için düzeltin.</p>;
  return (
    <div style={{ ...style, borderRadius: 20, boxShadow: "0 0 0 1px var(--line)" }} className="overflow-hidden bg-brand-bg text-brand-ink">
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
