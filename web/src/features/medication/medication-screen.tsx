"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import type { MedicationDoseDto, MedicationDto } from "@/api/schema";
import { ChildTabs, DayPicker, GroupSelect, useSelectedChild, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { can, isGuardian } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { formatDate, formatTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { MedicationForm } from "./medication-form";

export function MedicationScreen() {
  const { viewer } = useSession();
  return isGuardian(viewer) ? <GuardianMedications /> : <StaffDoses />;
}

function GuardianMedications() {
  const { viewer } = useSession();
  const { children, child, setChildId } = useSelectedChild();
  return (
    <>
      <PageHeader title="İlaçlar" description="Öğretmen her gün verdiği dozu işaretler; size bildirim gelir." />
      <ChildTabs items={children} value={child?.id} onChange={setChildId} />
      {child && (
        <div className="grid gap-4 lg:grid-cols-2">
          <Card title="Talimatlar">
            <MedicationList participantId={child.id} />
          </Card>
          {can(viewer, "POST /api/participants/{participantId}/medications") && (
            <Card title="Yeni talimat">
              <MedicationForm participantId={child.id} />
            </Card>
          )}
        </div>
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
          <ul className="divide-y divide-stone-100">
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
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: ["medications", m.participantId] }),
  });
  const confirmCancel = () => {
    const reason = window.prompt(`${m.name} talimatı neden iptal ediliyor?`)?.trim();
    if (reason) cancel.mutate(reason);
  };
  const status = cancelled ? "İptal edildi" : active ? "Devam ediyor" : m.endDate < today ? "Bitti" : "Başlamadı";
  return (
    <li className="py-2 text-sm">
      <div className="flex items-center justify-between gap-2">
        <strong>{m.name}</strong>
        <Badge tone={active ? "success" : "neutral"}>{status}</Badge>
      </div>
      <p>
        {m.dosage} · {m.timeOfDay}
      </p>
      <p className="text-stone-500">
        {formatDate(m.startDate)} – {formatDate(m.endDate)} · giren {m.createdByName}
      </p>
      {m.instructions && <p className="mt-1 text-stone-700">{m.instructions}</p>}
      {cancelled && (
        <p className="mt-1 text-stone-500">
          {m.cancelledByName} iptal etti: {m.cancelReason}
        </p>
      )}
      {!cancelled && can(viewer, "POST /api/medications/{medicationId}/cancel") && m.endDate >= today && (
        <Button size="sm" variant="ghost" busy={cancel.isPending} onClick={confirmCancel}>
          Talimatı iptal et
        </Button>
      )}
      {cancel.isError && <ErrorNotice error={cancel.error} />}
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
        actions={
          <>
            <GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />
            <DayPicker value={date} onChange={setDate} />
          </>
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
              <ul className="space-y-3">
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
    <li>
      <Card>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="text-sm">
            <p className="font-medium">{m.participantName}</p>
            <p>
              <strong>{m.name}</strong> · {m.dosage} · {m.timeOfDay}
            </p>
            {m.instructions && <p className="text-stone-600">{m.instructions}</p>}
          </div>
          {dose.givenAt ? (
            <Badge tone="success">
              Verildi {formatTime(dose.givenAt, timeZone)}
              {dose.givenByName && ` · ${dose.givenByName}`}
            </Badge>
          ) : (
            <Button busy={record.isPending} onClick={() => record.mutate()}>
              Verildi olarak işaretle
            </Button>
          )}
        </div>
        {record.isError && (
          <div className="mt-2">
            <ErrorNotice error={record.error} />
          </div>
        )}
      </Card>
    </li>
  );
}
