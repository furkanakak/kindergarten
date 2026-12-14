"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { FeeChargeDto, FeePeriodDto, FeeStatus } from "@/api/schema";
import { feeStatusValues } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { formatDate, formatDateTime, formatKurus, parseLiraToKurus } from "@/lib/format";
import { feeStatusLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Field, Input, Select, Textarea } from "@/components/ui/form";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { feeTone } from "./fee-status";

/**
 * Aidat yönetimi (FEES izni: müdür, muhasebe). Dönem açılınca kurumdaki tüm aktif çocuklara borç yazılır;
 * ödemeler elle işaretlenir. Online tahsilat bu sürümde yok (bkz. README açık konular).
 */
export function FeeManagement() {
  const [periodId, setPeriodId] = useState<string>("");
  const [creating, setCreating] = useState(false);
  const periods = useQuery({ queryKey: ["fee-periods"], queryFn: () => unwrap(api.GET("/api/fees/periods")) });

  return (
    <>
      <PageHeader title="Aidat" actions={!creating && <Button onClick={() => setCreating(true)}>Yeni dönem</Button>} />
      {creating && <PeriodForm onDone={() => setCreating(false)} />}
      <QueryView query={periods}>
        {(list) => (
          <div className="space-y-6">
            <PeriodList periods={list} selected={periodId} onSelect={setPeriodId} />
            <Charges periodId={periodId} />
          </div>
        )}
      </QueryView>
    </>
  );
}

function PeriodList({ periods, selected, onSelect }: { periods: FeePeriodDto[]; selected: string; onSelect: (id: string) => void }) {
  if (periods.length === 0) return <Empty>Henüz aidat dönemi açılmamış.</Empty>;
  return (
    <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
      {periods.map((p) => (
        <li key={p.id}>
          <button
            type="button"
            aria-pressed={selected === p.id}
            onClick={() => onSelect(selected === p.id ? "" : p.id)}
            className={`w-full rounded-xl border bg-white p-4 text-left shadow-sm ${selected === p.id ? "border-brand ring-2 ring-brand" : "border-stone-200 hover:border-stone-400"}`}
          >
            <p className="font-medium">{p.name}</p>
            <p className="text-sm text-stone-600">
              {formatKurus(p.amountKurus)} · son ödeme {formatDate(p.dueDate)}
            </p>
            <p className="mt-2 flex flex-wrap gap-1">
              <Badge tone="success">{p.paidCount} ödendi</Badge>
              <Badge tone="warning">{p.unpaidCount} bekliyor</Badge>
              <Badge tone="danger">{p.overdueCount} gecikmiş</Badge>
            </p>
          </button>
        </li>
      ))}
    </ul>
  );
}

function Charges({ periodId }: { periodId: string }) {
  const { timeZone } = useSession();
  const [status, setStatus] = useState<FeeStatus | "">("");
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const queryKey = ["fee-charges", periodId, status];
  const charges = useQuery({
    queryKey,
    queryFn: () => unwrap(api.GET("/api/fees/charges", { params: { query: { periodId: periodId || undefined, status: status || undefined } } })),
  });

  const toggle = (id: string) =>
    setSelected((s) => {
      const next = new Set(s);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });

  return (
    <Card
      title="Borçlar"
      actions={
        <Select aria-label="Duruma göre süz" value={status} onChange={(e) => setStatus(e.target.value as FeeStatus | "")} inline>
          <option value="">Tüm durumlar</option>
          {feeStatusValues.map((s) => (
            <option key={s} value={s}>
              {feeStatusLabel[s]}
            </option>
          ))}
        </Select>
      }
    >
      <QueryView query={charges}>
        {(list) =>
          list.length === 0 ? (
            <Empty>Bu seçimde borç yok.</Empty>
          ) : (
            <div className="space-y-4">
              <div className="overflow-x-auto">
                <table className="w-full min-w-[720px] text-sm">
                  <thead className="text-left text-stone-500">
                    <tr>
                      <th className="w-8 py-2">
                        <span className="sr-only">Seç</span>
                      </th>
                      <th className="py-2 font-medium">Çocuk</th>
                      <th className="py-2 font-medium">Dönem</th>
                      <th className="py-2 font-medium">Tutar</th>
                      <th className="py-2 font-medium">Durum</th>
                      <th className="py-2 font-medium">Son hatırlatma</th>
                      <th className="py-2" />
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-stone-100">
                    {list.map((c) => (
                      <tr key={c.id}>
                        <td className="py-2">
                          <input
                            type="checkbox"
                            aria-label={`${c.participantName} seç`}
                            disabled={c.status === "PAID"}
                            checked={selected.has(c.id)}
                            onChange={() => toggle(c.id)}
                            className="accent-[var(--brand)]"
                          />
                        </td>
                        <td className="py-2">
                          {c.participantName}
                          <span className="block text-xs text-stone-500">{c.groupName}</span>
                        </td>
                        <td className="py-2">{c.periodName}</td>
                        <td className="py-2">{formatKurus(c.amountKurus)}</td>
                        <td className="py-2">
                          <Badge tone={feeTone[c.status]}>{feeStatusLabel[c.status]}</Badge>
                          {c.paymentNote && <span className="block text-xs text-stone-500">{c.paymentNote}</span>}
                        </td>
                        <td className="py-2 text-xs text-stone-500">{c.lastReminderAt ? formatDateTime(c.lastReminderAt, timeZone) : "—"}</td>
                        <td className="py-2 text-right">
                          <PaymentToggle charge={c} />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <ReminderForm chargeIds={[...selected]} onSent={() => setSelected(new Set())} />
            </div>
          )
        }
      </QueryView>
    </Card>
  );
}

function PaymentToggle({ charge }: { charge: FeeChargeDto }) {
  const queryClient = useQueryClient();
  const [note, setNote] = useState("");
  const [asking, setAsking] = useState(false);
  const paid = charge.status === "PAID";
  const update = useMutation({
    mutationFn: () => unwrap(api.POST("/api/fees/charges/{chargeId}/payment", { params: { path: { chargeId: charge.id } }, body: { paid: !paid, note: note.trim() || null } })),
    onSuccess: () => {
      setAsking(false);
      setNote("");
      void queryClient.invalidateQueries({ queryKey: ["fee-charges"] });
      void queryClient.invalidateQueries({ queryKey: ["fee-periods"] });
    },
  });

  if (!asking) {
    return (
      <Button size="sm" variant={paid ? "ghost" : "secondary"} onClick={() => setAsking(true)}>
        {paid ? "Ödenmedi yap" : "Ödendi"}
      </Button>
    );
  }
  return (
    <div className="flex items-center justify-end gap-1">
      <div className="w-36">
        <Input aria-label="Ödeme notu" placeholder="Not (ör. havale)" value={note} onChange={(e) => setNote(e.target.value)} />
      </div>
      <Button size="sm" busy={update.isPending} onClick={() => update.mutate()}>
        Onayla
      </Button>
      <Button size="sm" variant="ghost" onClick={() => setAsking(false)}>
        Vazgeç
      </Button>
      {update.isError && <ErrorNotice error={update.error} />}
    </div>
  );
}

const PLACEHOLDERS = "{veli}, {cocuk}, {donem}, {tutar}, {sonOdeme}";

/** Seçili borçlara ya da hiçbiri seçili değilse tüm gecikmiş borçlara hatırlatma. */
function ReminderForm({ chargeIds, onSent }: { chargeIds: string[]; onSent: () => void }) {
  const queryClient = useQueryClient();
  const templates = useQuery({ queryKey: ["fee-templates"], queryFn: () => unwrap(api.GET("/api/fees/templates")) });
  const [title, setTitle] = useState("Aidat hatırlatması");
  const [body, setBody] = useState("");
  const send = useMutation({
    mutationFn: () => unwrap(api.POST("/api/fees/reminders", { body: { chargeIds, title: title.trim(), body: body.trim() } })),
    onSuccess: () => {
      onSent();
      void queryClient.invalidateQueries({ queryKey: ["fee-charges"] });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    send.mutate();
  };
  const applyTemplate = (id: string) => {
    const t = templates.data?.find((x) => x.id === id);
    if (t) {
      setTitle(t.title);
      setBody(t.body);
    }
  };

  return (
    <form onSubmit={submit} className="space-y-3 rounded-lg bg-stone-50 p-3">
      <p className="text-sm font-medium">
        Hatırlatma gönder: {chargeIds.length > 0 ? `${chargeIds.length} seçili borç` : "tüm gecikmiş borçlar"}
      </p>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Hazır şablon">
          {(id) => (
            <Select id={id} defaultValue="" onChange={(e) => applyTemplate(e.target.value)}>
              <option value="">Seçin…</option>
              {templates.data?.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.title}
                </option>
              ))}
            </Select>
          )}
        </Field>
        <Field label="Başlık">{(id) => <Input id={id} value={title} onChange={(e) => setTitle(e.target.value)} />}</Field>
      </div>
      <Field label="Mesaj" hint={`Kullanılabilecek alanlar: ${PLACEHOLDERS}`}>
        {(id) => <Textarea id={id} rows={3} required value={body} onChange={(e) => setBody(e.target.value)} />}
      </Field>
      {send.isError && <ErrorNotice error={send.error} />}
      {send.isSuccess && (
        <SuccessNotice>
          {send.data.charges} borç için {send.data.notifiedGuardians} veliye bildirim gönderildi.
        </SuccessNotice>
      )}
      <Button type="submit" busy={send.isPending} disabled={!body.trim()}>
        Gönder
      </Button>
    </form>
  );
}

function PeriodForm({ onDone }: { onDone: () => void }) {
  const { today } = useSession();
  const queryClient = useQueryClient();
  const [name, setName] = useState("");
  const [amount, setAmount] = useState("");
  const [dueDate, setDueDate] = useState(today);
  const amountKurus = parseLiraToKurus(amount);
  const create = useMutation({
    mutationFn: () => unwrap(api.POST("/api/fees/periods", { body: { name: name.trim(), amountKurus: amountKurus!, dueDate } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["fee-periods"] });
      void queryClient.invalidateQueries({ queryKey: ["fee-charges"] });
      onDone();
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (amountKurus !== null) create.mutate();
  };

  return (
    <Card title="Yeni aidat dönemi" className="mb-4">
      <form onSubmit={submit} className="space-y-3">
        <div className="grid gap-3 sm:grid-cols-3">
          <Field label="Dönem adı">{(id) => <Input id={id} required placeholder="ör. Ocak 2027" value={name} onChange={(e) => setName(e.target.value)} />}</Field>
          <Field label="Tutar (₺)" hint={amount && amountKurus === null ? "Geçerli bir tutar girin (ör. 7.500 ya da 7500,50)." : undefined}>
            {(id) => <Input id={id} required inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />}
          </Field>
          <Field label="Son ödeme günü">{(id) => <Input id={id} type="date" required value={dueDate} onChange={(e) => setDueDate(e.target.value)} />}</Field>
        </div>
        <p className="text-sm text-stone-600">Dönem açılınca kurumdaki tüm aktif çocuklara bu tutarda borç yazılır.</p>
        {create.isError && <ErrorNotice error={create.error} />}
        <div className="flex gap-2">
          <Button type="submit" busy={create.isPending} disabled={amountKurus === null || amountKurus <= 0}>
            Dönemi aç
          </Button>
          <Button variant="ghost" onClick={onDone}>
            Vazgeç
          </Button>
        </div>
      </form>
    </Card>
  );
}
