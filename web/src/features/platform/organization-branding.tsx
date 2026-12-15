"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type ChangeEvent, type FormEvent } from "react";
import type { BrandingDto } from "@/api/schema";
import { api, unwrap } from "@/lib/api/client";
import { Button } from "@/components/ui/button";
import { ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Card } from "@/components/ui/layout";
import { RemoteImage } from "@/components/ui/remote-image";
import { detailKey, organizationsKey } from "./organizations";

const brandingKey = (organizationId: string) => ["platform-branding", organizationId] as const;
const MAX_LOGO_BYTES = 512 * 1024;

/**
 * Kurumun markası: ad, kuruma özel giriş adresi (kısa ad) ve logo. Renk seçimi yoktur: uygulama ve web her kurumda
 * aynı sabit Şeker Bulut paletini kullanır. Uygulama ve web markayı her açılışta sunucudan aldığı için değişiklik
 * yeni sürüm gerektirmez.
 */
export function OrganizationBrandingCard({ organizationId, editable }: { organizationId: string; editable: boolean }) {
  const branding = useQuery({
    queryKey: brandingKey(organizationId),
    queryFn: () => unwrap(api.GET("/api/platform/organizations/{organizationId}/branding", { params: { path: { organizationId } } })),
  });

  return (
    <Card title="Marka: ad ve logo" className="lg:col-span-2">
      <QueryView query={branding}>{(b) => <BrandingEditor key={organizationId} organizationId={organizationId} branding={b} editable={editable} />}</QueryView>
    </Card>
  );
}

function BrandingEditor(props: { organizationId: string; branding: BrandingDto; editable: boolean }) {
  const { organizationId, branding, editable } = props;
  const queryClient = useQueryClient();
  const [displayName, setDisplayName] = useState(branding.displayName);
  const [slug, setSlug] = useState(branding.slug ?? "");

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
          body: { displayName, slug: slug.trim() || null },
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

        {save.error && <ErrorNotice error={save.error} />}
        {save.isSuccess && <SuccessNotice>Marka kaydedildi. Uygulama ve web bir sonraki açılışta yeni markayı gösterir.</SuccessNotice>}
        {editable && (
          <Button type="submit" disabled={save.isPending || !displayName.trim()}>
            Markayı kaydet
          </Button>
        )}
      </div>

      <div className="grid content-start gap-[18px]">
        <div className="grid gap-[10px]">
          <p className="lbl">Logo</p>
          {branding.logoUrl ? (
            <RemoteImage src={branding.logoUrl} alt="Kurum logosu" className="sb-logo sb-logo-l" />
          ) : (
            <span className="sb-avatar sb-logo-l note" style={{ borderRadius: 16 }}>
              Logo yok
            </span>
          )}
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
          {logoError && <p className="text-[var(--danger-ink)]" style={{ fontWeight: 700 }}>{logoError}</p>}
          {logo.error && <ErrorNotice error={logo.error} />}
        </div>
      </div>
    </form>
  );
}
