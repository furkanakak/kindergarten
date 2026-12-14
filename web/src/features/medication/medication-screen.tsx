"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type CSSProperties } from "react";
import { useOwnAddAction } from "@/components/app/add-action";
import type { MedicationDoseDto, MedicationDto } from "@/api/schema";
import { ChildTabs, DayPicker, GroupSelect, useSelectedChild, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { can, isGuardian } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { formatDate, formatTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, PageHeader, Section } from "@/components/ui/layout";
import { Field, Textarea } from "@/components/ui/form";
import { Sheet } from "@/components/ui/sheet";
import { MedicationForm } from "./medication-form";

export function MedicationScreen() {
  const { viewer } = useSession();
  return isGuardian(viewer) ? <GuardianMedications /> : <StaffDoses />;
}

function GuardianMedications() {
  const { viewer } = useSession();
  const { children, child, setChildId } = useSelectedChild();
  const [adding, setAdding] = useState(false);
  const canAdd = can(viewer, "POST /api/participants/{participantId}/medications");
  // Ekranın kendi ekleme düğmesi var: kabuğun hızlı işlem düğmesi gizlenir (bir ekranda iki "+" olmaz).
  useOwnAddAction(canAdd);
  return (
    <>
      <PageHeader
        title="İlaçlar"
        color={moduleColor("med")}
        description="Öğretmen her gün verdiği dozu işaretler; size bildirim gelir."
        extra={children.length > 1 && <ChildTabs items={children} value={child?.id} onChange={setChildId} />}
      />
      {child && (
        <>
          {canAdd && (
            <Button fill icon="plus" onClick={() => setAdding(true)}>
              Yeni talimat
            </Button>
          )}
          <Section title="Talimatlar">
            <MedicationList participantId={child.id} />
          </Section>
          {canAdd && (
            <Sheet open={adding} onClose={() => setAdding(false)} title="Yeni talimat">
              <MedicationForm participantId={child.id} onDone={() => setAdding(false)} />
            </Sheet>
          )}
        </>
      )}
    </>
  );
}

export function MedicationList({ participantId }: { participantId: string }) {
  const query = useQuery({
    queryKey: ["medications", participantId],
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}/medications", { params: { path: { participantId } } })),
  });
  return (
    <QueryView query={query}>
      {(items) =>
        items.length === 0 ? (
          <Empty>Kayıtlı ilaç talimatı yok.</Empty>
        ) : (
          <ul className="list">
            {items.map((m) => (
              <MedicationItem key={m.id} medication={m} />
            ))}
          </ul>
        )
      }
    </QueryView>
  );
}

function MedicationItem({ medication: m }: { medication: MedicationDto }) {
  const { today, viewer } = useSession();
  const queryClient = useQueryClient();
  const cancelled = !!m.cancelledAt;
  const active = !cancelled && m.startDate <= today && today <= m.endDate;
  // Talimat silinmez, gerekçeyle iptal edilir: verilmiş dozlarla birlikte geçmişte kalır.
  const cancel = useMutation({
    mutationFn: (reason: string) =>
      unwrap(api.POST("/api/medications/{medicationId}/cancel", { params: { path: { medicationId: m.id } }, body: { reason } })),
    onSuccess: () => {
      setCancelling(false);
      void queryClient.invalidateQueries({ queryKey: ["medications", m.participantId] });
    },
  });
  // Gerekçe isteyen onay alt sayfada (uygulamadaki gibi): gerekçe boşken onay düğmesi kapalıdır.
  const [cancelling, setCancelling] = useState(false);
  const [reason, setReason] = useState("");
  const status = cancelled ? "İptal edildi" : active ? "Devam ediyor" : m.endDate < today ? "Bitti" : "Başlamadı";
  return (
    <li className="card" style={{ "--cx": moduleColor("med"), opacity: cancelled ? 0.7 : undefined } as CSSProperties}>
      <div className="row" style={{ gap: 12, flexWrap: "nowrap", alignItems: "flex-start" }}>
        <span className="tile-ic">
          <Icon name="med" />
        </span>
        <span className="tile-tx min-w-0">
          <b>{m.name}</b>
          <small>
            {m.dosage} · {m.timeOfDay}
          </small>
          <small>
            {formatDate(m.startDate)} – {formatDate(m.endDate)} · giren {m.createdByName}
          </small>
        </span>
        <Badge tone={active ? "success" : "neutral"}>{status}</Badge>
      </div>
      {m.instructions && <p className="msg-prev">{m.instructions}</p>}
      {cancelled && (
        <p className="note">
          {m.cancelledByName} iptal etti: {m.cancelReason}
        </p>
      )}
      {!cancelled && can(viewer, "POST /api/medications/{medicationId}/cancel") && m.endDate >= today && (
        <div>
          <Button
            size="sm"
            variant="ghost"
            icon="x"
            busy={cancel.isPending}
            onClick={() => {
              setReason("");
              setCancelling(true);
            }}
          >
            Talimatı iptal et
          </Button>
        </div>
      )}
      <Sheet open={cancelling} onClose={() => setCancelling(false)} title="Talimat iptal edilsin mi?">
        <form
          className="grid gap-3"
          onSubmit={(e) => {
            e.preventDefault();
            if (reason.trim()) cancel.mutate(reason.trim());
          }}
        >
          <p className="muted">
            {m.name} ({m.timeOfDay}) talimatı iptal edilecek; öğretmen artık bu ilacı vermez.
          </p>
          <Field label="İptal gerekçesi">{(id) => <Textarea id={id} rows={3} maxLength={300} required value={reason} onChange={(e) => setReason(e.target.value)} />}</Field>
          {cancel.isError && <ErrorNotice error={cancel.error} />}
          <Button type="submit" variant="danger" fill busy={cancel.isPending} disabled={!reason.trim()}>
            İptal et
          </Button>
          <Button variant="neutral" fill onClick={() => setCancelling(false)}>
            Vazgeç
          </Button>
        </form>
      </Sheet>
    </li>
  );
}

function StaffDoses() {
  const { today } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  const [date, setDate] = useState(today);
  const query = useQuery({
    queryKey: ["doses", group?.id, date],
    enabled: !!group,
    queryFn: () => unwrap(api.GET("/api/groups/{groupId}/medication-doses", { params: { path: { groupId: group!.id }, query: { date } } })),
  });

  return (
    <>
      <PageHeader
        title="Bugün verilecek ilaçlar"
        color={moduleColor("med")}
        description={group && `${group.name} · ${formatDate(date, { day: "numeric", month: "long" })}`}
        extra={
          <div className="grid gap-3">
            <GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />
            <DayPicker value={date} onChange={setDate} />
          </div>
        }
      />
      {!group ? (
        <Empty>Size atanmış sınıf yok.</Empty>
      ) : (
        <QueryView query={query}>
          {(doses) =>
            doses.length === 0 ? (
              <Empty>Bu gün için verilecek ilaç yok.</Empty>
            ) : (
              <ul className="list">
                {doses.map((dose) => (
                  <DoseRow key={dose.medication.id} dose={dose} groupId={group.id} />
                ))}
              </ul>
            )
          }
        </QueryView>
      )}
    </>
  );
}

function DoseRow({ dose, groupId }: { dose: MedicationDoseDto; groupId: string }) {
  const { timeZone } = useSession();
  const queryClient = useQueryClient();
  const record = useMutation({
    mutationFn: () => unwrap(api.POST("/api/medications/{medicationId}/doses", { params: { path: { medicationId: dose.medication.id } }, body: { date: dose.date } })),
    onSuccess: (saved) =>
      queryClient.setQueryData<MedicationDoseDto[]>(["doses", groupId, dose.date], (list) =>
        list?.map((d) => (d.medication.id === saved.medication.id ? saved : d)),
      ),
  });
  const m = dose.medication;

  return (
    <li className="grid gap-2">
      <div className="tile" style={{ "--cx": moduleColor("med") } as CSSProperties}>
        <span className="tile-ic">
          <Icon name="med" />
        </span>
        <span className="tile-tx min-w-0">
          <b>
            {m.timeOfDay} · {m.participantName}
          </b>
          <small>
            {m.name}, {m.dosage}
          </small>
          {m.instructions && <small>{m.instructions}</small>}
        </span>
        <span className="tile-end">
          {dose.givenAt ? (
            <Badge tone="success">
              Verildi {formatTime(dose.givenAt, timeZone)}
              {dose.givenByName && ` · ${dose.givenByName}`}
            </Badge>
          ) : (
            <Button size="sm" variant="secondary" icon="check" aria-label="Verildi olarak işaretle" busy={record.isPending} onClick={() => record.mutate()}>
              Verildi
            </Button>
          )}
        </span>
      </div>
      {record.isError && <ErrorNotice error={record.error} />}
    </li>
  );
}
