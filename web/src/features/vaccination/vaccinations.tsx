"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { useOwnAddAction } from "@/components/app/add-action";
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
import { moduleColor } from "@/components/ui/icon";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { ConfirmDialog } from "@/components/ui/dialog";
import { Sheet } from "@/components/ui/sheet";

const tone: Record<VaccinationStatus, "success" | "warning" | "danger"> = { DONE: "success", PLANNED: "warning", OVERDUE: "danger" };
const vaccinationsKey = (participantId: string) => ["vaccinations", participantId] as const;

/** Velinin aşı kartı sayfası (/asilar, prototip `vac`). Öğretmen ve yönetici aynı listeyi çocuk ayrıntısında görür. */
export function VaccinationScreen() {
  const { viewer } = useSession();
  const { children, child, setChildId } = useSelectedChild();
  const [adding, setAdding] = useState(false);
  const canEdit = can(viewer, "POST /api/participants/{participantId}/vaccinations");
  // Ekranın kendi ekleme düğmesi var: kabuğun hızlı işlem düğmesi gizlenir (bir ekranda iki "+" olmaz).
  useOwnAddAction(canEdit);
  return (
    <>
      <PageHeader
        title="Aşı kartı"
        color={moduleColor("vac")}
        description="Yapılan ve yaklaşan aşılar. Çocuğunuzun öğretmeni de görür."
        extra={children.length > 1 && <ChildTabs items={children} value={child?.id} onChange={setChildId} />}
      />
      {child && (
        <>
          <Card
            title="Aşılar"
            actions={
              canEdit && (
                <Button size="sm" variant="secondary" icon="plus" onClick={() => setAdding(true)}>
                  Aşı ekle
                </Button>
              )
            }
          >
            <VaccinationList participantId={child.id} />
          </Card>
          {canEdit && (
            <Sheet open={adding} onClose={() => setAdding(false)} title="Yeni kayıt">
              <VaccinationForm participantId={child.id} onDone={() => setAdding(false)} />
            </Sheet>
          )}
        </>
      )}
    </>
  );
}

/** Aşı satırları (prototip `health` › Aşılar): ad ve tarih solda, durum rozeti sağda; düzeltme alt sayfada açılır. */
export function VaccinationList({ participantId }: { participantId: string }) {
  const { viewer } = useSession();
  const [editing, setEditing] = useState<VaccinationDto | null>(null);
  const query = useQuery({
    queryKey: vaccinationsKey(participantId),
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}/vaccinations", { params: { path: { participantId } } })),
  });
  const canEdit = can(viewer, "PUT /api/vaccinations/{vaccinationId}");
  return (
    <>
      <QueryView query={query}>
        {(items) =>
          items.length === 0 ? (
            <Empty>Aşı kaydı yok.</Empty>
          ) : (
            <ul>
              {items.map((v) => (
                <VaccinationItem key={v.id} vaccination={v} canEdit={canEdit} onEdit={() => setEditing(v)} />
              ))}
            </ul>
          )
        }
      </QueryView>
      {canEdit && (
        <Sheet open={!!editing} onClose={() => setEditing(null)} title={editing?.vaccine}>
          {editing && <VaccinationForm key={editing.id} participantId={participantId} existing={editing} onDone={() => setEditing(null)} />}
        </Sheet>
      )}
    </>
  );
}

function VaccinationItem({ vaccination: v, canEdit, onEdit }: { vaccination: VaccinationDto; canEdit: boolean; onEdit: () => void }) {
  const queryClient = useQueryClient();
  const remove = useMutation({
    mutationFn: () => unwrap(api.DELETE("/api/vaccinations/{vaccinationId}", { params: { path: { vaccinationId: v.id } } })),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: vaccinationsKey(v.participantId) }),
  });
  const [confirming, setConfirming] = useState(false);
  return (
    <li className="grid gap-1" style={{ padding: "8px 0", borderTop: "1.5px solid var(--line)" }}>
      <div className="row between" style={{ flexWrap: "nowrap" }}>
        <span className="min-w-0">
          <b style={{ fontFamily: "var(--fh)" }}>
            {v.vaccine}
            {v.doseLabel && <span className="muted"> · {v.doseLabel}</span>}
          </b>
          <br />
          <small className="muted">
            {v.administeredOn ? `Yapıldı: ${formatDate(v.administeredOn)}` : v.dueOn ? `Son tarih: ${formatDate(v.dueOn)}` : null} · giren {v.recordedByName}
          </small>
        </span>
        <Badge tone={tone[v.status]}>{vaccinationStatusLabel[v.status]}</Badge>
      </div>
      {v.note && <p className="note">{v.note}</p>}
      {canEdit && (
        <div className="row" style={{ gap: 4 }}>
          <Button size="sm" variant="ghost" icon="edit" onClick={onEdit}>
            Düzelt
          </Button>
          <Button size="sm" variant="ghost" icon="trash" busy={remove.isPending} onClick={() => setConfirming(true)}>
            Sil
          </Button>
        </div>
      )}
      <ConfirmDialog
        open={confirming}
        title="Kayıt silinsin mi?"
        message={`${v.vaccine}${v.doseLabel ? ` (${v.doseLabel})` : ""} kaydı silinecek.`}
        confirmLabel="Sil"
        danger
        icon="trash"
        onConfirm={() => {
          setConfirming(false);
          remove.mutate();
        }}
        onClose={() => setConfirming(false)}
      />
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
    <form onSubmit={submit} className="grid gap-3">
      <div className="grid2">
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
        <p className="note">
          <a href="/kvkk" className="link">
            Gizlilik ve onaylar
          </a>{" "}
          sayfasından sağlık verisi açık rızasını verebilirsiniz.
        </p>
      )}
      <div className="btns">
        <Button type="submit" icon="check" busy={save.isPending} disabled={!valid}>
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
