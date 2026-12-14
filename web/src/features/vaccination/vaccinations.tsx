"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { SaveVaccinationRequest, VaccinationDto, VaccinationStatus } from "@/api/schema";
import { ChildTabs, useSelectedChild } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { can } from "@/lib/access";
import { ApiError, api, unwrap } from "@/lib/api/client";
import { formatDate } from "@/lib/format";
import { vaccinationStatusLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Badge, Card, PageHeader } from "@/components/ui/layout";

const tone: Record<VaccinationStatus, "success" | "warning" | "danger"> = { DONE: "success", PLANNED: "warning", OVERDUE: "danger" };
const vaccinationsKey = (participantId: string) => ["vaccinations", participantId] as const;

/** Velinin aşı kartı sayfası (/asilar). Öğretmen ve yönetici aynı listeyi çocuk ayrıntısında görür. */
export function VaccinationScreen() {
  const { viewer } = useSession();
  const { children, child, setChildId } = useSelectedChild();
  const canEdit = can(viewer, "POST /api/participants/{participantId}/vaccinations");
  return (
    <>
      <PageHeader title="Aşı kartı" description="Yapılan ve yaklaşan aşılar. Çocuğunuzun öğretmeni de görür." />
      <ChildTabs items={children} value={child?.id} onChange={setChildId} />
      {child && (
        <div className="grid gap-4 lg:grid-cols-2">
          <Card title="Kayıtlar">
            <VaccinationList participantId={child.id} />
          </Card>
          {canEdit && (
            <Card title="Yeni kayıt">
              <VaccinationForm participantId={child.id} />
            </Card>
          )}
        </div>
      )}
    </>
  );
}

export function VaccinationList({ participantId }: { participantId: string }) {
  const { viewer } = useSession();
  const [editing, setEditing] = useState<string | null>(null);
  const query = useQuery({
    queryKey: vaccinationsKey(participantId),
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}/vaccinations", { params: { path: { participantId } } })),
  });
  const canEdit = can(viewer, "PUT /api/vaccinations/{vaccinationId}");
  return (
    <QueryView query={query}>
      {(items) =>
        items.length === 0 ? (
          <Empty>Aşı kaydı yok.</Empty>
        ) : (
          <ul className="divide-y divide-stone-100">
            {items.map((v) =>
              editing === v.id ? (
                <li key={v.id} className="py-3">
                  <VaccinationForm participantId={participantId} existing={v} onDone={() => setEditing(null)} />
                </li>
              ) : (
                <VaccinationItem key={v.id} vaccination={v} canEdit={canEdit} onEdit={() => setEditing(v.id)} />
              ),
            )}
          </ul>
        )
      }
    </QueryView>
  );
}

function VaccinationItem({ vaccination: v, canEdit, onEdit }: { vaccination: VaccinationDto; canEdit: boolean; onEdit: () => void }) {
  const queryClient = useQueryClient();
  const remove = useMutation({
    mutationFn: () => unwrap(api.DELETE("/api/vaccinations/{vaccinationId}", { params: { path: { vaccinationId: v.id } } })),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: vaccinationsKey(v.participantId) }),
  });
  const confirmDelete = () => {
    if (window.confirm(`${v.vaccine} kaydı silinsin mi?`)) remove.mutate();
  };
  return (
    <li className="py-2 text-sm">
      <div className="flex items-center justify-between gap-2">
        <strong>
          {v.vaccine}
          {v.doseLabel && <span className="font-normal text-stone-600"> · {v.doseLabel}</span>}
        </strong>
        <Badge tone={tone[v.status]}>{vaccinationStatusLabel[v.status]}</Badge>
      </div>
      <p className="text-stone-600">
        {v.administeredOn ? `Yapıldı: ${formatDate(v.administeredOn)}` : v.dueOn ? `Son tarih: ${formatDate(v.dueOn)}` : null} · giren {v.recordedByName}
      </p>
      {v.note && <p className="mt-1 text-stone-700">{v.note}</p>}
      {canEdit && (
        <div className="mt-1 flex gap-2">
          <Button size="sm" variant="ghost" onClick={onEdit}>
            Düzelt
          </Button>
          <Button size="sm" variant="ghost" busy={remove.isPending} onClick={confirmDelete}>
            Sil
          </Button>
        </div>
      )}
      {remove.isError && <ErrorNotice error={remove.error} />}
    </li>
  );
}

/**
 * Aşı kaydı formu. Sunucu kuralı: yapıldığı gün ya da son tarihten en az biri. Sağlık açık rızası yoksa sunucu
 * `409 health_consent_missing` döner; mesajın yanında izin sayfasına yol gösterilir.
 */
export function VaccinationForm({ participantId, existing, onDone }: { participantId: string; existing?: VaccinationDto; onDone?: () => void }) {
  const queryClient = useQueryClient();
  const [vaccine, setVaccine] = useState(existing?.vaccine ?? "");
  const [doseLabel, setDoseLabel] = useState(existing?.doseLabel ?? "");
  const [administeredOn, setAdministeredOn] = useState(existing?.administeredOn ?? "");
  const [dueOn, setDueOn] = useState(existing?.dueOn ?? "");
  const [note, setNote] = useState(existing?.note ?? "");

  const save = useMutation({
    mutationFn: (body: SaveVaccinationRequest) =>
      existing
        ? unwrap(api.PUT("/api/vaccinations/{vaccinationId}", { params: { path: { vaccinationId: existing.id } }, body }))
        : unwrap(api.POST("/api/participants/{participantId}/vaccinations", { params: { path: { participantId } }, body })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: vaccinationsKey(participantId) });
      if (!existing) {
        setVaccine("");
        setDoseLabel("");
        setAdministeredOn("");
        setDueOn("");
        setNote("");
      }
      onDone?.();
    },
  });
  const valid = vaccine.trim() !== "" && (administeredOn !== "" || dueOn !== "");
  const submit = (event: FormEvent) => {
    event.preventDefault();
    save.mutate({
      vaccine: vaccine.trim(),
      doseLabel: doseLabel.trim() || null,
      administeredOn: administeredOn || null,
      dueOn: dueOn || null,
      note: note.trim() || null,
    });
  };
  const needsConsent = save.error instanceof ApiError && save.error.code === "health_consent_missing";

  return (
    <form onSubmit={submit} className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Aşı">{(id) => <Input id={id} required placeholder="ör. KKK" value={vaccine} onChange={(e) => setVaccine(e.target.value)} />}</Field>
        <Field label="Doz (isteğe bağlı)">{(id) => <Input id={id} placeholder="ör. 2. doz" value={doseLabel} onChange={(e) => setDoseLabel(e.target.value)} />}</Field>
        <Field label="Yapıldığı gün">{(id) => <Input id={id} type="date" value={administeredOn} onChange={(e) => setAdministeredOn(e.target.value)} />}</Field>
        <Field label="Son tarih" hint="Henüz yapılmadıysa">
          {(id) => <Input id={id} type="date" value={dueOn} onChange={(e) => setDueOn(e.target.value)} />}
        </Field>
      </div>
      <Field label="Not (isteğe bağlı)">{(id) => <Input id={id} value={note} onChange={(e) => setNote(e.target.value)} />}</Field>
      {save.isError && <ErrorNotice error={save.error} />}
      {needsConsent && (
        <p className="text-sm">
          <a href="/kvkk" className="font-medium text-brand underline">
            Gizlilik ve onaylar
          </a>{" "}
          sayfasından sağlık verisi açık rızasını verebilirsiniz.
        </p>
      )}
      <div className="flex gap-2">
        <Button type="submit" busy={save.isPending} disabled={!valid}>
          {existing ? "Kaydet" : "Ekle"}
        </Button>
        {onDone && (
          <Button variant="ghost" onClick={onDone}>
            Vazgeç
          </Button>
        )}
      </div>
    </form>
  );
}
