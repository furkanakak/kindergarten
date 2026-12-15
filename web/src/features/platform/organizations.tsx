"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState, type FormEvent } from "react";
import type { BillingPeriod, OrganizationStatus, PasswordMailDto, PlatformOrganizationDto } from "@/api/schema";
import { organizationStatusValues } from "@/api/schema";
import { PasswordMailNotice } from "@/components/app/password-mail-notice";
import { api, unwrap } from "@/lib/api/client";
import { dateIn, formatDate, formatDateTime, todayIn } from "@/lib/format";
import { billingPeriodLabel, organizationStatusLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Input, Select } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { formatBytes, PLATFORM_TIME_ZONE, usePlatformSession } from "./platform-shell";
import { BillingPeriodSelect } from "./billing-period";
import { RENEWAL_WARNING_DAYS, renewalAlerts } from "./renewals";

export const statusTone: Record<OrganizationStatus, "success" | "warning" | "danger" | "neutral"> = {
  ACTIVE: "success",
  TRIAL: "warning",
  SUSPENDED: "danger",
  CANCELLED: "neutral",
};

export const organizationsKey = ["platform-organizations"] as const;
export const detailKey = (id: string) => ["platform-organization", id] as const;

/** Kurumlar: durum, paket, kullanım sayıları. Kişi listesi yoktur, yalnızca sayılar. */
export function OrganizationsScreen() {
  const { can } = usePlatformSession();
  const [status, setStatus] = useState<OrganizationStatus | "">("");
  const [created, setCreated] = useState<{ mail: PasswordMailDto; name: string } | null>(null);
  const query = useQuery({
    queryKey: [...organizationsKey, status],
    queryFn: () => unwrap(api.GET("/api/platform/organizations", { params: { query: { status: status || undefined } } })),
  });

  return (
    <>
      <PageHeader
        title="Kurumlar"
        description="Durum, paket ve kullanım. Çocuk ve veli verisi bu panelde görünmez."
        color={moduleColor("home")}
        extra={
          <div className="chips" role="group" aria-label="Duruma göre süz">
            <button type="button" className="chip" aria-pressed={status === ""} onClick={() => setStatus("")}>
              Tüm durumlar
            </button>
            {organizationStatusValues.map((s) => (
              <button key={s} type="button" className="chip" aria-pressed={status === s} onClick={() => setStatus(s)}>
                {organizationStatusLabel[s]}
              </button>
            ))}
          </div>
        }
      />
      <div className="grid gap-[18px]">
        {created && <PasswordMailNotice mail={created.mail} recipient={`${created.name} yöneticisi`} timeZone={PLATFORM_TIME_ZONE} />}
        <QueryView query={query}>
          {(organizations) =>
            organizations.length === 0 ? (
              <Empty>Kurum yok.</Empty>
            ) : (
              <>
                <RenewalNotice organizations={organizations} />
                <OrganizationTable organizations={organizations} />
              </>
            )
          }
        </QueryView>
        {can("POST /api/platform/organizations") && <NewOrganization onCreated={(mail, name) => setCreated({ mail, name })} />}
      </div>
    </>
  );
}

/** Denemesi ya da aboneliği bitmek üzere olan kurumlar: destek ekibi önceden arayabilsin. */
function RenewalNotice({ organizations }: { organizations: PlatformOrganizationDto[] }) {
  const alerts = renewalAlerts(organizations, todayIn(PLATFORM_TIME_ZONE), (instant) => dateIn(instant, PLATFORM_TIME_ZONE));
  if (alerts.length === 0) return null;
  return (
    <Card title="Yakında bitenler">
      <p className="note">
        Denemesi ya da ödenmiş dönemi {RENEWAL_WARNING_DAYS} gün içinde biten veya bitmiş kurumlar ve verileri bu sürede silinecek kapatılmış kurumlar.
      </p>
      <ul className="divide-y divide-[var(--line)]">
        {alerts.map(({ organization, kind, endsOn, expired }) => (
          <li key={organization.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
            <Link href={`/platform/kurumlar/${organization.id}`} className="link">
              {organization.name}
            </Link>
            <Badge tone={expired ? "danger" : "warning"}>
              {kind === "deletion"
                ? `Veriler silinecek: ${formatDate(endsOn)}`
                : `${kind === "trial" ? "Deneme" : "Ödenmiş dönem"} ${expired ? "bitti" : "bitiyor"}: ${formatDate(endsOn)}`}
            </Badge>
          </li>
        ))}
      </ul>
    </Card>
  );
}

function OrganizationTable({ organizations }: { organizations: PlatformOrganizationDto[] }) {
  return (
    <div className="card overflow-x-auto p-0">
      <table className="w-full text-left" style={{ fontSize: 14.5 }}>
        <thead className="lbl">
          <tr>
            <th className="px-4 py-2.5">Kurum</th>
            <th className="px-4 py-2.5">Durum</th>
            <th className="px-4 py-2.5">Paket</th>
            <th className="px-4 py-2.5 text-right">Öğrenci</th>
            <th className="px-4 py-2.5 text-right">Aktif veli (30 gün)</th>
            <th className="px-4 py-2.5 text-right">Depolama</th>
            <th className="px-4 py-2.5">Son giriş</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-[var(--line)]">
          {organizations.map((o) => (
            <tr key={o.id} className="hover:bg-[var(--surface2)]">
              <td className="px-4 py-2.5">
                <Link href={`/platform/kurumlar/${o.id}`} className="link">
                  {o.name}
                </Link>
                {o.city && <p className="note">{o.city}</p>}
              </td>
              <td className="px-4 py-2.5">
                <Badge tone={statusTone[o.status]}>{organizationStatusLabel[o.status]}</Badge>
                {o.status === "TRIAL" && o.trialEndsAt && <p className="note">bitiş {formatDate(o.trialEndsAt)}</p>}
                {o.status === "CANCELLED" && o.deletionDueAt && (
                  <p className="note text-[var(--danger-ink)]">silinecek {formatDate(dateIn(o.deletionDueAt, PLATFORM_TIME_ZONE))}</p>
                )}
                {(o.unpaidPeriods ?? 0) > 0 && <p className="note text-[var(--danger-ink)]">{o.unpaidPeriods} ödenmemiş dönem</p>}
              </td>
              <td className="px-4 py-2.5">
                {o.planName ?? <span className="muted">Paketsiz</span>}
                <p className="note">{billingPeriodLabel[o.billingPeriod ?? "MONTHLY"]}</p>
              </td>
              <td className="px-4 py-2.5 text-right tabular-nums">{o.usage.participants}</td>
              <td className="px-4 py-2.5 text-right tabular-nums">
                {o.usage.activeGuardians30d} / {o.usage.guardians}
              </td>
              <td className="px-4 py-2.5 text-right tabular-nums">{formatBytes(o.usage.storageBytes)}</td>
              <td className="px-4 py-2.5 note">{o.usage.lastLoginAt ? formatDateTime(o.usage.lastLoginAt, PLATFORM_TIME_ZONE) : "—"}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function NewOrganization({ onCreated }: { onCreated: (mail: PasswordMailDto, name: string) => void }) {
  const queryClient = useQueryClient();
  const plans = useQuery({ queryKey: ["platform-plans"], queryFn: () => unwrap(api.GET("/api/platform/plans")) });
  const [name, setName] = useState("");
  const [city, setCity] = useState("");
  const [planId, setPlanId] = useState("");
  const [trialDays, setTrialDays] = useState("14");
  const [billingPeriod, setBillingPeriod] = useState<BillingPeriod>("MONTHLY");
  const [adminName, setAdminName] = useState("");
  const [adminEmail, setAdminEmail] = useState("");

  const create = useMutation({
    mutationFn: () =>
      unwrap(
        api.POST("/api/platform/organizations", {
          body: {
            name: name.trim(),
            city: city.trim() || null,
            planId: planId || null,
            trialDays: Number(trialDays),
            billingPeriod,
            adminName: adminName.trim(),
            adminEmail: adminEmail.trim(),
          },
        }),
      ),
    onSuccess: (result) => {
      onCreated(result.adminPasswordMail, result.organization.name);
      setName("");
      setCity("");
      setAdminName("");
      setAdminEmail("");
      setBillingPeriod("MONTHLY");
      void queryClient.invalidateQueries({ queryKey: organizationsKey });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };

  return (
    <Card title="Yeni kurum">
      <form onSubmit={submit} className="grid gap-[14px]">
        <div className="grid gap-[14px] sm:grid-cols-2 lg:grid-cols-4">
          <Field label="Kurum adı">{(id) => <Input id={id} required value={name} onChange={(e) => setName(e.target.value)} />}</Field>
          <Field label="Şehir / ilçe">{(id) => <Input id={id} value={city} onChange={(e) => setCity(e.target.value)} />}</Field>
          <Field label="Paket" hint="Paketin modülleri kurumda açık başlar.">
            {(id) => (
              <Select id={id} value={planId} onChange={(e) => setPlanId(e.target.value)}>
                <option value="">Paketsiz (tüm modüller)</option>
                {plans.data
                  ?.filter((p) => p.active)
                  .map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.name}
                    </option>
                  ))}
              </Select>
            )}
          </Field>
          <Field label="Deneme süresi (gün)" hint="0: denemesiz, hemen aktif.">
            {(id) => <Input id={id} type="number" min={0} max={90} required value={trialDays} onChange={(e) => setTrialDays(e.target.value)} />}
          </Field>
          <Field label="Ücretlendirme" hint="Ödeme dönemleri deneme bittikten sonra başlar.">
            {(id) => <BillingPeriodSelect id={id} value={billingPeriod} onChange={setBillingPeriod} />}
          </Field>
          <Field label="Yöneticinin adı">{(id) => <Input id={id} required value={adminName} onChange={(e) => setAdminName(e.target.value)} />}</Field>
          <Field label="Yöneticinin e-postası" hint="Şifre belirleme bağlantısı yalnızca bu adrese e-postayla gider.">
            {(id) => <Input id={id} type="email" required value={adminEmail} onChange={(e) => setAdminEmail(e.target.value)} />}
          </Field>
        </div>
        {create.isError && <ErrorNotice error={create.error} />}
        <Button type="submit" icon="plus" busy={create.isPending}>
          Kurumu aç
        </Button>
      </form>
    </Card>
  );
}
