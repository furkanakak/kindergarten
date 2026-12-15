"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState } from "react";
import type { PlatformPaymentDto, PlatformPaymentStatus } from "@/api/schema";
import { platformPaymentStatusValues } from "@/api/schema";
import { api, unwrap } from "@/lib/api/client";
import { formatDate, formatDateTime, formatKurus } from "@/lib/format";
import { platformPaymentStatusLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Select } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { paymentPeriodLabel } from "./billing-period";
import { detailKey, organizationsKey } from "./organizations";
import { PLATFORM_TIME_ZONE } from "./platform-shell";

export const paymentsKey = ["platform-payments"] as const;

/**
 * Ödeme takibi. Fatura kesilmez, ödeme entegrasyonu yoktur: kurumlar tutarı havale / EFT ile gönderir, gelen
 * ödeme burada dönem dönem "Ödendi" diye işaretlenir. Dönemleri sunucu üretir (aylık kurumda her ay, yıllıkta her
 * yıl), deneme bitişinden başlayarak; yeni açılan kurumun ilk dönemi de hemen listede görünür.
 */
export function PaymentsScreen() {
  const [status, setStatus] = useState<PlatformPaymentStatus | "">("");
  const [organizationId, setOrganizationId] = useState("");
  const organizations = useQuery({ queryKey: [...organizationsKey, ""], queryFn: () => unwrap(api.GET("/api/platform/organizations")) });
  const query = useQuery({
    queryKey: [...paymentsKey, status, organizationId],
    queryFn: () =>
      unwrap(api.GET("/api/platform/payments", { params: { query: { status: status || undefined, organizationId: organizationId || undefined } } })),
  });
  return (
    <>
      <PageHeader
        title="Ödemeler"
        description="Kurumlar ücreti havale / EFT ile gönderir; gelen ödemeyi dönemine işaretleyin."
        color={moduleColor("fee")}
        extra={
          <div className="chips" role="group" aria-label="Duruma göre süz">
            <button type="button" className="chip" aria-pressed={status === ""} onClick={() => setStatus("")}>
              Tümü
            </button>
            {platformPaymentStatusValues.map((s) => (
              <button key={s} type="button" className="chip" aria-pressed={status === s} onClick={() => setStatus(s)}>
                {platformPaymentStatusLabel[s]}
              </button>
            ))}
          </div>
        }
      />
      <div className="grid gap-[18px]">
        <div className="max-w-sm">
          <Field label="Kurum">
            {(id) => (
              <Select id={id} value={organizationId} onChange={(e) => setOrganizationId(e.target.value)}>
                <option value="">Tüm kurumlar</option>
                {organizations.data?.map((o) => (
                  <option key={o.id} value={o.id}>
                    {o.name}
                  </option>
                ))}
              </Select>
            )}
          </Field>
        </div>
        <QueryView query={query}>
          {(payments) =>
            payments.length === 0 ? (
              <Empty>Bu süzgeçte ödeme dönemi yok.</Empty>
            ) : (
              <>
                <PaymentSummary payments={payments} />
                <PaymentTable payments={payments} showOrganization />
              </>
            )
          }
        </QueryView>
      </div>
    </>
  );
}

function PaymentSummary({ payments }: { payments: PlatformPaymentDto[] }) {
  const started = payments.filter((p) => !p.upcoming);
  const unpaid = started.filter((p) => p.status === "UNPAID");
  const paid = started.filter((p) => p.status === "PAID");
  const upcoming = payments.filter((p) => p.upcoming).length;
  return (
    <p className="note" aria-label="Özet">
      <strong className="text-[var(--danger-ink)]">{unpaid.length} ödenmemiş</strong> · {paid.length} ödendi
      {upcoming > 0 && ` · ${upcoming} dönem henüz başlamadı`}
    </p>
  );
}

/** Dönem tablosu. [showOrganization] kapalıysa (kurum ayrıntısı) kurum sütunu gösterilmez. */
export function PaymentTable({ payments, showOrganization = false }: { payments: PlatformPaymentDto[]; showOrganization?: boolean }) {
  return (
    <div className="card overflow-x-auto p-0">
      <table className="w-full text-left" style={{ fontSize: 14.5 }}>
        <thead className="lbl">
          <tr>
            {showOrganization && <th className="px-4 py-2.5">Kurum</th>}
            <th className="px-4 py-2.5">Dönem</th>
            <th className="px-4 py-2.5 text-right">Tutar</th>
            <th className="px-4 py-2.5">Durum</th>
            <th className="px-4 py-2.5">Ödeme tarihi</th>
            <th className="px-4 py-2.5" />
          </tr>
        </thead>
        <tbody className="divide-y divide-[var(--line)]">
          {payments.map((p) => (
            <PaymentRow key={p.id} payment={p} showOrganization={showOrganization} />
          ))}
        </tbody>
      </table>
    </div>
  );
}

function PaymentRow({ payment: p, showOrganization }: { payment: PlatformPaymentDto; showOrganization: boolean }) {
  const queryClient = useQueryClient();
  const paid = p.status === "PAID";
  const toggle = useMutation({
    mutationFn: () =>
      unwrap(api.POST("/api/platform/payments/{paymentId}/status", { params: { path: { paymentId: p.id } }, body: { paid: !paid } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: paymentsKey });
      void queryClient.invalidateQueries({ queryKey: organizationsKey });
      if (p.organizationId) void queryClient.invalidateQueries({ queryKey: detailKey(p.organizationId) });
    },
  });
  const label = paymentPeriodLabel(p);
  return (
    <tr>
      {showOrganization && (
        <td className="px-4 py-2.5">
          {p.organizationId ? (
            <Link href={`/platform/kurumlar/${p.organizationId}`} className="link">
              {p.organizationName}
            </Link>
          ) : (
            <span>{p.organizationName} <span className="note">(silindi)</span></span>
          )}
        </td>
      )}
      <td className="px-4 py-2.5">
        {label}
        <p className="note">
          {formatDate(p.periodStart)} – {formatDate(p.periodEnd)}
        </p>
      </td>
      <td className="px-4 py-2.5 text-right tabular-nums">{p.amountKurus > 0 ? formatKurus(p.amountKurus) : <span className="muted">Paketsiz</span>}</td>
      <td className="px-4 py-2.5">
        {p.upcoming && !paid ? (
          <Badge tone="neutral">
            {p.organizationStatus === "TRIAL" ? "Deneme" : "Başlamadı"} · dönem {formatDate(p.periodStart)}&apos;te başlar
          </Badge>
        ) : (
          <Badge tone={paid ? "success" : "danger"}>{platformPaymentStatusLabel[p.status]}</Badge>
        )}
        {p.note && <p className="note">{p.note}</p>}
        {toggle.isError && <ErrorNotice error={toggle.error} />}
      </td>
      <td className="px-4 py-2.5 note">
        {p.paidAt ? `${formatDateTime(p.paidAt, PLATFORM_TIME_ZONE)}${p.markedByName ? ` · ${p.markedByName}` : ""}` : "—"}
      </td>
      <td className="px-4 py-2.5 text-right">
        <Button size="sm" variant={paid ? "secondary" : "primary"} busy={toggle.isPending} onClick={() => toggle.mutate()} aria-label={`${label}: ${paid ? "Ödenmedi yap" : "Ödendi işaretle"}`}>
          {paid ? "Ödenmedi yap" : "Ödendi"}
        </Button>
      </td>
    </tr>
  );
}

/** Kurum ayrıntısındaki ödeme dönemleri (yalnızca ödeme takibini görebilen roller). */
export function OrganizationPaymentsCard({ organizationId }: { organizationId: string }) {
  const query = useQuery({
    queryKey: [...paymentsKey, "", organizationId],
    queryFn: () => unwrap(api.GET("/api/platform/payments", { params: { query: { organizationId } } })),
  });
  return (
    <Card title="Ödeme dönemleri">
      <QueryView query={query}>
        {(payments) => (payments.length === 0 ? <Empty>Ödeme dönemi yok.</Empty> : <PaymentTable payments={payments} />)}
      </QueryView>
    </Card>
  );
}
