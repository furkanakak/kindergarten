"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type CSSProperties, type FormEvent } from "react";
import { useOwnAddAction } from "@/components/app/add-action";
import type { ConsentDecision, EventDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { AudienceSelect, useDefaultAudience } from "@/features/community/audience-select";
import { can, isGuardian } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { groupBy } from "@/lib/collections";
import { addMonths, dateIn, daysOfMonth, formatDate, formatMonth, formatTime, monthOf, weekdayIndex, zonedLocalToInstant } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Input, Switch, Textarea } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, Detail, PageHeader, Stat } from "@/components/ui/layout";
import { RemoteImage } from "@/components/ui/remote-image";
import { Sheet } from "@/components/ui/sheet";

const WEEKDAYS = ["Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz"];

export function EventsScreen() {
  const { viewer, today, timeZone } = useSession();
  const [month, setMonth] = useState(monthOf(today));
  const [composing, setComposing] = useState(false);
  const [openId, setOpenId] = useState<string | null>(null);
  // Takvimde dokunulan gün: o günün etkinlikleri listede vurgulanır ve ilkine kaydırılır.
  const [picked, setPicked] = useState<string | null>(null);
  const days = daysOfMonth(month);
  const query = useQuery({
    queryKey: ["events", month],
    queryFn: () => unwrap(api.GET("/api/events", { params: { query: { from: days[0], to: days.at(-1)! } } })),
  });
  const canCreate = can(viewer, "POST /api/events");
  // Ekranın kendi ekleme düğmesi var: kabuğun hızlı işlem düğmesi gizlenir (bir ekranda iki "+" olmaz).
  useOwnAddAction(canCreate);
  const opened = openId ? query.data?.find((e) => e.id === openId) : undefined;

  return (
    <>
      <PageHeader
        title="Etkinlik takvimi"
        description={formatMonth(month)}
        color={moduleColor("cal")}
        actions={canCreate && <BarButton icon="plus" label="Yeni etkinlik" onClick={() => setComposing(true)} />}
      />
      <section className="card">
        <div className="row between" style={{ flexWrap: "nowrap" }}>
          <Button variant="ghost" size="sm" icon="back" aria-label="Önceki ay" onClick={() => setMonth(addMonths(month, -1))} />
          <h3>{formatMonth(month)}</h3>
          <Button variant="ghost" size="sm" icon="chev" aria-label="Sonraki ay" onClick={() => setMonth(addMonths(month, 1))} />
        </div>
        <MonthGrid
          days={days}
          events={query.data ?? []}
          picked={picked}
          onPick={(day, first) => {
            setPicked(day);
            document.getElementById(`event-${first}`)?.scrollIntoView({ behavior: "smooth", block: "center" });
          }}
        />
      </section>
      <QueryView query={query}>
        {(events) =>
          events.length === 0 ? (
            <Empty>Bu ay için etkinlik yok.</Empty>
          ) : (
            <ul className="list">
              {events.map((e) => (
                <li key={e.id} id={`event-${e.id}`}>
                  <EventRow
                    event={e}
                    highlighted={picked === dateIn(e.startsAt, timeZone)}
                    onOpen={() => {
                      setPicked(dateIn(e.startsAt, timeZone));
                      setOpenId(e.id);
                    }}
                  />
                </li>
              ))}
            </ul>
          )
        }
      </QueryView>
      {canCreate && (
        <Button fill icon="plus" onClick={() => setComposing(true)}>
          Etkinlik ekle
        </Button>
      )}
      <Sheet open={!!opened} onClose={() => setOpenId(null)} title={opened?.title}>
        {opened && <EventDetail event={opened} month={month} />}
      </Sheet>
      {canCreate && (
        <Sheet open={composing} onClose={() => setComposing(false)} title="Yeni etkinlik">
          <EventForm onDone={() => setComposing(false)} />
        </Sheet>
      )}
    </>
  );
}

/**
 * Ay takvimi (`.cal`): etkinlik olan günlerde nokta; bugün seçili. Etkinlikli güne dokununca o gün işaretlenir ve
 * listedeki etkinlikleri vurgulanır (ilkine kaydırılır).
 */
function MonthGrid({
  days,
  events,
  picked,
  onPick,
}: {
  days: string[];
  events: EventDto[];
  picked: string | null;
  onPick: (day: string, firstEventId: string) => void;
}) {
  const { timeZone, today } = useSession();
  const byDay = groupBy(events, (e) => dateIn(e.startsAt, timeZone));
  const leading = weekdayIndex(days[0]);

  return (
    <div className="cal">
      {WEEKDAYS.map((d) => (
        <span key={d} aria-hidden>
          {d}
        </span>
      ))}
      {Array.from({ length: leading }, (_, i) => (
        <span key={`pad-${i}`} aria-hidden />
      ))}
      {days.map((day) => {
        const list = byDay.get(day);
        return (
          <button
            key={day}
            type="button"
            className={`${day === today ? "on" : ""}${list ? " ev" : ""}`.trim() || undefined}
            aria-pressed={list ? day === picked : undefined}
            style={day === picked && day !== today ? { background: "var(--brand-soft)", boxShadow: "inset 0 0 0 2px var(--brand)" } : undefined}
            aria-label={`${formatDate(day, { day: "numeric", month: "long" })}${list ? `, ${list.length} etkinlik` : ""}`}
            aria-current={day === today ? "date" : undefined}
            disabled={!list}
            onClick={() => list && onPick(day, list[0].id)}
          >
            {Number(day.slice(8))}
          </button>
        );
      })}
    </div>
  );
}

/** Kapak: yüklenen görsel, yoksa modül renginde ikonlu zemin. */
function Cover({ event, size = 32 }: { event: EventDto; size?: number }) {
  if (event.coverUrl) return <RemoteImage src={event.coverUrl} alt="" className="size-full object-cover" />;
  return (
    <div
      className="grid size-full place-items-center"
      style={{ background: `color-mix(in srgb, ${moduleColor("event")} 22%, var(--surface))` } as CSSProperties}
      aria-hidden
    >
      <Icon name="event" size={size} />
    </div>
  );
}

function when(e: EventDto, timeZone: string) {
  const day = dateIn(e.startsAt, timeZone);
  return `${formatDate(day, { weekday: "long", day: "numeric", month: "long" })} · ${formatTime(e.startsAt, timeZone)}${e.endsAt ? `–${formatTime(e.endsAt, timeZone)}` : ""}`;
}

/** Etkinlik satırı (`.evr`): kapak, ad, gün ve saat, yer; takvimde günü seçilen etkinlik vurgulanır. */
function EventRow({ event: e, highlighted, onOpen }: { event: EventDto; highlighted: boolean; onOpen: () => void }) {
  const { timeZone } = useSession();
  return (
    <button
      type="button"
      className="evr"
      onClick={onOpen}
      aria-current={highlighted || undefined}
      style={highlighted ? { background: "var(--brand-soft)", boxShadow: "inset 0 0 0 2.5px var(--brand), var(--sh)" } : undefined}
    >
      <span className="evr-m">
        <Cover event={e} />
      </span>
      <span className="evr-t">
        <b>{e.title}</b>
        <small>{when(e, timeZone)}</small>
        <small className="muted">{[e.location, e.groupName ?? "Tüm kurum"].filter(Boolean).join(" · ")}</small>
        {e.requiresConsent && (
          <span>
            <Badge tone="warning">İzin gerekli</Badge>
          </span>
        )}
      </span>
      <Icon name="chev" size={18} />
    </button>
  );
}

/** Etkinlik ayrıntısı (alt sayfada): kapak, açıklama, bilgiler ve izin bölümü. */
function EventDetail({ event: e, month }: { event: EventDto; month: string }) {
  const { viewer, timeZone } = useSession();
  const day = dateIn(e.startsAt, timeZone);
  return (
    <>
      <div className="card post">
        <div className="media">
          <Cover event={e} size={56} />
        </div>
        <div className="grid gap-2.5 p-[14px]">
          <p className="whitespace-pre-line" style={{ padding: 0 }}>
            {e.description}
          </p>
          <dl>
            <Detail label="Tarih">{formatDate(day, { weekday: "long", day: "numeric", month: "long", year: "numeric" })}</Detail>
            <Detail label="Saat">
              {formatTime(e.startsAt, timeZone)}
              {e.endsAt && `–${formatTime(e.endsAt, timeZone)}`}
            </Detail>
            {e.location && <Detail label="Yer">{e.location}</Detail>}
            <Detail label="Kime">{e.groupName ?? "Tüm kurum"}</Detail>
          </dl>
        </div>
      </div>
      {e.requiresConsent && (isGuardian(viewer) ? <GuardianConsents event={e} month={month} /> : <StaffConsentSummary event={e} />)}
    </>
  );
}

/** Veli, izin formu isteyen etkinlikte her çocuğu için "katılabilir / katılamaz" der. */
function GuardianConsents({ event, month }: { event: EventDto; month: string }) {
  const { viewer } = useSession();
  const queryClient = useQueryClient();
  const decide = useMutation({
    mutationFn: (input: { participantId: string; decision: ConsentDecision }) =>
      unwrap(api.POST("/api/events/{eventId}/consents", { params: { path: { eventId: event.id } }, body: input })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ["events", month] }),
  });
  const consents = event.myConsents ?? [];
  const canDecide = can(viewer, "POST /api/events/{eventId}/consents");

  return (
    <section className="card tint" style={{ "--cx": "var(--c2)" } as CSSProperties}>
      <h3>Bu etkinlik için izniniz gerekiyor.</h3>
      {consents.map((c) => (
        <div key={c.participantId} className="grid gap-2">
          <div className="row between">
            <b>{c.participantName}</b>
            {c.decision ? (
              <Badge tone={c.decision === "APPROVED" ? "success" : "danger"}>{c.decision === "APPROVED" ? "Katılabilir" : "Katılamaz"}</Badge>
            ) : (
              <Badge tone="warning">karar bekleniyor</Badge>
            )}
          </div>
          {canDecide && (
            <div className="btns">
              {(["APPROVED", "DECLINED"] as const).map((decision) => (
                <Button
                  key={decision}
                  size="sm"
                  variant={c.decision === decision ? "primary" : "neutral"}
                  icon={decision === "APPROVED" ? "check" : undefined}
                  disabled={decide.isPending}
                  onClick={() => decide.mutate({ participantId: c.participantId, decision })}
                >
                  {decision === "APPROVED" ? "İzin veriyorum" : "İzin vermiyorum"}
                </Button>
              ))}
            </div>
          )}
        </div>
      ))}
      {decide.isError && <ErrorNotice error={decide.error} />}
    </section>
  );
}

function StaffConsentSummary({ event }: { event: EventDto }) {
  const { viewer } = useSession();
  const [open, setOpen] = useState(false);
  const details = useQuery({
    queryKey: ["event-consents", event.id],
    enabled: open,
    queryFn: () => unwrap(api.GET("/api/events/{eventId}/consents", { params: { path: { eventId: event.id } } })),
  });
  return (
    <>
      <div className="grid3">
        <Stat value={event.approvedCount ?? 0} label="izin verdi" color="var(--ok)" />
        <Stat value={event.declinedCount ?? 0} label="vermedi" color="var(--danger)" />
        <Stat value={event.pendingCount ?? 0} label="bekliyor" color="var(--c2)" />
      </div>
      {can(viewer, "GET /api/events/{eventId}/consents") && (
        <Button variant="secondary" fill onClick={() => setOpen(!open)} aria-expanded={open}>
          {open ? "Gizle" : "Ayrıntı"}
        </Button>
      )}
      {open && (
        <QueryView query={details}>
          {(list) => (
            <dl className="card flat" style={{ gap: 0 }}>
              {list.map((c) => (
                <Detail key={c.participantId} label={c.participantName}>
                  {c.decision ? (c.decision === "APPROVED" ? "İzin verdi" : "İzin vermedi") : "Bekliyor"}
                  {c.decidedByName && ` · ${c.decidedByName}`}
                </Detail>
              ))}
            </dl>
          )}
        </QueryView>
      )}
    </>
  );
}

function EventForm({ onDone }: { onDone: () => void }) {
  const { timeZone, today } = useSession();
  const queryClient = useQueryClient();
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  // Tarih ve saatler ayrı tek alanlar (uygulamadaki gibi): etkinlik aynı gün içinde başlar ve biter.
  const [date, setDate] = useState(today);
  const [startTime, setStartTime] = useState("10:00");
  const [endTime, setEndTime] = useState("");
  const endValid = !endTime || endTime > startTime;
  const [location, setLocation] = useState("");
  const [requiresConsent, setRequiresConsent] = useState(false);
  const [groupId, setGroupId] = useState(useDefaultAudience());

  const create = useMutation({
    mutationFn: () =>
      unwrap(
        api.POST("/api/events", {
          body: {
            title: title.trim(),
            description: description.trim(),
            startsAt: zonedLocalToInstant(`${date}T${startTime}`, timeZone),
            endsAt: endTime ? zonedLocalToInstant(`${date}T${endTime}`, timeZone) : null,
            location: location.trim() || null,
            groupId,
            requiresConsent,
          },
        }),
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["events"] });
      onDone();
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };

  return (
    <form onSubmit={submit} className="grid gap-3.5">
      <Field label="Etkinlik adı">{(id) => <Input id={id} required value={title} onChange={(e) => setTitle(e.target.value)} />}</Field>
      <Field label="Tarih">{(id) => <Input id={id} type="date" required min={today} value={date} onChange={(e) => setDate(e.target.value)} />}</Field>
      <div className="grid2">
        <Field label="Başlangıç">{(id) => <Input id={id} type="time" required value={startTime} onChange={(e) => setStartTime(e.target.value)} />}</Field>
        <Field label="Bitiş (isteğe bağlı)" error={endValid ? undefined : "Bitiş başlangıçtan sonra olmalı"}>
          {(id) => <Input id={id} type="time" min={startTime} value={endTime} onChange={(e) => setEndTime(e.target.value)} />}
        </Field>
      </div>
      <Field label="Yer (isteğe bağlı)">{(id) => <Input id={id} value={location} onChange={(e) => setLocation(e.target.value)} />}</Field>
      <Field label="Açıklama">{(id) => <Textarea id={id} required value={description} onChange={(e) => setDescription(e.target.value)} />}</Field>
      <AudienceSelect value={groupId} onChange={setGroupId} />
      <Switch
        label="Veli izni gereksin (izin formu)"
        sub="Gezi gibi okul dışı etkinlikler için"
        checked={requiresConsent}
        onChange={(e) => setRequiresConsent(e.target.checked)}
      />
      <p className="note">Saatler kurumun saat dilimindedir ({timeZone}).</p>
      {create.isError && <ErrorNotice error={create.error} />}
      <Button type="submit" fill icon="check" busy={create.isPending} disabled={!endValid}>
        Oluştur
      </Button>
      <Button variant="ghost" fill onClick={onDone}>
        Vazgeç
      </Button>
    </form>
  );
}
