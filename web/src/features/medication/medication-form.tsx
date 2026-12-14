"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { CreateMedicationRequest } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { addDays } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { ErrorNotice, SuccessNotice } from "@/components/ui/feedback";
import { Field, Input, Textarea } from "@/components/ui/form";

/**
 * İlaç talimatı (prototip `medreq`): veli (ya da yönetici) girer, öğretmen her gün "verildi" işaretler. Alt sayfada
 * açılır; `onDone` kaydedince sayfayı kapatır.
 */
export function MedicationForm({ participantId, onDone }: { participantId: string; onDone?: () => void }) {
  const { today } = useSession();
  const queryClient = useQueryClient();
  const empty: CreateMedicationRequest = { name: "", dosage: "", instructions: "", timeOfDay: "", startDate: today, endDate: addDays(today, 6) };
  const [form, setForm] = useState(empty);
  const set = (key: keyof CreateMedicationRequest, value: string) => setForm((f) => ({ ...f, [key]: value }));

  const create = useMutation({
    mutationFn: () =>
      unwrap(
        api.POST("/api/participants/{participantId}/medications", {
          params: { path: { participantId } },
          body: { ...form, name: form.name.trim(), dosage: form.dosage.trim(), timeOfDay: form.timeOfDay.trim(), instructions: form.instructions?.trim() || null },
        }),
      ),
    onSuccess: () => {
      setForm(empty);
      void queryClient.invalidateQueries({ queryKey: ["medications", participantId] });
      void queryClient.invalidateQueries({ queryKey: ["child-today", participantId] });
      onDone?.();
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };

  return (
    <form onSubmit={submit} className="grid gap-3">
      <Field label="İlaç adı">{(id) => <Input id={id} required value={form.name} onChange={(e) => set("name", e.target.value)} />}</Field>
      <div className="grid2">
        <Field label="Doz">{(id) => <Input id={id} required placeholder="ör. 5 ml" value={form.dosage} onChange={(e) => set("dosage", e.target.value)} />}</Field>
        <Field label="Saat">{(id) => <Input id={id} required placeholder="ör. Öğle yemeğinden sonra" value={form.timeOfDay} onChange={(e) => set("timeOfDay", e.target.value)} />}</Field>
      </div>
      <div className="grid2">
        <Field label="Başlangıç">{(id) => <Input id={id} type="date" required min={today} value={form.startDate} onChange={(e) => set("startDate", e.target.value)} />}</Field>
        <Field label="Bitiş">{(id) => <Input id={id} type="date" required min={form.startDate} value={form.endDate} onChange={(e) => set("endDate", e.target.value)} />}</Field>
      </div>
      <Field label="Ek talimat (isteğe bağlı)">{(id) => <Textarea id={id} rows={2} value={form.instructions ?? ""} onChange={(e) => set("instructions", e.target.value)} />}</Field>
      {create.isError && <ErrorNotice error={create.error} />}
      {create.isSuccess && <SuccessNotice>Talimat kaydedildi; öğretmen bilgilendirildi.</SuccessNotice>}
      <Button type="submit" fill icon="send" busy={create.isPending}>
        Talimatı kaydet
      </Button>
    </form>
  );
}
