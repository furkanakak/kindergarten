"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState, type CSSProperties, type FormEvent } from "react";
import { useOwnAddAction } from "@/components/app/add-action";
import { PhoneField, phoneToSend, useEmptyPhone, type PhoneValue } from "@/components/app/phone-field";
import { GroupSelect, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { fullName } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Input, Textarea } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, PageHeader } from "@/components/ui/layout";
import { Sheet } from "@/components/ui/sheet";
import { Avatar } from "@/components/ui/remote-image";
import { useGroupParticipants } from "./queries";

/** Sınıfın çocukları (prototip `class`): fotoğraflı satırlar, alerji ve izin rozetleri; yeni kayıt alt sayfada. */
export function ChildrenScreen() {
  const { viewer } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  const [creating, setCreating] = useState(false);
  const participants = useGroupParticipants(group?.id);
  const canEnroll = can(viewer, "POST /api/participants");
  // Ekranın kendi ekleme düğmesi var: kabuğun hızlı işlem düğmesi gizlenir (bir ekranda iki "+" olmaz).
  useOwnAddAction(canEnroll);

  return (
    <>
      <PageHeader
        title="Çocuklar"
        color={moduleColor("child")}
        description={group && [group.name, participants.data && `${participants.data.length} çocuk`, group.ageRange].filter(Boolean).join(" · ")}
        actions={canEnroll && group && <BarButton icon="plus" label="Yeni kayıt" onClick={() => setCreating(true)} />}
        extra={groups.length > 1 && <GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />}
      />
      {!group ? (
        <Empty>Size atanmış sınıf yok.</Empty>
      ) : (
        <QueryView query={participants}>
          {(list) =>
            list.length === 0 ? (
              <Empty>Bu sınıfta kayıtlı çocuk yok.</Empty>
            ) : (
              <ul className="list sm:grid-cols-2 lg:grid-cols-3">
                {list.map((p) => (
                  <li key={p.id}>
                    <Link href={`/cocuklar/${p.id}`} className="tile" style={{ "--cx": moduleColor("child") } as CSSProperties}>
                      <span className="tile-ic">
                        <Avatar name={fullName(p)} photoUrl={p.photoUrl} />
                      </span>
                      <span className="tile-tx min-w-0">
                        <b className="truncate">{fullName(p)}</b>
                        {(p.allergies || !p.mediaConsent) && (
                          <span className="row" style={{ gap: 4 }}>
                            {p.allergies && <Badge tone="warning">Alerji</Badge>}
                            {!p.mediaConsent && <Badge tone="danger">Fotoğraf izni yok</Badge>}
                          </span>
                        )}
                      </span>
                      <span className="tile-end">
                        <Icon name="chev" />
                      </span>
                    </Link>
                  </li>
                ))}
              </ul>
            )
          }
        </QueryView>
      )}
      {canEnroll && group && (
        <Sheet open={creating} onClose={() => setCreating(false)} title="Yeni çocuk kaydı">
          <ParticipantForm groupId={group.id} onDone={() => setCreating(false)} />
        </Sheet>
      )}
    </>
  );
}

type GuardianDraft = { relation: string; name: string; phone: PhoneValue };

function ParticipantForm({ groupId, onDone }: { groupId: string; onDone: () => void }) {
  const queryClient = useQueryClient();
  const emptyPhone = useEmptyPhone();
  const [tried, setTried] = useState(false);
  const [form, setForm] = useState({ firstName: "", lastName: "", birthDate: "", allergies: "", notes: "" });
  const set = (key: keyof typeof form, value: string) => setForm((f) => ({ ...f, [key]: value }));
  // Kayıtla birlikte veliler: kayıt kaydedilince her birine davet linki SMS ile kendiliğinden gider.
  const [guardians, setGuardians] = useState<GuardianDraft[]>(() => [{ relation: "Anne", name: "", phone: emptyPhone() }]);
  const setGuardian = <K extends keyof GuardianDraft>(index: number, key: K, value: GuardianDraft[K]) =>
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
              .filter((g) => g.phone.national)
              .map((g) => ({ relation: g.relation.trim(), phone: phoneToSend(g.phone) ?? "", name: g.name.trim() || null })),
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
    setTried(true);
    // Geçersiz numara sunucuya gitmez; hata alanın altında yazar.
    if (guardians.some((g) => phoneToSend(g.phone) === undefined)) return;
    create.mutate();
  };

  return (
    <form onSubmit={submit} className="grid gap-3">
      <div className="grid2">
        <Field label="Ad">{(id) => <Input id={id} required value={form.firstName} onChange={(e) => set("firstName", e.target.value)} />}</Field>
        <Field label="Soyad">{(id) => <Input id={id} required value={form.lastName} onChange={(e) => set("lastName", e.target.value)} />}</Field>
      </div>
      <Field label="Doğum tarihi">{(id) => <Input id={id} type="date" value={form.birthDate} onChange={(e) => set("birthDate", e.target.value)} />}</Field>
      <Field label="Alerjiler" hint="Sağlık verisidir; yalnızca gerekli bilgiyi girin.">
        {(id) => <Input id={id} value={form.allergies} onChange={(e) => set("allergies", e.target.value)} />}
      </Field>
      <Field label="Notlar">{(id) => <Textarea id={id} rows={2} value={form.notes} onChange={(e) => set("notes", e.target.value)} />}</Field>
      <fieldset className="grid gap-3">
        <legend className="lbl mb-2">Veliler</legend>
        {guardians.map((g, i) => (
          <div key={i} className="card flat grid gap-2" style={{ background: "var(--surface2)", padding: 12 }}>
            <div className="grid2">
              <Field label="Yakınlık">
                {(id) => <Input id={id} required={!!g.phone.national} value={g.relation} onChange={(e) => setGuardian(i, "relation", e.target.value)} />}
              </Field>
              <Field label="Adı">{(id) => <Input id={id} placeholder="isteğe bağlı" value={g.name} onChange={(e) => setGuardian(i, "name", e.target.value)} />}</Field>
            </div>
            <PhoneField label="Cep numarası" value={g.phone} forceError={tried && !!g.phone.national} onChange={(v) => setGuardian(i, "phone", v)} />
            <div>
              <Button size="sm" variant="ghost" icon="trash" onClick={() => setGuardians((list) => list.filter((_, j) => j !== i))}>
                Kaldır
              </Button>
            </div>
          </div>
        ))}
        <Button variant="neutral" fill icon="plus" onClick={() => setGuardians((list) => [...list, { relation: list.length === 0 ? "Anne" : "Baba", name: "", phone: emptyPhone() }])}>
          Veli ekle
        </Button>
      </fieldset>
      {create.isError && <ErrorNotice error={create.error} />}
      <p className="note">
        Kaydedince her veliye davet linki SMS ile gider. Aynı numara kardeşe de yazılırsa tek link iki çocuğu kapsar; veli kurumda zaten bağlıysa
        uygulamadan onaylar. Velileri sonra çocuğun sayfasından da ekleyebilirsiniz.
      </p>
      <div className="btns">
        <Button type="submit" icon="check" busy={create.isPending}>
          Kaydet
        </Button>
        <Button variant="ghost" onClick={onDone}>
          Vazgeç
        </Button>
      </div>
    </form>
  );
}
