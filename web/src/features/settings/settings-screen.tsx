"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { ConsentPurpose, Feature, LegalDocumentKind, OrganizationSettingsDto } from "@/api/schema";
import { consentPurposeValues, featureValues, legalDocumentKindValues } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { consentPurposeLabel, featureLabel, legalKindLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Checkbox, Field, Input, Select, Switch, Textarea } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Card, PageHeader, Section } from "@/components/ui/layout";
import { Sheet } from "@/components/ui/sheet";
import { BrandingCard } from "./branding-card";

export function SettingsScreen() {
  const { viewer, me } = useSession();
  const query = useQuery({ queryKey: ["organization-settings"], queryFn: () => unwrap(api.GET("/api/organization/settings")) });
  return (
    <>
      <PageHeader title="Kurum ayarları" description={me.organization.branding.displayName} color={moduleColor("gear")} />
      <QueryView query={query}>
        {(settings) => (
          <>
            {can(viewer, "PUT /api/organization/branding/palette") && <BrandingCard branding={me.organization.branding} />}
            <FeaturesCard key={settings.enabledFeatures.join()} settings={settings} />
            {can(viewer, "GET /api/organization/notices") && <InstitutionNotices />}
            {can(viewer, "POST /api/legal/documents") && <PublishLegalDocument />}
          </>
        )}
      </QueryView>
    </>
  );
}

/** Kurumun açtığı modüller. Kapatılan modülün ekranı herkesten gizlenir, API'si 403 döner. */
function FeaturesCard({ settings }: { settings: OrganizationSettingsDto }) {
  const queryClient = useQueryClient();
  const [enabled, setEnabled] = useState<Set<Feature>>(new Set(settings.enabledFeatures));
  const save = useMutation({
    mutationFn: () => unwrap(api.PUT("/api/organization/features", { body: { enabled: available.filter((f) => enabled.has(f)) } })),
    onSuccess: (updated) => {
      queryClient.setQueryData(["organization-settings"], updated);
      // Menü ve ekranlar açık modüllere göre yeniden çizilsin.
      void queryClient.invalidateQueries();
    },
  });
  const toggle = (feature: Feature) =>
    setEnabled((current) => {
      const next = new Set(current);
      if (next.has(feature)) next.delete(feature);
      else next.add(feature);
      return next;
    });
  // Yalnızca kurumun paketindeki modüller açılıp kapatılabilir (paket Platform Yönetimi'nde belirlenir).
  const available = featureValues.filter((f) => (settings.availableFeatures ?? []).includes(f));
  const changed = available.some((f) => enabled.has(f) !== settings.enabledFeatures.includes(f));

  return (
    <Section title="Modüller">
      <p className="muted">Kapattığınız modül veli ve personel ekranlarından kalkar; kayıtlı veriler silinmez.</p>
      <Card className="gap-0">
        {available.map((f) => (
          <Switch key={f} label={featureLabel[f]} checked={enabled.has(f)} onChange={() => toggle(f)} />
        ))}
      </Card>
      {available.length < featureValues.length && (
        <p className="note">
          Paketinizde olmayan modüller: {featureValues.filter((f) => !available.includes(f)).map((f) => featureLabel[f]).join(", ")}.
        </p>
      )}
      {save.isError && <ErrorNotice error={save.error} />}
      {save.isSuccess && !changed && <SuccessNotice>Modüller güncellendi.</SuccessNotice>}
      <Button fill icon="check" busy={save.isPending} disabled={!changed} onClick={() => save.mutate()}>
        Kaydet
      </Button>
    </Section>
  );
}

/**
 * KVKK metninin yeni sürümünü yayınlama. Yayınlanınca ilgili herkesten yeniden karar istenir.
 * Metinler hukuki danışmanın onayından geçmiş olmalı (bkz. docs/kvkk.md).
 */
function PublishLegalDocument() {
  const queryClient = useQueryClient();
  const [kind, setKind] = useState<LegalDocumentKind>("PRIVACY_NOTICE");
  const [purpose, setPurpose] = useState<ConsentPurpose>("GENERAL");
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [confirmed, setConfirmed] = useState(false);
  // Form alt sayfada açılır (bütün ekleme formları gibi); sonuç kartta kalır.
  const [open, setOpen] = useState(false);

  const publish = useMutation({
    mutationFn: () => unwrap(api.POST("/api/legal/documents", { body: { kind, purpose, title: title.trim(), body: body.trim() } })),
    onSuccess: () => {
      setOpen(false);
      setTitle("");
      setBody("");
      setConfirmed(false);
      void queryClient.invalidateQueries({ queryKey: ["legal-documents"] });
      void queryClient.invalidateQueries({ queryKey: ["me"] });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    publish.mutate();
  };

  return (
    <Card title="KVKK metni yayınla">
      <p className="muted">Aydınlatma metni ya da açık rıza metninin yeni sürümü; yayınlanınca ilgili herkesten yeniden karar istenir.</p>
      {publish.isSuccess && (
        <SuccessNotice>
          “{publish.data.title}” sürüm {publish.data.version} yayınlandı.
        </SuccessNotice>
      )}
      <div>
        <Button icon="plus" onClick={() => setOpen(true)}>
          Yeni sürüm
        </Button>
      </div>
      <Sheet open={open} onClose={() => setOpen(false)} title="KVKK metni yayınla">
        <form onSubmit={submit} className="grid gap-[14px]">
          <div className="grid gap-[14px] sm:grid-cols-2">
            <Field label="Tür">
              {(id) => (
                <Select id={id} value={kind} onChange={(e) => setKind(e.target.value as LegalDocumentKind)}>
                  {legalDocumentKindValues.map((k) => (
                    <option key={k} value={k}>
                      {legalKindLabel[k]}
                    </option>
                  ))}
                </Select>
              )}
            </Field>
            <Field label="Amaç">
              {(id) => (
                <Select id={id} value={purpose} onChange={(e) => setPurpose(e.target.value as ConsentPurpose)}>
                  {consentPurposeValues.map((p) => (
                    <option key={p} value={p}>
                      {consentPurposeLabel[p]}
                    </option>
                  ))}
                </Select>
              )}
            </Field>
          </div>
          <Field label="Başlık">{(id) => <Input id={id} required value={title} onChange={(e) => setTitle(e.target.value)} />}</Field>
          <Field label="Metin" hint="Paragrafları boş satırla ayırın.">
            {(id) => <Textarea id={id} required rows={10} value={body} onChange={(e) => setBody(e.target.value)} />}
          </Field>
          <Checkbox
            label="Bu metin hukuki danışmanımızca onaylandı. Yayınlanınca ilgili herkesten yeniden onay istenecek."
            checked={confirmed}
            onChange={(e) => setConfirmed(e.target.checked)}
          />
          {publish.isError && <ErrorNotice error={publish.error} />}
          <Button type="submit" icon="lock" fill busy={publish.isPending} disabled={!confirmed}>
            Yeni sürümü yayınla
          </Button>
          <Button variant="ghost" fill onClick={() => setOpen(false)}>
            Vazgeç
          </Button>
        </form>
      </Sheet>
    </Card>
  );
}

/** Platform ekibinin kurumlara duyuruları (yeni modül, bakım, sözleşme). */
function InstitutionNotices() {
  const { timeZone } = useSession();
  const query = useQuery({ queryKey: ["institution-notices"], queryFn: () => unwrap(api.GET("/api/organization/notices")) });
  return (
    <Card title="Platform duyuruları">
      <QueryView query={query}>
        {(notices) =>
          notices.length === 0 ? (
            <p className="muted">Duyuru yok.</p>
          ) : (
            <ul className="list">
              {notices.map((n) => (
                <li key={n.id} className="card flat" style={{ background: "var(--surface2)", gap: 4 }}>
                  <b style={{ fontFamily: "var(--fh)" }}>{n.title}</b>
                  <small className="note">{formatDateTime(n.publishedAt, timeZone)}</small>
                  <p className="whitespace-pre-line">{n.body}</p>
                </li>
              ))}
            </ul>
          )
        }
      </QueryView>
    </Card>
  );
}
