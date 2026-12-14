"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { ConsentDecision, EventDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { AudienceSelect, useDefaultAudience } from "@/features/community/audience-select";
import { can, isGuardian } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { groupBy } from "@/lib/collections";
import { addMonths, dateIn, daysOfMonth, formatDate, formatMonth, formatTime, monthOf, weekdayIndex, zonedLocalToInstant } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Checkbox, Field, Input, Textarea } from "@/components/ui/form";
import { Badge, Card, PageHeader } from "@/components/ui/layout";

const WEEKDAYS = ["Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz"];

export function EventsScreen() {
  const { viewer, today } = useSession();
  const [month, setMonth] = useState(monthOf(today));
  const [composing, setComposing] = useState(false);
  const days = daysOfMonth(month);
  const query = useQuery({
    queryKey: ["events", month],
    queryFn: () => unwrap(api.GET("/api/events", { params: { query: { from: days[0], to: days.at(-1)! } } })),
  });

  return (
    <>
      <PageHeader
        title="Etkinlik takvimi"
        actions={
          <>
            <Button variant="secondary" size="sm" aria-label="Önceki ay" onClick={() => setMonth(addMonths(month, -1))}>
              ‹
            </Button>
            <span className="min-w-32 text-center font-medium">{formatMonth(month)}</span>
            <Button variant="secondary" size="sm" aria-label="Sonraki ay" onClick={() => setMonth(addMonths(month, 1))}>
              ›
            </Button>
            {can(viewer, "POST /api/events") && !composing && <Button onClick={() => setComposing(true)}>Yeni etkinlik</Button>}
          </>
        }
      />
      {composing && <EventForm onDone={() => setComposing(false)} />}
      <QueryView query={query}>
        {(events) => (
          <div className="space-y-4">
            <MonthGrid days={days} events={events} />
            {events.length === 0 ? (
              <Empty>Bu ay için etkinlik yok.</Empty>
            ) : (
              <ul className="space-y-3">
                {events.map((e) => (
                  <li key={e.id}>
                    <EventCard event={e} month={month} />
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}
      </QueryView>
    </>
  );
}

function MonthGrid({ days, events }: { days: string[]; events: EventDto[] }) {
  const { timeZone, today } = useSession();
  const byDay = groupBy(events, (e) => dateIn(e.startsAt, timeZone));
  const leading = weekdayIndex(days[0]);

  return (
    <div className="hidden overflow-hidden rounded-xl border border-stone-200 bg-white sm:block" aria-hidden>
      <div className="grid grid-cols-7 border-b border-stone-200 bg-stone-50 text-center text-xs font-medium text-stone-600">
        {WEEKDAYS.map((d) => (
          <div key={d} className="py-2">
            {d}
          </div>
        ))}
      </div>
      <div className="grid grid-cols-7">
        {Array.from({ length: leading }, (_, i) => (
          <div key={`pad-${i}`} className="min-h-20 border-r border-b border-stone-100 bg-stone-50/50" />
        ))}
        {days.map((day) => (
          <div key={day} className="min-h-20 border-r border-b border-stone-100 p-1">
            <span className={`text-xs ${day === today ? "rounded-full bg-brand px-1.5 py-0.5 text-brand-contrast" : "text-stone-500"}`}>
              {Number(day.slice(8))}
            </span>
            {byDay.get(day)?.map((e) => (
              <p key={e.id} className="mt-1 truncate rounded bg-brand-soft px-1 text-xs text-brand">
                {e.title}
              </p>
            ))}
          </div>
        ))}
      </div>
    </div>
  );
}

function EventCard({ event: e, month }: { event: EventDto; month: string }) {
  const { viewer, timeZone } = useSession();
  const day = dateIn(e.startsAt, timeZone);
  return (
    <Card title={e.title} actions={<Badge tone="brand">{e.groupName ?? "Tüm kurum"}</Badge>}>
      <p className="text-sm text-stone-600">
        {formatDate(day, { weekday: "long", day: "numeric", month: "long" })} · {formatTime(e.startsAt, timeZone)}
        {e.endsAt && `–${formatTime(e.endsAt, timeZone)}`}
        {e.location && ` · ${e.location}`}
      </p>
      <p className="mt-2 text-sm whitespace-pre-line">{e.description}</p>
      {e.requiresConsent &&
        (isGuardian(viewer) ? (
          <GuardianConsents event={e} month={month} />
        ) : (
          <StaffConsentSummary event={e} />
        ))}
    </Card>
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
    <div className="mt-3 space-y-2 rounded-lg bg-amber-50 p-3">
      <p className="text-sm font-medium text-amber-900">Bu etkinlik için izniniz gerekiyor.</p>
      {consents.map((c) => (
        <div key={c.participantId} className="flex flex-wrap items-center justify-between gap-2 text-sm">
          <span>
            {c.participantName}:{" "}
            {c.decision ? <strong>{c.decision === "APPROVED" ? "Katılabilir" : "Katılamaz"}</strong> : <span className="text-stone-600">karar bekleniyor</span>}
          </span>
          {canDecide && (
            <div className="flex gap-2">
              {(["DECLINED", "APPROVED"] as const).map((decision) => (
                <Button
                  key={decision}
                  size="sm"
                  variant={c.decision === decision ? "primary" : "secondary"}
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
    </div>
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
    <div className="mt-3 rounded-lg bg-stone-50 p-3 text-sm">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="flex flex-wrap gap-2">
          <Badge tone="success">{event.approvedCount ?? 0} izin verdi</Badge>
          <Badge tone="danger">{event.declinedCount ?? 0} vermedi</Badge>
          <Badge tone="warning">{event.pendingCount ?? 0} bekliyor</Badge>
        </span>
        {can(viewer, "GET /api/events/{eventId}/consents") && (
          <Button size="sm" variant="ghost" onClick={() => setOpen(!open)} aria-expanded={open}>
            {open ? "Gizle" : "Ayrıntı"}
          </Button>
        )}
      </div>
      {open && (
        <div className="mt-2">
          <QueryView query={details}>
            {(list) => (
              <ul className="divide-y divide-stone-200">
                {list.map((c) => (
                  <li key={c.participantId} className="flex justify-between py-1">
                    <span>{c.participantName}</span>
                    <span className="text-stone-600">
                      {c.decision ? (c.decision === "APPROVED" ? "İzin verdi" : "İzin vermedi") : "Bekliyor"}
                      {c.decidedByName && ` · ${c.decidedByName}`}
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </QueryView>
        </div>
      )}
    </div>
  );
}

function EventForm({ onDone }: { onDone: () => void }) {
  const { timeZone, today } = useSession();
  const queryClient = useQueryClient();
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [startsAt, setStartsAt] = useState(`${today}T10:00`);
  const [endsAt, setEndsAt] = useState("");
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
            startsAt: zonedLocalToInstant(startsAt, timeZone),
            endsAt: endsAt ? zonedLocalToInstant(endsAt, timeZone) : null,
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
    <Card title="Yeni etkinlik" className="mb-4">
      <form onSubmit={submit} className="space-y-3">
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Başlık">{(id) => <Input id={id} required value={title} onChange={(e) => setTitle(e.target.value)} />}</Field>
          <AudienceSelect value={groupId} onChange={setGroupId} />
          <Field label="Başlangıç">{(id) => <Input id={id} type="datetime-local" required value={startsAt} onChange={(e) => setStartsAt(e.target.value)} />}</Field>
          <Field label="Bitiş (isteğe bağlı)">
            {(id) => <Input id={id} type="datetime-local" min={startsAt} value={endsAt} onChange={(e) => setEndsAt(e.target.value)} />}
          </Field>
          <Field label="Yer (isteğe bağlı)">{(id) => <Input id={id} value={location} onChange={(e) => setLocation(e.target.value)} />}</Field>
        </div>
        <Field label="Açıklama">{(id) => <Textarea id={id} required value={description} onChange={(e) => setDescription(e.target.value)} />}</Field>
        <Checkbox label="Veli izni gereksin (izin formu)" checked={requiresConsent} onChange={(e) => setRequiresConsent(e.target.checked)} />
        <p className="text-xs text-stone-500">Saatler kurumun saat dilimindedir ({timeZone}).</p>
        {create.isError && <ErrorNotice error={create.error} />}
        <div className="flex gap-2">
          <Button type="submit" busy={create.isPending}>
            Oluştur
          </Button>
          <Button variant="ghost" onClick={onDone}>
            Vazgeç
          </Button>
        </div>
      </form>
    </Card>
  );
}
