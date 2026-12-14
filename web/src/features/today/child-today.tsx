"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState, type CSSProperties, type FormEvent, type ReactNode } from "react";
import type { AttendanceStatus, ChildTodayDto, DailyReportFields, MealAmount, ParticipantDto } from "@/api/schema";
import { DayPicker } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { can, hasFeature } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { addDays, formatTime, formatWeekday, fullName } from "@/lib/format";
import { attendanceLabel, handoverLabel, mealLabel, moodLabel } from "@/lib/labels";
import { MediaGrid } from "@/features/media/media-grid";
import { Button } from "@/components/ui/button";
import { ErrorNotice, Empty, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Icon, moduleColor, type IconName } from "@/components/ui/icon";
import { Avatar } from "@/components/ui/remote-image";
import { Badge, Detail, PageHeader, Section } from "@/components/ui/layout";
import { Sheet } from "@/components/ui/sheet";
import { CloudPath, type CloudStop } from "./cloud-path";

const attendanceTone: Record<AttendanceStatus, "success" | "danger" | "warning" | "neutral"> = {
  PRESENT: "success",
  ABSENT: "danger",
  REPORTED_ABSENT: "warning",
  UNKNOWN: "neutral",
};

/** Yaş (tam yıl); doğum tarihi yoksa boş. */
export function ageOf(birthDate: string | null | undefined, today: string): number | null {
  if (!birthDate) return null;
  const [by, bm, bd] = birthDate.split("-").map(Number);
  const [ty, tm, td] = today.split("-").map(Number);
  return ty - by - (tm < bm || (tm === bm && td < bd) ? 1 : 0);
}

/**
 * Velinin ana ekranı: çocuğun günü tek bakışta (prototip `home`). Başlıkta çocuk kartı, altında gün şeridi, günün
 * özeti, kısayollar, bulut yolu ve ayrıntılar. Kurumda kapalı modüllerin alanları sunucudan boş gelir; kartları da
 * modüle göre gösteririz. `shortcuts` özetin altına, `after` sayfanın sonuna konur (ana sayfanın kısayolları, etkinlikler).
 */
export function ChildToday({
  child,
  greeting,
  actions,
  picker,
  shortcuts,
  after,
}: {
  child: ParticipantDto;
  greeting: ReactNode;
  actions?: ReactNode;
  /** Birden çok çocuk varsa çocuk çipleri. */
  picker?: ReactNode;
  shortcuts?: ReactNode;
  after?: ReactNode;
}) {
  const { today } = useSession();
  const [date, setDate] = useState(today);
  const participantId = child.id;
  const query = useQuery({
    queryKey: ["child-today", participantId, date],
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}/today", { params: { path: { participantId }, query: { date } } })),
  });

  return (
    <>
      <PageHeader
        title={date === today ? `${child.firstName} bugün` : child.firstName}
        description={greeting}
        actions={actions}
        extra={
          <div className="grid gap-3">
            {picker}
            <KidCard child={query.data?.participant ?? child} day={query.data} />
          </div>
        }
      />
      <DayPicker value={date} onChange={setDate} />
      <QueryView query={query}>{(day) => <DayView day={day} shortcuts={shortcuts} />}</QueryView>
      {after}
    </>
  );
}

/** Başlıktaki çocuk kartı (prototip `kidCard`): fotoğraf, ad, sınıf ve yaş, yoklama rozeti. */
function KidCard({ child, day }: { child: ParticipantDto; day?: ChildTodayDto }) {
  const { me, viewer, today, timeZone } = useSession();
  const group = me.groups.find((g) => g.id === child.groupId);
  const age = ageOf(child.birthDate, today);
  const attendance = day?.attendance;
  const sub = [group?.name, age != null && `${age} yaş`].filter(Boolean).join(" · ");
  return (
    <div className="card row" style={{ display: "flex", padding: 12, gap: 12, flexWrap: "nowrap" }}>
      <Avatar name={fullName(child)} photoUrl={child.photoUrl} size="lg" />
      <span className="grid min-w-0 flex-1">
        <b style={{ fontFamily: "var(--fh)", fontSize: 17 }}>{fullName(child)}</b>
        {sub && <small className="muted">{sub}</small>}
        {attendance?.checkInAt && <small className="muted">Giriş {formatTime(attendance.checkInAt, timeZone)}</small>}
        {attendance?.guardianNote && <small className="muted">Notunuz: {attendance.guardianNote}</small>}
      </span>
      {attendance && hasFeature(viewer, "ATTENDANCE") && <Badge tone={attendanceTone[attendance.status]}>{attendanceLabel[attendance.status]}</Badge>}
    </div>
  );
}

function sleepMinutes(day: ChildTodayDto): number | null {
  if (day.report?.fields.napMinutes != null) return day.report.fields.napMinutes;
  const records = (day.sleep ?? []).filter((s) => s.minutes != null);
  return records.length ? records.reduce((sum, s) => sum + (s.minutes ?? 0), 0) : null;
}

function formatDuration(minutes: number): string {
  if (minutes < 60) return `${minutes} dk`;
  return `${(minutes / 60).toLocaleString("tr-TR", { maximumFractionDigits: 1 })} sa`;
}

/** Özet kutusu (prototip `.stat` + ikon). */
function DayStat({ icon, value, label }: { icon: IconName; value: ReactNode; label: string }) {
  return (
    <div className="stat" style={{ "--cx": moduleColor(icon) } as CSSProperties}>
      <Icon name={icon} size={28} />
      <b style={{ fontSize: 20 }}>{value}</b>
      <span>{label}</span>
    </div>
  );
}

function DayView({ day, shortcuts }: { day: ChildTodayDto; shortcuts?: ReactNode }) {
  const { viewer, timeZone, today } = useSession();
  const { participant, attendance, report, menu, medications, latestMedia } = day;
  const reports = hasFeature(viewer, "DAILY_REPORT");
  const menus = hasFeature(viewer, "MENU");
  const nap = sleepMinutes(day);
  const ate = reports && report && (report.fields.breakfast || report.fields.lunch || report.fields.snack);

  return (
    <>
      {reports && (
        <div className="grid3">
          <DayStat icon="meal" value={report?.fields.lunch ? mealLabel[report.fields.lunch] : "—"} label="Öğle yemeği" />
          <DayStat icon="sleep" value={nap != null ? formatDuration(nap) : "—"} label="Uyku" />
          <DayStat icon="child" value={report?.fields.mood ? moodLabel[report.fields.mood] : "—"} label="Ruh hâli" />
        </div>
      )}

      {shortcuts}

      {participant.allergies && (
        <div className="card tint row" style={{ display: "flex", "--cx": moduleColor("health"), gap: 12, flexWrap: "nowrap" } as CSSProperties}>
          <Icon name="health" size={32} />
          <span>
            <b style={{ fontFamily: "var(--fh)" }}>Alerji</b>
            <br />
            <small>{participant.allergies}</small>
          </span>
        </div>
      )}

      {can(viewer, "POST /api/participants/{participantId}/absence") && attendance.status !== "PRESENT" && (
        <AbsenceCard participantId={participant.id} defaultDate={day.date} alreadyReported={attendance.status === "REPORTED_ABSENT"} />
      )}

      {(hasFeature(viewer, "ATTENDANCE") || hasFeature(viewer, "HANDOVER")) && (
        <Section title={day.date === today ? "Bugün okulda" : formatWeekday(day.date)}>
          <DayPath day={day} />
        </Section>
      )}

      {(menus || reports) && (
        <div className="card">
          <div className="row between">
            <h3>{reports ? "Günlük rapor" : "Yemek"}</h3>
            {menus ? (
              <Link href="/yemek-listesi" className="link">
                Aylık liste
              </Link>
            ) : (
              <Icon name="meal" size={28} />
            )}
          </div>
          {(menus && menu) || ate ? (
            <>
              <MealRow label="Kahvaltı" menu={menus ? menu?.breakfast : null} amount={reports ? report?.fields.breakfast : null} />
              <MealRow label="Öğle" menu={menus ? menu?.lunch : null} amount={reports ? report?.fields.lunch : null} />
              <MealRow label="İkindi" menu={menus ? menu?.snack : null} amount={reports ? report?.fields.snack : null} />
            </>
          ) : (
            <p className="muted">{reports && !report ? "Öğretmen bu gün için henüz rapor girmedi." : "Bu gün için yemek listesi girilmemiş."}</p>
          )}
          {reports && report?.fields.note && <p className="msg-prev">{report.fields.note}</p>}
          {reports && report?.updatedBy && <p className="note">Giren: {report.updatedBy}</p>}
        </div>
      )}

      {hasFeature(viewer, "MEDICATION") && medications.length > 0 && (
        <Section
          title="İlaçlar"
          action={
            <Link href="/ilaclar" className="link">
              Talimatlar
            </Link>
          }
        >
          <ul className="list">
            {medications.map((dose) => (
              <li key={dose.medication.id} className="tile" style={{ "--cx": moduleColor("med") } as CSSProperties}>
                <span className="tile-ic">
                  <Icon name="med" />
                </span>
                <span className="tile-tx">
                  <b>{dose.medication.name}</b>
                  <small>
                    {dose.medication.dosage} · {dose.medication.timeOfDay}
                  </small>
                </span>
                <span className="tile-end">
                  {dose.givenAt ? (
                    <Badge tone="success">
                      Verildi {formatTime(dose.givenAt, timeZone)}
                      {dose.givenByName && ` · ${dose.givenByName}`}
                    </Badge>
                  ) : (
                    <Badge tone="warning">Bekliyor</Badge>
                  )}
                </span>
              </li>
            ))}
          </ul>
        </Section>
      )}

      {hasFeature(viewer, "MEDIA") && latestMedia.length > 0 && (
        <Section
          title="Son fotoğraf ve videolar"
          action={
            <Link href="/galeri" className="link">
              Tümü
            </Link>
          }
        >
          <MediaGrid items={latestMedia} />
        </Section>
      )}
    </>
  );
}

/** Yenen miktarın dolu daire sayısı (prototip `.meal`, dört daire). */
const MEAL_DOTS: Record<MealAmount, number> = { ALL: 4, MOST: 3, HALF: 2, LITTLE: 1, NONE: 0 };

/** Yemek satırı (prototip `daily`): öğün ve menü solda, yenen miktar dairelerle sağda. */
function MealRow({ label, menu, amount }: { label: string; menu?: string | null; amount?: MealAmount | null }) {
  if (!menu && !amount) return null;
  return (
    <div className="row between" style={{ padding: "6px 0", borderTop: "1.5px solid var(--line)", flexWrap: "nowrap" }}>
      <span style={{ flex: "1 1 150px" }}>
        <b style={{ fontFamily: "var(--fh)" }}>{label}</b>
        {menu && (
          <>
            <br />
            <small className="muted">{menu}</small>
          </>
        )}
      </span>
      {amount && (
        <span style={{ display: "grid", justifyItems: "end", gap: 2 }}>
          <span className="meal" aria-hidden>
            {[0, 1, 2, 3].map((i) => (
              <i key={i} className={i < MEAL_DOTS[amount] ? "f" : undefined} />
            ))}
          </span>
          <small className="muted">{mealLabel[amount]}</small>
        </span>
      )}
    </div>
  );
}

/** Bir günün rapor alanları (`.sb-kv` satırları); personel ekranları da kullanır. */
export function ReportFields({ fields, updatedBy }: { fields: DailyReportFields; updatedBy?: string | null }) {
  return (
    <dl>
      {fields.breakfast && <Detail label="Kahvaltı">{mealLabel[fields.breakfast]}</Detail>}
      {fields.lunch && <Detail label="Öğle yemeği">{mealLabel[fields.lunch]}</Detail>}
      {fields.snack && <Detail label="İkindi">{mealLabel[fields.snack]}</Detail>}
      {fields.napMinutes != null && <Detail label="Uyku">{fields.napMinutes} dakika</Detail>}
      {fields.mood && <Detail label="Ruh hâli">{moodLabel[fields.mood]}</Detail>}
      {fields.note && <p className="msg-prev mt-2">{fields.note}</p>}
      {updatedBy && <p className="note mt-2">Giren: {updatedBy}</p>}
    </dl>
  );
}

/** "Gelmeyecek mi?" kartı (prototip `absence`): dokununca alttan form açılır. */
function AbsenceCard({ participantId, defaultDate, alreadyReported }: { participantId: string; defaultDate: string; alreadyReported: boolean }) {
  const { today } = useSession();
  const queryClient = useQueryClient();
  const [open, setOpen] = useState(false);
  const [date, setDate] = useState(defaultDate < today ? today : defaultDate);
  const [reason, setReason] = useState("");
  const report = useMutation({
    mutationFn: () =>
      unwrap(api.POST("/api/participants/{participantId}/absence", { params: { path: { participantId } }, body: { date, reason: reason.trim() || null } })),
    onSuccess: () => {
      setReason("");
      setOpen(false);
      void queryClient.invalidateQueries({ queryKey: ["child-today", participantId] });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    report.mutate();
  };
  const style = { display: "flex", "--cx": moduleColor("cal"), gap: 12, flexWrap: "nowrap", textAlign: "left", width: "100%" } as CSSProperties;

  if (alreadyReported) {
    return (
      <div className="card tint row" style={style}>
        <Icon name="okay" size={38} />
        <span className="flex-1">
          <b style={{ fontFamily: "var(--fh)" }}>Gelmeyecek mi?</b>
          <br />
          <small>Bu gün için gelmeyeceğini bildirdiniz. Öğretmen bilgilendirildi.</small>
        </span>
      </div>
    );
  }
  return (
    <>
      <button type="button" className="card tint row" style={style} onClick={() => setOpen(true)}>
        <Icon name="cal" size={38} />
        <span className="flex-1">
          <b style={{ fontFamily: "var(--fh)" }}>Gelmeyecek mi?</b>
          <br />
          <small>Öğretmene önceden bildirin.</small>
        </span>
        <Icon name="chev" size={20} />
      </button>
      {report.isSuccess && <SuccessNotice>Bildiriminiz öğretmene iletildi.</SuccessNotice>}
      <Sheet open={open} onClose={() => setOpen(false)} title="Gelmeyecek mi?">
        <form onSubmit={submit} className="grid gap-3">
          <Field label="Gün">
            {(id) => <Input id={id} type="date" min={today} max={addDays(today, 30)} value={date} onChange={(e) => setDate(e.target.value)} required />}
          </Field>
          <Field label="Neden (isteğe bağlı)">{(id) => <Input id={id} value={reason} onChange={(e) => setReason(e.target.value)} maxLength={200} />}</Field>
          {report.isError && <ErrorNotice error={report.error} />}
          <Button type="submit" fill busy={report.isPending}>
            Gelmeyecek olarak bildir
          </Button>
        </form>
      </Sheet>
    </>
  );
}

/**
 * Günün bulut yolu: geliş, teslim ve servis kayıtları, uyku ve verilen ilaçlar saat sırasıyla (prototip `tlCloud`).
 * Bugün için son durak "şimdi" olarak zıplar.
 */
function DayPath({ day }: { day: ChildTodayDto }) {
  const { viewer, timeZone, today } = useSession();
  const steps: (Omit<CloudStop, "time"> & { at: string })[] = [];
  if (hasFeature(viewer, "ATTENDANCE") && day.attendance.checkInAt) {
    steps.push({ at: day.attendance.checkInAt, key: "arrival", icon: "att", title: "Kreşe geldi", sub: day.attendance.guardianNote ?? undefined });
  }
  if (hasFeature(viewer, "HANDOVER")) {
    for (const h of day.handovers) {
      const who = h.personName ? `${h.personName}${h.relation ? ` (${h.relation})` : ""}` : undefined;
      const sub = [who, `kaydeden ${h.recordedByName}`, h.note].filter(Boolean).join(" · ");
      steps.push({ at: h.at, key: h.id, icon: h.type === "PICKED_UP" ? "pick" : "bus", title: handoverLabel[h.type], sub });
    }
  }
  if (hasFeature(viewer, "SLEEP")) {
    for (const s of day.sleep ?? []) {
      steps.push({ at: s.startedAt, key: `sleep-${s.id}`, icon: "sleep", title: "Uyku", sub: s.minutes != null ? formatDuration(s.minutes) : (s.note ?? undefined) });
    }
  }
  if (hasFeature(viewer, "MEDICATION")) {
    for (const dose of day.medications) {
      if (dose.givenAt) {
        steps.push({ at: dose.givenAt, key: `med-${dose.medication.id}`, icon: "med", title: dose.medication.name, sub: dose.medication.dosage });
      }
    }
  }
  steps.sort((a, b) => a.at.localeCompare(b.at));
  if (steps.length === 0) return <Empty>Bu gün için henüz kayıt yok.</Empty>;
  const stops = steps.map((s) => ({ ...s, time: formatTime(s.at, timeZone) }));
  return <CloudPath stops={stops} nowIndex={day.date === today ? stops.length - 1 : undefined} />;
}
