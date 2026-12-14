"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState, type FormEvent } from "react";
import { GroupSelect, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { fullName } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Input, Textarea } from "@/components/ui/form";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { Avatar } from "@/components/ui/remote-image";
import { useGroupParticipants } from "./queries";

export function ChildrenScreen() {
  const { viewer } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  const [creating, setCreating] = useState(false);
  const participants = useGroupParticipants(group?.id);
  const canEnroll = can(viewer, "POST /api/participants");

  return (
    <>
      <PageHeader
        title="Çocuklar"
        actions={
          <>
            <GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />
            {canEnroll && !creating && group && <Button onClick={() => setCreating(true)}>Yeni kayıt</Button>}
          </>
        }
      />
      {creating && group && <ParticipantForm groupId={group.id} onDone={() => setCreating(false)} />}
      {!group ? (
        <Empty>Size atanmış sınıf yok.</Empty>
      ) : (
        <QueryView query={participants}>
          {(list) =>
            list.length === 0 ? (
              <Empty>Bu sınıfta kayıtlı çocuk yok.</Empty>
            ) : (
              <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                {list.map((p) => (
                  <li key={p.id}>
                    <Link href={`/cocuklar/${p.id}`} className="flex items-center gap-3 rounded-xl border border-stone-200 bg-white p-3 shadow-sm hover:border-brand">
                      <Avatar name={fullName(p)} photoUrl={p.photoUrl} />
                      <div className="min-w-0">
                        <p className="truncate font-medium">{fullName(p)}</p>
                        <p className="flex flex-wrap gap-1">
                          {p.allergies && <Badge tone="warning">Alerji</Badge>}
                          {!p.mediaConsent && <Badge tone="danger">Fotoğraf izni yok</Badge>}
                        </p>
                      </div>
                    </Link>
                  </li>
                ))}
              </ul>
            )
          }
        </QueryView>
      )}
    </>
  );
}

type GuardianDraft = { relation: string; name: string; phone: string };

function ParticipantForm({ groupId, onDone }: { groupId: string; onDone: () => void }) {
  const queryClient = useQueryClient();
  const [form, setForm] = useState({ firstName: "", lastName: "", birthDate: "", allergies: "", notes: "" });
  const set = (key: keyof typeof form, value: string) => setForm((f) => ({ ...f, [key]: value }));
  // Kayıtla birlikte veliler: kayıt kaydedilince her birine davet linki SMS ile kendiliğinden gider.
  const [guardians, setGuardians] = useState<GuardianDraft[]>([{ relation: "Anne", name: "", phone: "" }]);
  const setGuardian = (index: number, key: keyof GuardianDraft, value: string) =>
    setGuardians((list) => list.map((g, i) => (i === index ? { ...g, [key]: value } : g)));
  const create = useMutation({
    mutationFn: () =>
      unwrap(
        api.POST("/api/participants", {
          body: {
            groupId,
            firstName: form.firstName.trim(),
            lastName: form.lastName.trim(),
            birthDate: form.birthDate || null,
            allergies: form.allergies.trim() || null,
            notes: form.notes.trim() || null,
            guardians: guardians
              .filter((g) => g.phone.trim())
              .map((g) => ({ relation: g.relation.trim(), phone: g.phone.trim(), name: g.name.trim() || null })),
          },
        }),
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["participants", groupId] });
      onDone();
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };

  return (
    <Card title="Yeni çocuk kaydı" className="mb-4">
      <form onSubmit={submit} className="space-y-3">
        <div className="grid gap-3 sm:grid-cols-3">
          <Field label="Ad">{(id) => <Input id={id} required value={form.firstName} onChange={(e) => set("firstName", e.target.value)} />}</Field>
          <Field label="Soyad">{(id) => <Input id={id} required value={form.lastName} onChange={(e) => set("lastName", e.target.value)} />}</Field>
          <Field label="Doğum tarihi">{(id) => <Input id={id} type="date" value={form.birthDate} onChange={(e) => set("birthDate", e.target.value)} />}</Field>
        </div>
        <Field label="Alerjiler" hint="Sağlık verisidir; yalnızca gerekli bilgiyi girin.">
          {(id) => <Input id={id} value={form.allergies} onChange={(e) => set("allergies", e.target.value)} />}
        </Field>
        <Field label="Notlar">{(id) => <Textarea id={id} rows={2} value={form.notes} onChange={(e) => set("notes", e.target.value)} />}</Field>
        <fieldset className="space-y-2">
          <legend className="text-sm font-medium">Veliler</legend>
          {guardians.map((g, i) => (
            <div key={i} className="grid gap-2 sm:grid-cols-[8rem_1fr_1fr_auto] sm:items-end">
              <Field label="Yakınlık">
                {(id) => <Input id={id} required={!!g.phone.trim()} value={g.relation} onChange={(e) => setGuardian(i, "relation", e.target.value)} />}
              </Field>
              <Field label="Adı">{(id) => <Input id={id} placeholder="isteğe bağlı" value={g.name} onChange={(e) => setGuardian(i, "name", e.target.value)} />}</Field>
              <Field label="Cep numarası">
                {(id) => (
                  <Input id={id} type="tel" inputMode="tel" placeholder="05xx xxx xx xx" value={g.phone} onChange={(e) => setGuardian(i, "phone", e.target.value)} />
                )}
              </Field>
              <Button variant="ghost" onClick={() => setGuardians((list) => list.filter((_, j) => j !== i))}>
                Kaldır
              </Button>
            </div>
          ))}
          <Button variant="secondary" size="sm" onClick={() => setGuardians((list) => [...list, { relation: list.length === 0 ? "Anne" : "Baba", name: "", phone: "" }])}>
            Veli ekle
          </Button>
        </fieldset>
        {create.isError && <ErrorNotice error={create.error} />}
        <div className="flex gap-2">
          <Button type="submit" busy={create.isPending}>
            Kaydet
          </Button>
          <Button variant="ghost" onClick={onDone}>
            Vazgeç
          </Button>
        </div>
        <p className="text-xs text-stone-500">
          Kaydedince her veliye davet linki SMS ile gider. Aynı numara kardeşe de yazılırsa tek link iki çocuğu kapsar; veli kurumda zaten
          bağlıysa uygulamadan onaylar. Velileri sonra çocuğun sayfasından da ekleyebilirsiniz.
        </p>
      </form>
    </Card>
  );
}
