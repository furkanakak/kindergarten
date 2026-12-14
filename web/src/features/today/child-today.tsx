"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState, type FormEvent } from "react";
import type { AttendanceStatus, ChildTodayDto, DailyReportFields } from "@/api/schema";
import { DayPicker } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { can, hasFeature } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { addDays, formatDate, formatTime, fullName } from "@/lib/format";
import { attendanceLabel, handoverLabel, mealLabel, moodLabel } from "@/lib/labels";
import { MediaGrid } from "@/features/media/media-grid";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Avatar } from "@/components/ui/remote-image";
import { Badge, Card, Detail } from "@/components/ui/layout";

const attendanceTone: Record<AttendanceStatus, "success" | "danger" | "warning" | "neutral"> = {
  PRESENT: "success",
  ABSENT: "danger",
  REPORTED_ABSENT: "warning",
  UNKNOWN: "neutral",
};

/**
 * Velinin ana ekranı: çocuğun günü tek bakışta. Kurumda kapalı modüllerin alanları sunucudan boş gelir;
 * kartları da modüle göre gösteririz.
 */
export function ChildToday({ participantId }: { participantId: string }) {
  const { today } = useSession();
  const [date, setDate] = useState(today);
  const query = useQuery({
    queryKey: ["child-today", participantId, date],
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}/today", { params: { path: { participantId }, query: { date } } })),
  });

  return (
    <div className="space-y-4">
      <DayPicker value={date} onChange={setDate} />
      <QueryView query={query}>{(day) => <DayView day={day} />}</QueryView>
    </div>
  );
}

function DayView({ day }: { day: ChildTodayDto }) {
  const { viewer, timeZone } = useSession();
  const { participant, attendance, report, menu, medications, handovers, latestMedia } = day;

  return (
    <div className="grid gap-4 lg:grid-cols-2">
      <Card className="lg:col-span-2">
        <div className="flex flex-wrap items-center gap-4">
          <Avatar name={fullName(participant)} photoUrl={participant.photoUrl} size="lg" />
          <div className="flex-1">
            <h2 className="text-lg font-semibold">{fullName(participant)}</h2>
            <p className="text-sm text-stone-600">{formatDate(day.date)}</p>
          </div>
          {hasFeature(viewer, "ATTENDANCE") && (
            <div className="text-right">
              <Badge tone={attendanceTone[attendance.status]}>{attendanceLabel[attendance.status]}</Badge>
              {attendance.checkInAt && <p className="mt-1 text-xs text-stone-500">Giriş {formatTime(attendance.checkInAt, timeZone)}</p>}
              {attendance.guardianNote && <p className="mt-1 text-xs text-stone-500">Notunuz: {attendance.guardianNote}</p>}
            </div>
          )}
        </div>
        {participant.allergies && (
          <p className="mt-3 rounded-lg bg-amber-50 p-2 text-sm text-amber-900">Alerji: {participant.allergies}</p>
        )}
      </Card>

      {can(viewer, "POST /api/participants/{participantId}/absence") && attendance.status !== "PRESENT" && (
        <AbsenceCard participantId={participant.id} defaultDate={day.date} alreadyReported={attendance.status === "REPORTED_ABSENT"} />
      )}

      {hasFeature(viewer, "DAILY_REPORT") && (
        <Card title="Günlük rapor">
          {report ? <ReportFields fields={report.fields} updatedBy={report.updatedBy} /> : <Empty>Öğretmen bu gün için henüz rapor girmedi.</Empty>}
        </Card>
      )}

      {hasFeature(viewer, "MENU") && (
        <Card title="Yemek" actions={<Link href="/yemek-listesi" className="text-sm text-brand">Aylık liste</Link>}>
          {menu ? (
            <dl>
              <Detail label="Kahvaltı">{menu.breakfast}</Detail>
              <Detail label="Öğle">{menu.lunch}</Detail>
              <Detail label="İkindi">{menu.snack}</Detail>
            </dl>
          ) : (
            <Empty>Bu gün için yemek listesi girilmemiş.</Empty>
          )}
        </Card>
      )}

      {hasFeature(viewer, "MEDICATION") && medications.length > 0 && (
        <Card title="İlaçlar" actions={<Link href="/ilaclar" className="text-sm text-brand">Talimatlar</Link>}>
          <ul className="divide-y divide-stone-100">
            {medications.map((dose) => (
              <li key={dose.medication.id} className="flex items-center justify-between gap-3 py-2 text-sm">
                <span>
                  <strong>{dose.medication.name}</strong> · {dose.medication.dosage} · {dose.medication.timeOfDay}
                </span>
                {dose.givenAt ? (
                  <Badge tone="success">
                    Verildi {formatTime(dose.givenAt, timeZone)}
                    {dose.givenByName && ` · ${dose.givenByName}`}
                  </Badge>
                ) : (
                  <Badge tone="warning">Bekliyor</Badge>
                )}
              </li>
            ))}
          </ul>
        </Card>
      )}

      {hasFeature(viewer, "HANDOVER") && (
        <Card title="Teslim ve servis">
          {handovers.length === 0 ? (
            <Empty>Bu gün için teslim kaydı yok.</Empty>
          ) : (
            <ol className="space-y-2">
              {handovers.map((h) => (
                <li key={h.id} className="flex gap-3 text-sm">
                  <span className="w-12 shrink-0 font-mono text-stone-500">{formatTime(h.at, timeZone)}</span>
                  <span>
                    <strong>{handoverLabel[h.type]}</strong>
                    {h.personName && ` · ${h.personName}${h.relation ? ` (${h.relation})` : ""}`}
                    <span className="text-stone-500"> · kaydeden {h.recordedByName}</span>
                    {h.note && <span className="block text-stone-600">{h.note}</span>}
                  </span>
                </li>
              ))}
            </ol>
          )}
        </Card>
      )}

      {hasFeature(viewer, "MEDIA") && latestMedia.length > 0 && (
        <Card title="Son fotoğraf ve videolar" className="lg:col-span-2" actions={<Link href="/galeri" className="text-sm text-brand">Tümü</Link>}>
          <MediaGrid items={latestMedia} />
        </Card>
      )}
    </div>
  );
}

export function ReportFields({ fields, updatedBy }: { fields: DailyReportFields; updatedBy?: string | null }) {
  return (
    <dl>
      {fields.breakfast && <Detail label="Kahvaltı">{mealLabel[fields.breakfast]}</Detail>}
      {fields.lunch && <Detail label="Öğle yemeği">{mealLabel[fields.lunch]}</Detail>}
      {fields.snack && <Detail label="İkindi">{mealLabel[fields.snack]}</Detail>}
      {fields.napMinutes != null && <Detail label="Uyku">{fields.napMinutes} dakika</Detail>}
      {fields.mood && <Detail label="Ruh hâli">{moodLabel[fields.mood]}</Detail>}
      {fields.note && <p className="mt-2 rounded-lg bg-stone-50 p-2 text-sm">{fields.note}</p>}
      {updatedBy && <p className="mt-2 text-xs text-stone-500">Giren: {updatedBy}</p>}
    </dl>
  );
}

function AbsenceCard({ participantId, defaultDate, alreadyReported }: { participantId: string; defaultDate: string; alreadyReported: boolean }) {
  const { today } = useSession();
  const queryClient = useQueryClient();
  const [date, setDate] = useState(defaultDate < today ? today : defaultDate);
  const [reason, setReason] = useState("");
  const report = useMutation({
    mutationFn: () =>
      unwrap(api.POST("/api/participants/{participantId}/absence", { params: { path: { participantId } }, body: { date, reason: reason.trim() || null } })),
    onSuccess: () => {
      setReason("");
      void queryClient.invalidateQueries({ queryKey: ["child-today", participantId] });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    report.mutate();
  };

  return (
    <Card title="Gelmeyecek mi?">
      {alreadyReported ? (
        <p className="text-sm text-stone-600">Bu gün için gelmeyeceğini bildirdiniz. Öğretmen bilgilendirildi.</p>
      ) : (
        <form onSubmit={submit} className="space-y-3">
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Gün">
              {(id) => <Input id={id} type="date" min={today} max={addDays(today, 30)} value={date} onChange={(e) => setDate(e.target.value)} required />}
            </Field>
            <Field label="Neden (isteğe bağlı)">{(id) => <Input id={id} value={reason} onChange={(e) => setReason(e.target.value)} maxLength={200} />}</Field>
          </div>
          {report.isError && <ErrorNotice error={report.error} />}
          {report.isSuccess && <SuccessNotice>Bildiriminiz öğretmene iletildi.</SuccessNotice>}
          <Button type="submit" busy={report.isPending}>
            Gelmeyecek olarak bildir
          </Button>
        </form>
      )}
    </Card>
  );
}
