"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useParams } from "next/navigation";
import { useState, type FormEvent } from "react";
import type { BillingPeriod, Feature, OrganizationStatus, PasswordMailDto, PlatformOrganizationDetailDto } from "@/api/schema";
import { featureValues, organizationStatusValues } from "@/api/schema";
import { PasswordMailNotice } from "@/components/app/password-mail-notice";
import { api, unwrap } from "@/lib/api/client";
import { formatDate, formatDateTime } from "@/lib/format";
import { featureLabel, organizationStatusLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { bareControl, Field, Input, Select, Textarea } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, Card, Detail, PageHeader } from "@/components/ui/layout";
import { detailKey, organizationsKey, statusTone } from "./organizations";
import { OrganizationBrandingCard } from "./organization-branding";
import { OrganizationLifecycleCard } from "./organization-lifecycle";
import { OrganizationStaffCard, OrganizationStaffLogCard } from "./organization-staff";
import { BillingPeriodSelect } from "./billing-period";
import { OrganizationPaymentsCard, paymentsKey } from "./payments";
import { formatBytes, PLATFORM_TIME_ZONE, usePlatformSession } from "./platform-shell";


export function OrganizationDetailScreen() {
  const { id } = useParams<{ id: string }>();
  const query = useQuery({
    queryKey: detailKey(id),
    queryFn: () => unwrap(api.GET("/api/platform/organizations/{organizationId}", { params: { path: { organizationId: id } } })),
  });
  return (
    <QueryView query={query}>
      {(detail) => <Detailed detail={detail} />}
    </QueryView>
  );
}

function Detailed({ detail }: { detail: PlatformOrganizationDetailDto }) {
  const { can } = usePlatformSession();
  const [mail, setMail] = useState<{ mail: PasswordMailDto; recipient: string } | null>(null);
  const o = detail.organization;
  return (
    <>
      <PageHeader
        title={o.name}
        description={
          <Link href="/platform" className="row" style={{ color: "inherit", gap: 4, textDecoration: "none" }}>
            <Icon name="back" size={16} />
            Kurumlar
          </Link>
        }
        color={moduleColor("home")}
        extra={
          <div className="row" style={{ gap: 8 }}>
            <Badge tone={statusTone[o.status]}>{organizationStatusLabel[o.status]}</Badge>
            <span style={{ fontWeight: 700 }}>
              {o.planName ?? "Paketsiz"} · açılış {formatDate(o.createdAt.slice(0, 10))}
            </span>
          </div>
        }
      />
      <div className="grid gap-[18px]">
        {mail && <PasswordMailNotice mail={mail.mail} recipient={mail.recipient} timeZone={PLATFORM_TIME_ZONE} />}
        <div className="grid gap-[18px] lg:grid-cols-2">
          <Card title="Kullanım">
            <dl>
              <Detail label="Öğrenci (aktif kayıt)">{o.usage.participants}</Detail>
              <Detail label="Veli hesabı">{o.usage.guardians}</Detail>
              <Detail label="Son 30 günde giren veli">{o.usage.activeGuardians30d}</Detail>
              <Detail label="Personel hesabı">{o.usage.staff}</Detail>
              <Detail label="Depolama (fotoğraf/video)">{formatBytes(o.usage.storageBytes)}</Detail>
              <Detail label="Son giriş">{o.usage.lastLoginAt ? formatDateTime(o.usage.lastLoginAt, PLATFORM_TIME_ZONE) : "—"}</Detail>
            </dl>
          </Card>
          <AccountCard detail={detail} />
          <FeaturesCard detail={detail} editable={can("PUT /api/platform/organizations/{organizationId}/features")} />
          <AdminsCard detail={detail} onMailed={(m, recipient) => setMail({ mail: m, recipient })} />
          {can("GET /api/platform/organizations/{organizationId}/branding") && (
            <OrganizationBrandingCard organizationId={o.id} editable={can("PUT /api/platform/organizations/{organizationId}/branding")} />
          )}
          {can("GET /api/platform/organizations/{organizationId}/staff") && <OrganizationStaffCard organizationId={o.id} />}
          <NotesCard detail={detail} />
          {can("GET /api/platform/organizations/{organizationId}/staff-log") && <OrganizationStaffLogCard organizationId={o.id} />}
          {can("GET /api/platform/payments") && <OrganizationPaymentsCard organizationId={o.id} />}
          <OrganizationLifecycleCard organization={o} />
        </div>
      </div>
    </>
  );
}

/**
 * Durum, paket ve tarihler. Görev ayrımı sunucuda: kurum bilgisi ve durumu destek, paket ve tarihler finans
 * değiştirir (yönetici hepsini). Pasife alınan kurumun kullanıcıları hemen çıkarılır ve giremez; veri silinmez.
 * Kapatma ve geri açma burada değil, {@link OrganizationLifecycleCard}'da (bekleme süresi ve silme tarihi orada).
 */
function AccountCard({ detail }: { detail: PlatformOrganizationDetailDto }) {
  const queryClient = useQueryClient();
  const o = detail.organization;
  const plans = useQuery({ queryKey: ["platform-plans"], queryFn: () => unwrap(api.GET("/api/platform/plans")) });
  const [name, setName] = useState(o.name);
  const [city, setCity] = useState(o.city ?? "");
  const [status, setStatus] = useState<OrganizationStatus>(o.status);
  const [planId, setPlanId] = useState(o.planId ?? "");
  const [trialEndsAt, setTrialEndsAt] = useState(o.trialEndsAt ?? "");
  const [paidUntil, setPaidUntil] = useState(o.paidUntil ?? "");
  const [billingPeriod, setBillingPeriod] = useState<BillingPeriod>(o.billingPeriod ?? "MONTHLY");

  const save = useMutation({
    mutationFn: () =>
      unwrap(
        api.PUT("/api/platform/organizations/{organizationId}", {
          params: { path: { organizationId: o.id } },
          body: { name: name.trim(), city: city.trim() || null, status, planId: planId || null, trialEndsAt: trialEndsAt || null, paidUntil: paidUntil || null, billingPeriod },
        }),
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: detailKey(o.id) });
      void queryClient.invalidateQueries({ queryKey: organizationsKey });
      void queryClient.invalidateQueries({ queryKey: paymentsKey });
    },
  });
  const closing = status === "SUSPENDED" && status !== o.status;
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (closing && !window.confirm(`${o.name} ${organizationStatusLabel[status].toLowerCase()} durumuna alınacak. Kurumdaki herkesin oturumu kapanır ve giremez. Devam edilsin mi?`)) return;
    save.mutate();
  };

  return (
    <Card title="Hesap ve abonelik">
      <form onSubmit={submit} className="grid gap-[14px]">
        <div className="grid gap-[14px] sm:grid-cols-2">
          <Field label="Kurum adı">{(id) => <Input id={id} required value={name} onChange={(e) => setName(e.target.value)} />}</Field>
          <Field label="Şehir / ilçe">{(id) => <Input id={id} value={city} onChange={(e) => setCity(e.target.value)} />}</Field>
          <Field label="Durum">
            {(id) => (
              <Select id={id} value={status} disabled={o.status === "CANCELLED"} onChange={(e) => setStatus(e.target.value as OrganizationStatus)}>
                {organizationStatusValues.filter((s) => (s === "CANCELLED") === (o.status === "CANCELLED")).map((s) => (
                  <option key={s} value={s}>
                    {organizationStatusLabel[s]}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          <Field label="Paket">
            {(id) => (
              <Select id={id} value={planId} onChange={(e) => setPlanId(e.target.value)}>
                <option value="">Paketsiz</option>
                {plans.data?.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}
                    {p.active ? "" : " (satışta değil)"}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          <Field label="Deneme bitişi" hint="Süre dolunca kurum kendiliğinden pasife düşer (veriler korunur). Uzatmak için tarihi değiştirip durumu Deneme yapın.">
            {(id) => <Input id={id} type="date" value={trialEndsAt} onChange={(e) => setTrialEndsAt(e.target.value)} />}
          </Field>
          <Field label="Abonelik bitişi">{(id) => <Input id={id} type="date" value={paidUntil} onChange={(e) => setPaidUntil(e.target.value)} />}</Field>
          <Field
            label="Ücretlendirme"
            hint={`Dönemler ${o.billingStartsOn ? formatDate(o.billingStartsOn) : "deneme bitişi"} tarihinden itibaren. Değişince ödenmemiş gelecek dönemler bir sonraki dönem başından yeniden kurulur; ödenenler kalır.`}
          >
            {(id) => <BillingPeriodSelect id={id} value={billingPeriod} onChange={setBillingPeriod} />}
          </Field>
        </div>
        {closing && (
          <p className="card flat" style={{ background: "color-mix(in srgb,var(--danger) 10%,var(--surface))", color: "var(--danger-ink)", fontWeight: 700 }}>
            Kaydedince kurumdaki herkesin oturumu kapanır ve giriş yapamaz. Veriler silinmez; durumu Aktif ya da Deneme yapınca hesaplar yeniden açılır.
          </p>
        )}
        {save.isError && <ErrorNotice error={save.error} />}
        {save.isSuccess && <SuccessNotice>Kaydedildi.</SuccessNotice>}
        <Button type="submit" busy={save.isPending} variant={closing ? "danger" : "primary"}>
          Kaydet
        </Button>
      </form>
    </Card>
  );
}

type OverrideChoice = "default" | "on" | "off";

/** Kuruma özel modül kararı: paket varsayılanının üstüne aç ya da kapat. */
function FeaturesCard({ detail, editable }: { detail: PlatformOrganizationDetailDto; editable: boolean }) {
  const queryClient = useQueryClient();
  const initial = Object.fromEntries(
    detail.overrides.map((o) => [o.feature, o.enabled == null ? "default" : o.enabled ? "on" : "off"]),
  ) as Partial<Record<Feature, OverrideChoice>>;
  const [choices, setChoices] = useState(initial);
  const save = useMutation({
    mutationFn: () =>
      unwrap(
        api.PUT("/api/platform/organizations/{organizationId}/features", {
          params: { path: { organizationId: detail.organization.id } },
          body: {
            overrides: featureValues
              .filter((f) => (choices[f] ?? "default") !== "default")
              .map((f) => ({ feature: f, enabled: choices[f] === "on" })),
          },
        }),
      ),
    onSuccess: (updated) => queryClient.setQueryData(detailKey(detail.organization.id), updated),
  });

  return (
    <Card title="Modüller">
      <p className="muted">
        <strong>Hak</strong>: paket + kuruma özel karar. <strong>Açık</strong>: kurum yöneticisinin hak içinden açtıkları.
      </p>
      <table className="w-full" style={{ fontSize: 14.5 }}>
        <thead className="lbl">
          <tr>
            <th className="py-1 text-left">Modül</th>
            <th className="py-1">Hak</th>
            <th className="py-1">Açık</th>
            <th className="py-1 text-right">Kuruma özel</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-[var(--line)]">
          {featureValues.map((f) => (
            <tr key={f}>
              <td className="py-1.5">{featureLabel[f]}</td>
              <td className="py-1.5 text-center">{detail.entitledFeatures.includes(f) ? "✓" : "—"}</td>
              <td className="py-1.5 text-center">{detail.enabledFeatures.includes(f) ? "✓" : "—"}</td>
              <td className="py-1.5 text-right">
                <Select
                  inline
                  className={bareControl}
                  disabled={!editable}
                  aria-label={`${featureLabel[f]} için kuruma özel karar`}
                  value={choices[f] ?? "default"}
                  onChange={(e) => setChoices({ ...choices, [f]: e.target.value as OverrideChoice })}
                >
                  <option value="default">Paket varsayılanı</option>
                  <option value="on">Aç</option>
                  <option value="off">Kapat</option>
                </Select>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {editable && (
        <div className="grid gap-[10px]">
          {save.isError && <ErrorNotice error={save.error} />}
          {save.isSuccess && <SuccessNotice>Modül kararları kaydedildi.</SuccessNotice>}
          <Button busy={save.isPending} onClick={() => save.mutate()}>
            Kaydet
          </Button>
        </div>
      )}
    </Card>
  );
}

/**
 * Kurum yöneticileri ve destek işlemleri: yeni yönetici hesabı, personel için şifre sıfırlama. Şifre bağlantısı yalnızca
 * hesap sahibinin e-postasına gider; platform ekibi bağlantıyı görmez.
 */
function AdminsCard({ detail, onMailed }: { detail: PlatformOrganizationDetailDto; onMailed: (mail: PasswordMailDto, recipient: string) => void }) {
  const { can } = usePlatformSession();
  const queryClient = useQueryClient();
  const organizationId = detail.organization.id;
  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [resetEmail, setResetEmail] = useState("");

  const createAdmin = useMutation({
    mutationFn: () => unwrap(api.POST("/api/platform/organizations/{organizationId}/admins", { params: { path: { organizationId } }, body: { displayName: displayName.trim(), email: email.trim() } })),
    onSuccess: (result) => {
      onMailed(result.passwordMail, result.admin.displayName);
      setDisplayName("");
      setEmail("");
      void queryClient.invalidateQueries({ queryKey: detailKey(organizationId) });
    },
  });
  const reset = useMutation({
    mutationFn: () => unwrap(api.POST("/api/platform/organizations/{organizationId}/password-resets", { params: { path: { organizationId } }, body: { email: resetEmail.trim() } })),
    onSuccess: (sent) => {
      onMailed(sent, resetEmail.trim());
      setResetEmail("");
    },
  });

  return (
    <Card title="Kurum yöneticileri ve destek">
      {detail.admins.length === 0 ? (
        <Empty>Yönetici hesabı yok.</Empty>
      ) : (
        <ul className="divide-y divide-[var(--line)]">
          {detail.admins.map((a) => (
            <li key={a.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
              <span>
                <strong>{a.displayName}</strong> <span className="muted">{a.email}</span>
              </span>
              <span className="row" style={{ gap: 6 }}>
                {!a.active && <Badge tone="danger">Kapalı</Badge>}
                {!a.passwordSet && <Badge tone="warning">Şifre belirlemedi</Badge>}
                <span className="note">{a.lastLoginAt ? `son giriş ${formatDateTime(a.lastLoginAt, PLATFORM_TIME_ZONE)}` : "hiç girmedi"}</span>
              </span>
            </li>
          ))}
        </ul>
      )}
      {can("POST /api/platform/organizations/{organizationId}/admins") && (
        <form
          className="grid gap-[10px] border-t border-[var(--line)] pt-3"
          onSubmit={(e) => {
            e.preventDefault();
            createAdmin.mutate();
          }}
        >
          <h3>Yönetici hesabı aç</h3>
          <div className="grid gap-[10px] sm:grid-cols-2">
            <Input className={bareControl} aria-label="Ad soyad" placeholder="Ad soyad" required value={displayName} onChange={(e) => setDisplayName(e.target.value)} />
            <Input className={bareControl} aria-label="E-posta" placeholder="E-posta" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
          </div>
          {createAdmin.isError && <ErrorNotice error={createAdmin.error} />}
          <Button type="submit" size="sm" busy={createAdmin.isPending}>
            Hesap aç ve davet e-postası gönder
          </Button>
        </form>
      )}
      {can("POST /api/platform/organizations/{organizationId}/password-resets") && (
        <form
          className="grid gap-[10px] border-t border-[var(--line)] pt-3"
          onSubmit={(e) => {
            e.preventDefault();
            reset.mutate();
          }}
        >
          <h3>Şifre sıfırlama başlat</h3>
          <p className="note">
            Yalnızca kurum personeli için. Bağlantı personelin kendi e-postasına gider, burada gösterilmez. Veli hesapları ve başka kurumda da kullanılan
            hesaplar kapsam dışıdır.
          </p>
          <div className="flex gap-2">
            <Input className={bareControl} aria-label="Personelin e-postası" placeholder="Personelin e-postası" type="email" required value={resetEmail} onChange={(e) => setResetEmail(e.target.value)} />
            <Button type="submit" size="sm" variant="secondary" busy={reset.isPending}>
              E-postayla gönder
            </Button>
          </div>
          {reset.isError && <ErrorNotice error={reset.error} />}
        </form>
      )}
    </Card>
  );
}

/** Kuruma iç notlar (yalnızca platform ekibi görür). Kişisel veri yazılmamalı. */
function NotesCard({ detail }: { detail: PlatformOrganizationDetailDto }) {
  const queryClient = useQueryClient();
  const [body, setBody] = useState("");
  const add = useMutation({
    mutationFn: () => unwrap(api.POST("/api/platform/organizations/{organizationId}/notes", { params: { path: { organizationId: detail.organization.id } }, body: { body: body.trim() } })),
    onSuccess: () => {
      setBody("");
      void queryClient.invalidateQueries({ queryKey: detailKey(detail.organization.id) });
    },
  });
  return (
    <Card title="Notlar">
      <form
        className="grid gap-[10px]"
        onSubmit={(e) => {
          e.preventDefault();
          add.mutate();
        }}
      >
        <Field label="Yeni not" hint="Yalnızca platform ekibi görür. Çocuk ya da veli bilgisi yazmayın.">
          {(id) => <Textarea id={id} rows={2} required maxLength={2000} value={body} onChange={(e) => setBody(e.target.value)} />}
        </Field>
        {add.isError && <ErrorNotice error={add.error} />}
        <Button type="submit" size="sm" busy={add.isPending}>
          Not ekle
        </Button>
      </form>
      {detail.notes.length === 0 ? (
        <p className="muted">Not yok.</p>
      ) : (
        <ul className="list">
          {detail.notes.map((n) => (
            <li key={n.id} className="grid gap-1 rounded-[16px] bg-[var(--surface2)] p-3">
              <p className="whitespace-pre-line">{n.body}</p>
              <p className="note">
                {n.authorName} · {formatDateTime(n.createdAt, PLATFORM_TIME_ZONE)}
              </p>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
