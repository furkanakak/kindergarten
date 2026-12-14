"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState, type ReactNode } from "react";
import type { AttendanceEntryDto, AttendanceMark, AttendanceStatus } from "@/api/schema";
import { DayPicker, GroupSelect, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { formatDate, formatTime } from "@/lib/format";
import { attendanceLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, Loading, SuccessNotice } from "@/components/ui/feedback";
import { moduleColor } from "@/components/ui/icon";
import { Badge, PageHeader } from "@/components/ui/layout";
import { Avatar } from "@/components/ui/remote-image";

/** Öğretmenin işaretleyebildiği durumlar. "Veli bildirdi" velinin, "işaretlenmedi" başlangıç durumudur. */
const MARKABLE: AttendanceStatus[] = ["PRESENT", "ABSENT"];
/** `.st` bölümlerinin renkleri: s0 yeşil, s1 kırmızı, s2 sarı (velinin bildirdiği). */
const SEGMENT: Partial<Record<AttendanceStatus, string>> = { PRESENT: "s0", ABSENT: "s1", REPORTED_ABSENT: "s2" };

type Counts = Record<AttendanceStatus, number>;

export function AttendanceScreen() {
  const { today } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  const [date, setDate] = useState(today);

  const header = (counts?: Counts) => (
    <PageHeader
      title="Yoklama"
      color={moduleColor("att")}
      description={group ? `${group.name} · ${formatDate(date, { day: "numeric", month: "long" })}` : undefined}
      extra={
        <div className="grid gap-3">
          <GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />
          <DayPicker value={date} onChange={setDate} />
          {counts && (
            <div className="row" style={{ gap: 8 }}>
              <Badge tone="success">Geldi {counts.PRESENT}</Badge>
              <Badge tone="danger">Gelmedi {counts.ABSENT}</Badge>
              <Badge tone="warning">İzinli {counts.REPORTED_ABSENT}</Badge>
              <Badge>Bekleyen {counts.UNKNOWN}</Badge>
            </div>
          )}
        </div>
      }
    />
  );

  return group ? (
    <AttendanceSheet key={`${group.id}:${date}`} groupId={group.id} date={date} header={header} />
  ) : (
    <>
      {header()}
      <Empty>Size atanmış sınıf yok.</Empty>
    </>
  );
}

/** Yoklama listesi (prototip `att`): her çocuk bir kart, sağda Geldi / Gelmedi / İzinli bölümlü seçici, altta yüzen kaydet. */
function AttendanceSheet({ groupId, date, header }: { groupId: string; date: string; header: (counts?: Counts) => ReactNode }) {
  const { viewer, timeZone } = useSession();
  const queryClient = useQueryClient();
  const query = useQuery({
    queryKey: ["attendance", groupId, date],
    queryFn: () => unwrap(api.GET("/api/groups/{groupId}/attendance", { params: { path: { groupId }, query: { date } } })),
  });
  const editable = can(viewer, "PUT /api/groups/{groupId}/attendance");
  const openChild = can(viewer, "GET /api/participants/{participantId}");
  const [changes, setChanges] = useState<Record<string, AttendanceStatus>>({});

  const save = useMutation({
    mutationFn: (marks: AttendanceMark[]) => unwrap(api.PUT("/api/groups/{groupId}/attendance", { params: { path: { groupId } }, body: { date, marks } })),
    onSuccess: (saved) => {
      queryClient.setQueryData(["attendance", groupId, date], saved);
      setChanges({});
    },
  });

  if (query.isPending) return <>{header()}<Loading /></>;
  if (query.isError)
    return (
      <>
        {header()}
        <ErrorNotice error={query.error} onRetry={() => query.refetch()} />
      </>
    );

  const entries = query.data;
  const statusOf = (e: AttendanceEntryDto) => changes[e.participantId] ?? e.status;
  const mark = (participantId: string, status: AttendanceStatus) => setChanges((c) => ({ ...c, [participantId]: status }));
  const markRemainingPresent = () =>
    setChanges((c) => {
      const next = { ...c };
      for (const e of entries) if (statusOf(e) === "UNKNOWN") next[e.participantId] = "PRESENT";
      return next;
    });

  const counts = entries.reduce<Counts>((acc, e) => ({ ...acc, [statusOf(e)]: acc[statusOf(e)] + 1 }), { PRESENT: 0, ABSENT: 0, REPORTED_ABSENT: 0, UNKNOWN: 0 });
  const pending = Object.entries(changes).map(([participantId, status]) => ({ participantId, status }));

  if (entries.length === 0)
    return (
      <>
        {header()}
        <Empty>Bu sınıfta kayıtlı çocuk yok.</Empty>
      </>
    );

  return (
    <>
      {header(counts)}
      {editable && (
        <div className="btns">
          <Button variant="secondary" icon="check" onClick={markRemainingPresent} disabled={counts.UNKNOWN === 0}>
            Kalanları “geldi” yap
          </Button>
        </div>
      )}
      {save.isError && <ErrorNotice error={save.error} />}
      {save.isSuccess && pending.length === 0 && <SuccessNotice>Yoklama kaydedildi.</SuccessNotice>}
      <ul className="list">
        {entries.map((e) => {
          const status = statusOf(e);
          const sub =
            [e.checkInAt && `Giriş ${formatTime(e.checkInAt, timeZone)}`, e.guardianNote && `Veli notu: ${e.guardianNote}`].filter(Boolean).join(" · ") ||
            attendanceLabel[status];
          const who = (
            <>
              <Avatar name={e.participantName} />
              <span>
                <b>{e.participantName}</b>
                <small>{sub}</small>
              </span>
            </>
          );
          return (
            <li key={e.participantId} className="card kid">
              {openChild ? (
                <Link href={`/cocuklar/${e.participantId}`} className="kid-m" style={{ color: "inherit", textDecoration: "none" }}>
                  {who}
                </Link>
              ) : (
                <div className="kid-m">{who}</div>
              )}
              {editable ? (
                <div className="st" role="group" aria-label={`${e.participantName} yoklama`}>
                  {MARKABLE.map((option) => (
                    <button
                      key={option}
                      type="button"
                      className={`${SEGMENT[option]}${status === option ? " on" : ""}`}
                      aria-pressed={status === option}
                      onClick={() => mark(e.participantId, option)}
                    >
                      {attendanceLabel[option]}
                    </button>
                  ))}
                  {status === "REPORTED_ABSENT" && (
                    <button type="button" className="s2 on" disabled title={attendanceLabel.REPORTED_ABSENT}>
                      İzinli
                    </button>
                  )}
                </div>
              ) : (
                <Badge tone={status === "PRESENT" ? "success" : status === "UNKNOWN" ? "neutral" : "warning"}>{attendanceLabel[status]}</Badge>
              )}
            </li>
          );
        })}
      </ul>
      {editable && (pending.length > 0 || save.isPending) && (
        <div className="sticky bottom-[86px] z-10 pr-[62px] min-[900px]:bottom-4 min-[900px]:pr-0">
          <Button fill icon="check" busy={save.isPending} disabled={pending.length === 0} onClick={() => save.mutate(pending)}>
            Yoklamayı kaydet{pending.length > 0 && ` (${pending.length})`}
          </Button>
        </div>
      )}
    </>
  );
}
