"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type CSSProperties, type FormEvent, type ReactNode } from "react";
import type { HandoverDto, HandoverType, ParticipantDto, PickupPersonDto } from "@/api/schema";
import { DayPicker, GroupSelect, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { useGroupParticipants } from "@/features/children/queries";
import { can } from "@/lib/access";
import { groupBy } from "@/lib/collections";
import { api, unwrap } from "@/lib/api/client";
import { formatDate, formatTime, fullName } from "@/lib/format";
import { handoverLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, Loading } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, PageHeader } from "@/components/ui/layout";
import { Avatar } from "@/components/ui/remote-image";
import { Sheet } from "@/components/ui/sheet";

/**
 * Teslim zinciri: çocuğun okula ulaşması ve veliye (ya da servise) teslimi. Her kayıt veliye bildirim olarak gider.
 * Kayıt anı sunucunun saatidir; bu yüzden yalnızca bugün için kayıt eklenir, geçmiş günler okunur.
 */
export function HandoverScreen() {
  const { today } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  const [date, setDate] = useState(today);
  const header = (counts?: Counts) => (
    <PageHeader
      title="Teslim ve servis"
      color={moduleColor("bus")}
      description={group ? `${group.name} · ${formatDate(date, { day: "numeric", month: "long" })}` : undefined}
      extra={
        <div className="grid gap-3">
          <GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />
          <DayPicker value={date} onChange={setDate} />
          {counts && (
            <div className="row" style={{ gap: 8 }}>
              <Badge tone="success">{counts.picked} teslim edildi</Badge>
              <Badge tone="warning">{counts.arrived} okulda</Badge>
              <Badge>{counts.none} kayıt yok</Badge>
            </div>
          )}
        </div>
      }
    />
  );
  return group ? (
    <GroupHandovers key={`${group.id}:${date}`} groupId={group.id} date={date} header={header} />
  ) : (
    <>
      {header()}
      <Empty>Size atanmış sınıf yok.</Empty>
    </>
  );
}

type Counts = { picked: number; arrived: number; none: number };

function GroupHandovers({ groupId, date, header }: { groupId: string; date: string; header: (counts?: Counts) => ReactNode }) {
  const { viewer, today } = useSession();
  const participants = useGroupParticipants(groupId);
  const handovers = useQuery({
    queryKey: ["handovers", groupId, date],
    queryFn: () => unwrap(api.GET("/api/groups/{groupId}/handovers", { params: { path: { groupId }, query: { date } } })),
  });

  if (participants.isError || handovers.isError)
    return (
      <>
        {header()}
        {participants.isError ? (
          <ErrorNotice error={participants.error} onRetry={() => participants.refetch()} />
        ) : (
          <ErrorNotice error={handovers.error} onRetry={() => handovers.refetch()} />
        )}
      </>
    );
  if (participants.isPending || handovers.isPending)
    return (
      <>
        {header()}
        <Loading />
      </>
    );

  const byChild = groupBy(handovers.data, (h) => h.participantId);
  const canRecord = date === today && can(viewer, "POST /api/participants/{participantId}/handovers");
  const counts: Counts = { picked: 0, arrived: 0, none: 0 };
  for (const p of participants.data) {
    const last = byChild.get(p.id)?.at(-1);
    counts[!last ? "none" : last.type === "PICKED_UP" ? "picked" : "arrived"]++;
  }

  if (participants.data.length === 0)
    return (
      <>
        {header()}
        <Empty>Bu sınıfta kayıtlı çocuk yok.</Empty>
      </>
    );
  return (
    <>
      {header(counts)}
      <ul className="list lg:grid-cols-2">
        {participants.data.map((p) => (
          <ChildHandovers key={p.id} child={p} records={byChild.get(p.id) ?? []} groupId={groupId} date={date} canRecord={canRecord} />
        ))}
      </ul>
    </>
  );
}

const typeIcon = { ARRIVED: "bus", PICKED_UP: "pick" } as const satisfies Record<HandoverType, string>;

/** Çocuğun teslim kartı (prototip `busT`): fotoğraf, ad, son durum; altında günün kayıtları zaman çizelgesi olarak. */
function ChildHandovers({ child, records, groupId, date, canRecord }: { child: ParticipantDto; records: HandoverDto[]; groupId: string; date: string; canRecord: boolean }) {
  const { timeZone } = useSession();
  const [recording, setRecording] = useState<HandoverType | null>(null);
  const last = records.at(-1);

  return (
    <li className="card">
      <div className="row" style={{ gap: 12, flexWrap: "nowrap" }}>
        <Avatar name={fullName(child)} photoUrl={child.photoUrl} />
        <b className="min-w-0 flex-1" style={{ fontFamily: "var(--fh)", fontSize: 16 }}>
          {fullName(child)}
        </b>
        {last ? <Badge tone={last.type === "PICKED_UP" ? "neutral" : "success"}>{handoverLabel[last.type]}</Badge> : <Badge>Kayıt yok</Badge>}
      </div>
      {records.length > 0 && (
        <ol className="tl" style={{ listStyle: "none", padding: 0, margin: 0 }}>
          {records.map((h) => (
            <li key={h.id} className="tl-i" style={{ "--cx": moduleColor(typeIcon[h.type]) } as CSSProperties}>
              <span className="tl-t">{formatTime(h.at, timeZone)}</span>
              <span className="tl-d">
                <Icon name={typeIcon[h.type]} size={18} />
              </span>
              <span className="tl-c">
                <b>
                  {handoverLabel[h.type]}
                  {h.personName && ` · ${h.personName}${h.relation ? ` (${h.relation})` : ""}`}
                </b>
                <small>
                  {h.recordedByName}
                  {h.note && ` · ${h.note}`}
                </small>
              </span>
            </li>
          ))}
        </ol>
      )}
      {canRecord && (
        <div className="btns">
          <Button size="sm" variant="secondary" icon="bus" onClick={() => setRecording("ARRIVED")}>
            {handoverLabel.ARRIVED}
          </Button>
          <Button size="sm" variant="secondary" icon="pick" onClick={() => setRecording("PICKED_UP")}>
            {handoverLabel.PICKED_UP}
          </Button>
        </div>
      )}
      {canRecord && (
        <Sheet open={!!recording} onClose={() => setRecording(null)} title={recording ? `${handoverLabel[recording]} · ${fullName(child)}` : undefined}>
          {recording && <HandoverForm participantId={child.id} type={recording} groupId={groupId} date={date} onDone={() => setRecording(null)} />}
        </Sheet>
      )}
    </li>
  );
}

const RELATIONS = ["Anne", "Baba", "Büyükanne", "Büyükbaba", "Servis"];

/**
 * Teslim kaydı. Teslimde kim aldığı seçilir: çocuğun velileri ve yetkili kişileri listeden (kayıt doğrulanmış sayılır)
 * ya da yakınlık (Anne, Baba …). Seçim yapılınca hemen kaydedilebilir; ad alanı her zaman görünür ama isteğe bağlıdır.
 * Sunucu listeden kişi, ad ya da yakınlıktan en az birini ister.
 */
function HandoverForm({ participantId, type, groupId, date, onDone }: { participantId: string; type: HandoverType; groupId: string; date: string; onDone: () => void }) {
  const queryClient = useQueryClient();
  const isPickup = type === "PICKED_UP";
  const people = useQuery({
    queryKey: ["pickup-people", participantId],
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}/pickup-people", { params: { path: { participantId } } })),
    enabled: isPickup,
  });
  const [chosen, setChosen] = useState<PickupPersonDto | null>(null);
  const [personName, setPersonName] = useState("");
  const [relation, setRelation] = useState("");
  const [note, setNote] = useState("");
  const record = useMutation({
    mutationFn: () =>
      unwrap(
        api.POST("/api/participants/{participantId}/handovers", {
          params: { path: { participantId } },
          body: chosen
            ? { type, pickupPersonId: chosen.id, note: note.trim() || null }
            : { type, personName: personName.trim() || null, relation: relation.trim() || null, note: note.trim() || null },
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
  const ready = !isPickup || !!chosen || !!personName.trim() || !!relation.trim();

  return (
    <form onSubmit={submit} className="grid gap-3">
      {isPickup && (
        <fieldset className="grid gap-2">
          <legend className="lbl mb-2">Kim aldı?</legend>
          <div className="chips" role="radiogroup" aria-label="Teslim alan" style={{ flexWrap: "wrap" }}>
            {(people.data ?? []).map((p) => (
              <button
                key={p.id}
                type="button"
                role="radio"
                className={`chip${chosen?.id === p.id ? " on" : ""}`}
                aria-checked={chosen?.id === p.id}
                onClick={() => {
                  setChosen(p);
                  setPersonName(p.name);
                  setRelation(p.relation);
                }}
              >
                {p.name} · {p.relation}
              </button>
            ))}
            {RELATIONS.map((r) => (
              <button
                key={r}
                type="button"
                role="radio"
                className={`chip${!chosen && relation === r ? " on" : ""}`}
                aria-checked={!chosen && relation === r}
                onClick={() => {
                  setChosen(null);
                  setRelation(r);
                }}
              >
                {r}
              </button>
            ))}
          </div>
          <p className="note">Listeden birini ya da yakınlığı seçin; ad isteğe bağlı.</p>
        </fieldset>
      )}
      <div className="grid2">
        <Field label={isPickup ? "Teslim alanın adı (isteğe bağlı)" : "Getiren"}>
          {(id) => (
            <Input
              id={id}
              value={personName}
              onChange={(e) => {
                setPersonName(e.target.value);
                // Listeden seçilen kişinin adı değiştirilirse artık o kişi değildir.
                if (chosen && e.target.value !== chosen.name) setChosen(null);
              }}
            />
          )}
        </Field>
        <Field label="Yakınlık">
          {(id) => (
            <Input
              id={id}
              placeholder="ör. servis"
              value={relation}
              onChange={(e) => {
                setRelation(e.target.value);
                if (chosen) setChosen(null);
              }}
            />
          )}
        </Field>
      </div>
      <Field label="Not">{(id) => <Input id={id} value={note} onChange={(e) => setNote(e.target.value)} />}</Field>
      {record.isError && <ErrorNotice error={record.error} />}
      <div className="btns">
        <Button type="submit" icon="check" busy={record.isPending} disabled={!ready}>
          Kaydet
        </Button>
        <Button variant="ghost" onClick={onDone}>
          Vazgeç
        </Button>
      </div>
    </form>
  );
}
