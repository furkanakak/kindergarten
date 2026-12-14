"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { InvoiceDto, InvoiceStatus } from "@/api/schema";
import { invoiceStatusValues } from "@/api/schema";
import { api, unwrap } from "@/lib/api/client";
import { formatDate, formatKurus, parseLiraToKurus, todayIn } from "@/lib/format";
import { invoiceStatusLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Input, Select } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { PLATFORM_TIME_ZONE } from "./platform-shell";

const invoicesKey = ["platform-invoices"] as const;
const tone: Record<InvoiceStatus, "success" | "warning" | "danger"> = { PAID: "success", OPEN: "warning", OVERDUE: "danger" };

/**
 * Fatura takibi. Burası fatura kesmez ve ödeme almaz: muhasebe sisteminde kesilen faturanın kaydı tutulur,
 * ödeme gelince elle işaretlenir.
 */
export function InvoicesScreen() {
  const [status, setStatus] = useState<InvoiceStatus | "">("");
  const query = useQuery({
    queryKey: [...invoicesKey, status],
    queryFn: () => unwrap(api.GET("/api/platform/invoices", { params: { query: { status: status || undefined } } })),
  });
  return (
    <>
      <PageHeader
        title="Faturalar"
        description="Muhasebe sistemindeki faturaların takibi. Bu ekran fatura kesmez, ödeme almaz."
        color={moduleColor("fee")}
        extra={
          <div className="chips" role="group" aria-label="Duruma göre süz">
            <button type="button" className="chip" aria-pressed={status === ""} onClick={() => setStatus("")}>
              Tümü
            </button>
            {invoiceStatusValues.map((s) => (
              <button key={s} type="button" className="chip" aria-pressed={status === s} onClick={() => setStatus(s)}>
                {invoiceStatusLabel[s]}
              </button>
            ))}
          </div>
        }
      />
      <div className="grid gap-[18px]">
        <QueryView query={query}>{(invoices) => (invoices.length === 0 ? <Empty>Fatura yok.</Empty> : <InvoiceTable invoices={invoices} />)}</QueryView>
        <NewInvoice />
      </div>
    </>
  );
}

function InvoiceTable({ invoices }: { invoices: InvoiceDto[] }) {
  return (
    <div className="card overflow-x-auto p-0">
      <table className="w-full text-left" style={{ fontSize: 14.5 }}>
        <thead className="lbl">
          <tr>
            <th className="px-4 py-2.5">No</th>
            <th className="px-4 py-2.5">Kurum</th>
            <th className="px-4 py-2.5">Dönem</th>
            <th className="px-4 py-2.5 text-right">Tutar</th>
            <th className="px-4 py-2.5">Vade</th>
            <th className="px-4 py-2.5">Durum</th>
            <th className="px-4 py-2.5" />
          </tr>
        </thead>
        <tbody className="divide-y divide-[var(--line)]">
          {invoices.map((i) => (
            <InvoiceRow key={i.id} invoice={i} />
          ))}
        </tbody>
      </table>
    </div>
  );
}

function InvoiceRow({ invoice: i }: { invoice: InvoiceDto }) {
  const queryClient = useQueryClient();
  const toggle = useMutation({
    mutationFn: () => unwrap(api.POST("/api/platform/invoices/{invoiceId}/payment", { params: { path: { invoiceId: i.id } }, body: { paid: i.status !== "PAID" } })),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: invoicesKey }),
  });
  return (
    <tr>
      <td className="px-4 py-2.5 font-mono" style={{ fontSize: 12.5 }}>{i.number}</td>
      <td className="px-4 py-2.5">{i.organizationName}</td>
      <td className="px-4 py-2.5">{i.periodLabel}</td>
      <td className="px-4 py-2.5 text-right tabular-nums">{formatKurus(i.amountKurus)}</td>
      <td className="px-4 py-2.5">{formatDate(i.dueOn)}</td>
      <td className="px-4 py-2.5">
        <Badge tone={tone[i.status]}>{invoiceStatusLabel[i.status]}</Badge>
        {toggle.isError && <ErrorNotice error={toggle.error} />}
      </td>
      <td className="px-4 py-2.5 text-right">
        <Button size="sm" variant="secondary" busy={toggle.isPending} onClick={() => toggle.mutate()}>
          {i.status === "PAID" ? "Ödenmedi yap" : "Ödendi"}
        </Button>
      </td>
    </tr>
  );
}

function NewInvoice() {
  const queryClient = useQueryClient();
  const organizations = useQuery({ queryKey: ["platform-organizations", ""], queryFn: () => unwrap(api.GET("/api/platform/organizations")) });
  const today = todayIn(PLATFORM_TIME_ZONE);
  const [organizationId, setOrganizationId] = useState("");
  const [number, setNumber] = useState("");
  const [periodLabel, setPeriodLabel] = useState("");
  const [amount, setAmount] = useState("");
  const [issuedOn, setIssuedOn] = useState(today);
  const [dueOn, setDueOn] = useState(today);
  const amountKurus = parseLiraToKurus(amount);
  const create = useMutation({
    mutationFn: () =>
      unwrap(api.POST("/api/platform/invoices", { body: { organizationId, number: number.trim(), periodLabel: periodLabel.trim(), amountKurus: amountKurus ?? 0, issuedOn, dueOn } })),
    onSuccess: () => {
      setNumber("");
      setPeriodLabel("");
      setAmount("");
      void queryClient.invalidateQueries({ queryKey: invoicesKey });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };
  return (
    <Card title="Fatura kaydı ekle">
      <form onSubmit={submit} className="grid gap-[14px]">
        <div className="grid gap-[14px] sm:grid-cols-3">
          <Field label="Kurum">
            {(id) => (
              <Select id={id} required value={organizationId} onChange={(e) => setOrganizationId(e.target.value)}>
                <option value="">Seçin</option>
                {organizations.data?.map((o) => (
                  <option key={o.id} value={o.id}>
                    {o.name}
                  </option>
                ))}
              </Select>
            )}
          </Field>
          <Field label="Fatura no">{(id) => <Input id={id} required value={number} onChange={(e) => setNumber(e.target.value)} />}</Field>
          <Field label="Dönem">{(id) => <Input id={id} required placeholder="ör. Aralık 2026" value={periodLabel} onChange={(e) => setPeriodLabel(e.target.value)} />}</Field>
          <Field label="Tutar (₺)">{(id) => <Input id={id} required inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />}</Field>
          <Field label="Fatura tarihi">{(id) => <Input id={id} type="date" required value={issuedOn} onChange={(e) => setIssuedOn(e.target.value)} />}</Field>
          <Field label="Vade">{(id) => <Input id={id} type="date" required min={issuedOn} value={dueOn} onChange={(e) => setDueOn(e.target.value)} />}</Field>
        </div>
        {create.isError && <ErrorNotice error={create.error} />}
        <Button type="submit" icon="plus" busy={create.isPending} disabled={amountKurus === null}>
          Ekle
        </Button>
      </form>
    </Card>
  );
}
