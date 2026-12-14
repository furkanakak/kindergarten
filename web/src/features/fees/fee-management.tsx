"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { useOwnAddAction } from "@/components/app/add-action";
import type { FeeChargeDto, FeePeriodDto, FeeStatus } from "@/api/schema";
import { feeStatusValues } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { formatDate, formatDateTime, formatKurus, parseLiraToKurus } from "@/lib/format";
import { feeStatusLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Checkbox, Field, Input, Select, Textarea } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, Detail, PageHeader, Section, Stat } from "@/components/ui/layout";
import { Sheet } from "@/components/ui/sheet";
import { feeTone } from "./fee-status";

/**
 * Aidat yönetimi (FEES izni: müdür, muhasebe). Dönem açılınca kurumdaki tüm aktif çocuklara borç yazılır;
 * ödemeler elle işaretlenir. Online tahsilat bu sürümde yok (bkz. README açık konular).
 */
export function FeeManagement() {
  const [periodId, setPeriodId] = useState<string>("");
  const [creating, setCreating] = useState(false);
  // Ekranın kendi ekleme düğmesi var: kabuğun hızlı işlem düğmesi gizlenir (bir ekranda iki "+" olmaz).
  useOwnAddAction();
  const periods = useQuery({ queryKey: ["fee-periods"], queryFn: () => unwrap(api.GET("/api/fees/periods")) });
  const list = periods.data ?? [];
  const selected = list.find((p) => p.id === periodId);
  // Başlıktaki sayılar: seçili dönemin ya da bütün dönemlerin toplamı.
  const counted = selected ? [selected] : list;
  const sum = (key: "paidCount" | "unpaidCount" | "overdueCount") => counted.reduce((n, p) => n + p[key], 0);

  return (
    <>
      <PageHeader
        title="Aidat"
        description={selected?.name ?? "Aidat takibi"}
        color={moduleColor("fee")}
        actions={<BarButton icon="plus" label="Yeni dönem" onClick={() => setCreating(true)} />}
        extra={
          list.length > 0 && (
            <div className="row" style={{ gap: 8 }}>
              <Badge tone="success">Ödendi {sum("paidCount")}</Badge>
              <Badge tone="warning">Bekliyor {sum("unpaidCount")}</Badge>
              <Badge tone="danger">Gecikti {sum("overdueCount")}</Badge>
            </div>
          )
        }
      />
      <Sheet open={creating} onClose={() => setCreating(false)} title="Yeni aidat dönemi">
        <PeriodForm onDone={() => setCreating(false)} />
      </Sheet>
      <QueryView query={periods}>
        {(list) => (
          <>
            <PeriodList periods={list} selected={periodId} onSelect={setPeriodId} />
            <Charges periodId={periodId} />
          </>
        )}
      </QueryView>
    </>
  );
}

function PeriodList({ periods, selected, onSelect }: { periods: FeePeriodDto[]; selected: string; onSelect: (id: string) => void }) {
  if (periods.length === 0) return <Empty>Henüz aidat dönemi açılmamış.</Empty>;
  const current = periods.find((p) => p.id === selected);
  return (
    <Section title="Dönemler">
      <div className="chips" role="group" aria-label="Dönem">
        <button type="button" className="chip" aria-pressed={selected === ""} onClick={() => onSelect("")}>
          Tümü
        </button>
        {periods.map((p) => (
          <button key={p.id} type="button" className="chip" aria-pressed={selected === p.id} onClick={() => onSelect(selected === p.id ? "" : p.id)}>
            {p.name}
          </button>
        ))}
      </div>
      {current && (
        <div className="grid2">
          <Stat value={formatKurus(current.amountKurus)} label={`Tutar · son ödeme ${formatDate(current.dueDate)}`} color="var(--c4)" />
          <Stat value={current.paidCount} label="Ödendi" color="var(--c1)" />
          <Stat value={current.unpaidCount} label="Bekliyor" color="var(--c2)" />
          <Stat value={current.overdueCount} label="Gecikmiş" color="var(--c5)" />
        </div>
      )}
    </Section>
  );
}

function Charges({ periodId }: { periodId: string }) {
  const { timeZone } = useSession();
  const [status, setStatus] = useState<FeeStatus | "">("");
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [paying, setPaying] = useState<FeeChargeDto | null>(null);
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
    <Section title="Borçlar">
      <div className="chips" role="group" aria-label="Duruma göre süz">
        <button type="button" className="chip" aria-pressed={status === ""} onClick={() => setStatus("")}>
          Tüm durumlar
        </button>
        {feeStatusValues.map((s) => (
          <button key={s} type="button" className="chip" aria-pressed={status === s} onClick={() => setStatus(s)}>
            {feeStatusLabel[s]}
          </button>
        ))}
      </div>
      <QueryView query={charges}>
        {(list) =>
          list.length === 0 ? (
            <Empty>Bu seçimde borç yok.</Empty>
          ) : (
            <>
              <ul className="list">
                {list.map((c) => (
                  <li key={c.id} className="card kid">
                    <Checkbox
                      label={<span className="sr-only">{c.participantName} seç</span>}
                      disabled={c.status === "PAID"}
                      checked={selected.has(c.id)}
                      onChange={() => toggle(c.id)}
                    />
                    <span className="kid-m">
                      <span>
                        <b>{c.participantName}</b>
                        <small>
                          {c.groupName} · {c.periodName} · {formatKurus(c.amountKurus)}
                          {c.paymentNote && ` · ${c.paymentNote}`}
                          <br />
                          Son hatırlatma: {c.lastReminderAt ? formatDateTime(c.lastReminderAt, timeZone) : "—"}
                        </small>
                      </span>
                    </span>
                    <Badge tone={feeTone[c.status]}>{feeStatusLabel[c.status]}</Badge>
                    <Button size="sm" variant={c.status === "PAID" ? "ghost" : "secondary"} icon={c.status === "PAID" ? undefined : "check"} onClick={() => setPaying(c)}>
                      {c.status === "PAID" ? "Ödenmedi yap" : "Ödendi"}
                    </Button>
                  </li>
                ))}
              </ul>
              <ReminderForm chargeIds={[...selected]} onSent={() => setSelected(new Set())} />
            </>
          )
        }
      </QueryView>
      <p className="note">Uygulamada ödeme alınmaz. Okulda alınan ödemeler buraya kaydedilir.</p>
      <Sheet open={paying !== null} onClose={() => setPaying(null)} title={paying?.participantName}>
        {paying && <PaymentForm charge={paying} onDone={() => setPaying(null)} />}
      </Sheet>
    </Section>
  );
}

/** Ödemeyi elle işaretleme (ya da geri alma); isteğe bağlı not. */
function PaymentForm({ charge, onDone }: { charge: FeeChargeDto; onDone: () => void }) {
  const queryClient = useQueryClient();
  const [note, setNote] = useState("");
  const paid = charge.status === "PAID";
  const update = useMutation({
    mutationFn: () => unwrap(api.POST("/api/fees/charges/{chargeId}/payment", { params: { path: { chargeId: charge.id } }, body: { paid: !paid, note: note.trim() || null } })),
    onSuccess: () => {
      onDone();
      void queryClient.invalidateQueries({ queryKey: ["fee-charges"] });
      void queryClient.invalidateQueries({ queryKey: ["fee-periods"] });
    },
  });

  return (
    <>
      <dl>
        <Detail label="Dönem">{charge.periodName}</Detail>
        <Detail label="Tutar">{formatKurus(charge.amountKurus)}</Detail>
        <Detail label="Durum">{feeStatusLabel[charge.status]}</Detail>
      </dl>
      <Field label="Ödeme notu">{(id) => <Input id={id} placeholder="Not (ör. havale)" value={note} onChange={(e) => setNote(e.target.value)} />}</Field>
      {update.isError && <ErrorNotice error={update.error} />}
      <Button fill icon="check" busy={update.isPending} onClick={() => update.mutate()}>
        {paid ? "Ödenmedi yap" : "Ödendi olarak kaydet"}
      </Button>
      <Button fill variant="ghost" onClick={onDone}>
        Vazgeç
      </Button>
      <p className="note">Veli yalnızca durumu ve geçmişi görür.</p>
    </>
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
    <form onSubmit={submit} className="card grid gap-[14px]">
      <h3>Hatırlatma gönder: {chargeIds.length > 0 ? `${chargeIds.length} seçili borç` : "tüm gecikmiş borçlar"}</h3>
      <div className="grid gap-[14px] sm:grid-cols-2">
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
      <Button type="submit" icon="bell" fill busy={send.isPending} disabled={!body.trim()}>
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
    <form onSubmit={submit} className="grid gap-[14px]">
      <Field label="Dönem adı">{(id) => <Input id={id} required placeholder="ör. Ocak 2027" value={name} onChange={(e) => setName(e.target.value)} />}</Field>
      <Field label="Tutar (₺)" hint={amount && amountKurus === null ? "Geçerli bir tutar girin (ör. 7.500 ya da 7500,50)." : undefined}>
        {(id) => <Input id={id} required inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />}
      </Field>
      <Field label="Son ödeme günü">{(id) => <Input id={id} type="date" required value={dueDate} onChange={(e) => setDueDate(e.target.value)} />}</Field>
      <p className="note">Dönem açılınca kurumdaki tüm aktif çocuklara bu tutarda borç yazılır.</p>
      {create.isError && <ErrorNotice error={create.error} />}
      <Button type="submit" icon="check" fill busy={create.isPending} disabled={amountKurus === null || amountKurus <= 0}>
        Dönemi aç
      </Button>
      <Button variant="ghost" fill onClick={onDone}>
        Vazgeç
      </Button>
    </form>
  );
}
