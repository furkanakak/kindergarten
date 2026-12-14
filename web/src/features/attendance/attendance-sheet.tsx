"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import type { AttendanceEntryDto, AttendanceMark, AttendanceStatus } from "@/api/schema";
import { DayPicker, GroupSelect, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { formatTime } from "@/lib/format";
import { attendanceLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Badge, Card, PageHeader } from "@/components/ui/layout";

/** Öğretmenin işaretleyebildiği durumlar. "Veli bildirdi" velinin, "işaretlenmedi" başlangıç durumudur. */
const MARKABLE: AttendanceStatus[] = ["PRESENT", "ABSENT"];

export function AttendanceScreen() {
  const { today } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  const [date, setDate] = useState(today);

  return (
    <>
      <PageHeader
        title="Yoklama"
        actions={
          <>
            <GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />
            <DayPicker value={date} onChange={setDate} />
          </>
        }
      />
      {group ? <AttendanceSheet key={`${group.id}:${date}`} groupId={group.id} date={date} /> : <Empty>Size atanmış sınıf yok.</Empty>}
    </>
  );
}

function AttendanceSheet({ groupId, date }: { groupId: string; date: string }) {
  const query = useQuery({
    queryKey: ["attendance", groupId, date],
    queryFn: () => unwrap(api.GET("/api/groups/{groupId}/attendance", { params: { path: { groupId }, query: { date } } })),
  });
  return <QueryView query={query}>{(entries) => <AttendanceForm groupId={groupId} date={date} entries={entries} />}</QueryView>;
}

function AttendanceForm({ groupId, date, entries }: { groupId: string; date: string; entries: AttendanceEntryDto[] }) {
  const { viewer, timeZone } = useSession();
  const queryClient = useQueryClient();
  const editable = can(viewer, "PUT /api/groups/{groupId}/attendance");
  const [changes, setChanges] = useState<Record<string, AttendanceStatus>>({});

  const save = useMutation({
    mutationFn: (marks: AttendanceMark[]) => unwrap(api.PUT("/api/groups/{groupId}/attendance", { params: { path: { groupId } }, body: { date, marks } })),
    onSuccess: (saved) => {
      queryClient.setQueryData(["attendance", groupId, date], saved);
      setChanges({});
    },
  });

  const statusOf = (e: AttendanceEntryDto) => changes[e.participantId] ?? e.status;
  const mark = (participantId: string, status: AttendanceStatus) => setChanges((c) => ({ ...c, [participantId]: status }));
  const markRemainingPresent = () =>
    setChanges((c) => {
      const next = { ...c };
      for (const e of entries) if (statusOf(e) === "UNKNOWN") next[e.participantId] = "PRESENT";
      return next;
    });

  const counts = entries.reduce<Record<AttendanceStatus, number>>(
    (acc, e) => ({ ...acc, [statusOf(e)]: acc[statusOf(e)] + 1 }),
    { PRESENT: 0, ABSENT: 0, REPORTED_ABSENT: 0, UNKNOWN: 0 },
  );
  const pending = Object.entries(changes).map(([participantId, status]) => ({ participantId, status }));

  if (entries.length === 0) return <Empty>Bu sınıfta kayıtlı çocuk yok.</Empty>;

  return (
    <Card
      title={`${counts.PRESENT} geldi · ${counts.ABSENT + counts.REPORTED_ABSENT} gelmedi · ${counts.UNKNOWN} işaretlenmedi`}
      actions={
        editable && (
          <div className="flex gap-2">
            <Button variant="secondary" size="sm" onClick={markRemainingPresent} disabled={counts.UNKNOWN === 0}>
              Kalanları “geldi” yap
            </Button>
            <Button size="sm" busy={save.isPending} disabled={pending.length === 0} onClick={() => save.mutate(pending)}>
              Kaydet{pending.length > 0 && ` (${pending.length})`}
            </Button>
          </div>
        )
      }
    >
      {save.isError && <ErrorNotice error={save.error} />}
      {save.isSuccess && pending.length === 0 && <SuccessNotice>Yoklama kaydedildi.</SuccessNotice>}
      <ul className="divide-y divide-stone-100">
        {entries.map((e) => {
          const status = statusOf(e);
          return (
            <li key={e.participantId} className="flex flex-wrap items-center justify-between gap-3 py-2">
              <div className="min-w-0">
                <p className="font-medium">{e.participantName}</p>
                <p className="text-xs text-stone-500">
                  {[e.checkInAt && `Giriş ${formatTime(e.checkInAt, timeZone)}`, e.guardianNote && `Veli notu: ${e.guardianNote}`].filter(Boolean).join(" · ")}
                </p>
              </div>
              {editable ? (
                <div className="flex gap-1" role="group" aria-label={`${e.participantName} yoklama`}>
                  {status === "REPORTED_ABSENT" && <Badge tone="warning">{attendanceLabel.REPORTED_ABSENT}</Badge>}
                  {MARKABLE.map((option) => (
                    <Button
                      key={option}
                      size="sm"
                      variant={status === option ? (option === "PRESENT" ? "primary" : "danger") : "secondary"}
                      aria-pressed={status === option}
                      onClick={() => mark(e.participantId, option)}
                    >
                      {attendanceLabel[option]}
                    </Button>
                  ))}
                </div>
              ) : (
                <Badge tone={status === "PRESENT" ? "success" : status === "UNKNOWN" ? "neutral" : "warning"}>{attendanceLabel[status]}</Badge>
              )}
            </li>
          );
        })}
      </ul>
    </Card>
  );
}
