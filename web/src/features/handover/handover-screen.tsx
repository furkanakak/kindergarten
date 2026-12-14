"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { HandoverDto, HandoverType, ParticipantDto } from "@/api/schema";
import { DayPicker, GroupSelect, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { useGroupParticipants } from "@/features/children/queries";
import { can } from "@/lib/access";
import { groupBy } from "@/lib/collections";
import { api, unwrap } from "@/lib/api/client";
import { formatTime, fullName } from "@/lib/format";
import { handoverLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, Loading } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Badge, Card, PageHeader } from "@/components/ui/layout";

/**
 * Teslim zinciri: çocuğun okula ulaşması ve veliye (ya da servise) teslimi. Her kayıt veliye bildirim olarak gider.
 * Kayıt anı sunucunun saatidir; bu yüzden yalnızca bugün için kayıt eklenir, geçmiş günler okunur.
 */
export function HandoverScreen() {
  const { today } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  const [date, setDate] = useState(today);
  return (
    <>
      <PageHeader
        title="Teslim ve servis"
        actions={
          <>
            <GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />
            <DayPicker value={date} onChange={setDate} />
          </>
        }
      />
      {group ? <GroupHandovers key={`${group.id}:${date}`} groupId={group.id} date={date} /> : <Empty>Size atanmış sınıf yok.</Empty>}
    </>
  );
}

function GroupHandovers({ groupId, date }: { groupId: string; date: string }) {
  const { viewer, today } = useSession();
  const participants = useGroupParticipants(groupId);
  const handovers = useQuery({
    queryKey: ["handovers", groupId, date],
    queryFn: () => unwrap(api.GET("/api/groups/{groupId}/handovers", { params: { path: { groupId }, query: { date } } })),
  });

  if (participants.isPending || handovers.isPending) return <Loading />;
  if (participants.isError) return <ErrorNotice error={participants.error} onRetry={() => participants.refetch()} />;
  if (handovers.isError) return <ErrorNotice error={handovers.error} onRetry={() => handovers.refetch()} />;

  const byChild = groupBy(handovers.data, (h) => h.participantId);
  const canRecord = date === today && can(viewer, "POST /api/participants/{participantId}/handovers");

  if (participants.data.length === 0) return <Empty>Bu sınıfta kayıtlı çocuk yok.</Empty>;
  return (
    <ul className="grid gap-3 lg:grid-cols-2">
      {participants.data.map((p) => (
        <ChildHandovers key={p.id} child={p} records={byChild.get(p.id) ?? []} groupId={groupId} date={date} canRecord={canRecord} />
      ))}
    </ul>
  );
}

function ChildHandovers({ child, records, groupId, date, canRecord }: { child: ParticipantDto; records: HandoverDto[]; groupId: string; date: string; canRecord: boolean }) {
  const { timeZone } = useSession();
  const [recording, setRecording] = useState<HandoverType | null>(null);
  const last = records.at(-1);

  return (
    <li>
      <Card
        title={fullName(child)}
        actions={last ? <Badge tone={last.type === "PICKED_UP" ? "neutral" : "success"}>{handoverLabel[last.type]}</Badge> : <Badge>Kayıt yok</Badge>}
      >
        {records.length > 0 && (
          <ol className="mb-3 space-y-1 text-sm">
            {records.map((h) => (
              <li key={h.id}>
                <span className="font-mono text-stone-500">{formatTime(h.at, timeZone)}</span> {handoverLabel[h.type]}
                {h.personName && ` · ${h.personName}${h.relation ? ` (${h.relation})` : ""}`}
                <span className="text-stone-500"> · {h.recordedByName}</span>
                {h.note && <span className="block text-stone-600">{h.note}</span>}
              </li>
            ))}
          </ol>
        )}
        {canRecord &&
          (recording ? (
            <HandoverForm participantId={child.id} type={recording} groupId={groupId} date={date} onDone={() => setRecording(null)} />
          ) : (
            <div className="flex gap-2">
              <Button size="sm" variant="secondary" onClick={() => setRecording("ARRIVED")}>
                {handoverLabel.ARRIVED}
              </Button>
              <Button size="sm" variant="secondary" onClick={() => setRecording("PICKED_UP")}>
                {handoverLabel.PICKED_UP}
              </Button>
            </div>
          ))}
      </Card>
    </li>
  );
}

function HandoverForm({ participantId, type, groupId, date, onDone }: { participantId: string; type: HandoverType; groupId: string; date: string; onDone: () => void }) {
  const queryClient = useQueryClient();
  const [personName, setPersonName] = useState("");
  const [relation, setRelation] = useState("");
  const [note, setNote] = useState("");
  const record = useMutation({
    mutationFn: () =>
      unwrap(
        api.POST("/api/participants/{participantId}/handovers", {
          params: { path: { participantId } },
          body: { type, personName: personName.trim() || null, relation: relation.trim() || null, note: note.trim() || null },
        }),
      ),
    onSuccess: (saved) => {
      queryClient.setQueryData<HandoverDto[]>(["handovers", groupId, date], (list) => [...(list ?? []), saved]);
      onDone();
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    record.mutate();
  };
  const isPickup = type === "PICKED_UP";

  return (
    <form onSubmit={submit} className="space-y-3 rounded-lg bg-stone-50 p-3">
      <p className="text-sm font-medium">{handoverLabel[type]}</p>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label={isPickup ? "Teslim alan" : "Getiren"}>
          {(id) => <Input id={id} value={personName} required={isPickup} onChange={(e) => setPersonName(e.target.value)} />}
        </Field>
        <Field label="Yakınlık">{(id) => <Input id={id} placeholder="ör. Anne, servis" value={relation} onChange={(e) => setRelation(e.target.value)} />}</Field>
      </div>
      <Field label="Not">{(id) => <Input id={id} value={note} onChange={(e) => setNote(e.target.value)} />}</Field>
      {record.isError && <ErrorNotice error={record.error} />}
      <div className="flex gap-2">
        <Button type="submit" size="sm" busy={record.isPending}>
          Kaydet
        </Button>
        <Button size="sm" variant="ghost" onClick={onDone}>
          Vazgeç
        </Button>
      </div>
    </form>
  );
}
