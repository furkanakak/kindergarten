"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { GroupDto, PasswordLinkDto, Permission, Role, StaffMemberDto } from "@/api/schema";
import { permissionValues } from "@/api/schema";
import { PasswordLinkNotice } from "@/components/app/password-link-notice";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { permissionLabel, roleLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Checkbox, Field, Input, Select } from "@/components/ui/form";
import { Badge, Card, PageHeader } from "@/components/ui/layout";

/** Personel rolleri (veli hesapları davetle açılır, burada yönetilmez). */
const STAFF_ROLES: Role[] = ["ADMIN", "TEACHER", "STAFF", "DRIVER"];
/** Sınıf ataması anlamlı olan roller. */
const GROUP_ROLES: Role[] = ["TEACHER", "DRIVER"];

const staffKey = ["staff"] as const;

/**
 * Personel ve izin yönetimi (yalnızca yönetici). Yeni hesap açılınca şifre belirleme linki döner; link
 * kişiye elle iletilir. Rol değişince ya da hesap kapatılınca kişinin açık oturumları hemen düşer.
 */
export function StaffScreen() {
  const { me, timeZone } = useSession();
  const query = useQuery({ queryKey: staffKey, queryFn: () => unwrap(api.GET("/api/staff")) });
  const [link, setLink] = useState<{ link: PasswordLinkDto; recipient: string } | null>(null);
  const [editing, setEditing] = useState<string | null>(null);

  return (
    <>
      <PageHeader title="Personel" description="Öğretmen, personel ve servis hesapları; izinler ve sınıflar." />
      <div className="space-y-4">
        {link && <PasswordLinkNotice link={link.link} recipient={link.recipient} timeZone={timeZone} />}
        <QueryView query={query}>
          {(staff) =>
            staff.length === 0 ? (
              <Empty>Henüz personel yok.</Empty>
            ) : (
              <ul className="space-y-3">
                {staff.map((member) =>
                  editing === member.id ? (
                    <li key={member.id}>
                      <StaffEditor member={member} groups={me.groups} onDone={() => setEditing(null)} />
                    </li>
                  ) : (
                    <li key={member.id}>
                      <StaffRow
                        member={member}
                        groups={me.groups}
                        timeZone={timeZone}
                        isSelf={member.id === me.user.id}
                        onEdit={() => setEditing(member.id)}
                        onLink={(l) => setLink({ link: l, recipient: member.displayName })}
                      />
                    </li>
                  ),
                )}
              </ul>
            )
          }
        </QueryView>
        <NewStaff groups={me.groups} onCreated={(l, name) => setLink({ link: l, recipient: name })} />
      </div>
    </>
  );
}

function StaffRow(props: {
  member: StaffMemberDto;
  groups: GroupDto[];
  timeZone: string;
  isSelf: boolean;
  onEdit: () => void;
  onLink: (link: PasswordLinkDto) => void;
}) {
  const { member, groups, timeZone } = props;
  const reset = useMutation({
    mutationFn: () => unwrap(api.POST("/api/staff/{userId}/password-reset", { params: { path: { userId: member.id } }, body: {} })),
    onSuccess: props.onLink,
  });
  const groupNames = groups.filter((g) => member.groupIds.includes(g.id)).map((g) => g.name);

  return (
    <Card>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 space-y-1">
          <p className="font-semibold">
            {member.displayName} {props.isSelf && <span className="text-sm font-normal text-stone-500">(siz)</span>}
          </p>
          <p className="text-sm text-stone-600">{[member.email, member.phone].filter(Boolean).join(" · ")}</p>
          <div className="flex flex-wrap gap-1">
            <Badge tone="brand">{roleLabel[member.role]}</Badge>
            {!member.active && <Badge tone="danger">Kapalı</Badge>}
            {!member.passwordSet && member.active && <Badge tone="warning">Şifre belirlemedi</Badge>}
            {member.grantedPermissions.map((p) => (
              <Badge key={p}>{permissionLabel[p]}</Badge>
            ))}
            {groupNames.map((n) => (
              <Badge key={n}>{n}</Badge>
            ))}
          </div>
          <p className="text-xs text-stone-500">
            Son giriş: {member.lastLoginAt ? formatDateTime(member.lastLoginAt, timeZone) : "hiç girmedi"}
          </p>
        </div>
        <div className="flex gap-2">
          <Button size="sm" variant="secondary" onClick={props.onEdit}>
            Düzenle
          </Button>
          {member.active && (
            <Button size="sm" variant="secondary" busy={reset.isPending} onClick={() => reset.mutate()}>
              Şifre linki
            </Button>
          )}
        </div>
      </div>
      {reset.isError && <div className="mt-2"><ErrorNotice error={reset.error} /></div>}
    </Card>
  );
}

interface StaffDraft {
  displayName: string;
  role: Role;
  phone: string;
  permissions: Permission[];
  groupIds: string[];
}

function StaffFields({ draft, setDraft, groups }: { draft: StaffDraft; setDraft: (d: StaffDraft) => void; groups: GroupDto[] }) {
  const toggle = <T,>(list: T[], value: T) => (list.includes(value) ? list.filter((v) => v !== value) : [...list, value]);
  return (
    <>
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Ad soyad">
          {(id) => <Input id={id} required value={draft.displayName} onChange={(e) => setDraft({ ...draft, displayName: e.target.value })} />}
        </Field>
        <Field label="Rol">
          {(id) => (
            <Select id={id} value={draft.role} onChange={(e) => setDraft({ ...draft, role: e.target.value as Role })}>
              {STAFF_ROLES.map((r) => (
                <option key={r} value={r}>
                  {roleLabel[r]}
                </option>
              ))}
            </Select>
          )}
        </Field>
        <Field label="Telefon (isteğe bağlı)">
          {(id) => <Input id={id} type="tel" value={draft.phone} onChange={(e) => setDraft({ ...draft, phone: e.target.value })} />}
        </Field>
      </div>
      {draft.role !== "ADMIN" && (
        <fieldset>
          <legend className="mb-1 text-sm font-medium text-stone-700">İzinler</legend>
          <div className="grid gap-1 sm:grid-cols-3">
            {permissionValues.map((p) => (
              <Checkbox key={p} label={permissionLabel[p]} checked={draft.permissions.includes(p)} onChange={() => setDraft({ ...draft, permissions: toggle(draft.permissions, p) })} />
            ))}
          </div>
        </fieldset>
      )}
      {GROUP_ROLES.includes(draft.role) && (
        <fieldset>
          <legend className="mb-1 text-sm font-medium text-stone-700">Sınıflar</legend>
          <div className="grid gap-1 sm:grid-cols-3">
            {groups.map((g) => (
              <Checkbox key={g.id} label={g.name} checked={draft.groupIds.includes(g.id)} onChange={() => setDraft({ ...draft, groupIds: toggle(draft.groupIds, g.id) })} />
            ))}
          </div>
        </fieldset>
      )}
    </>
  );
}

/** Rol yönetici ise izin, sınıf rollerinde değilse sınıf gönderilmez. */
function cleaned(draft: StaffDraft) {
  return {
    displayName: draft.displayName.trim(),
    role: draft.role,
    phone: draft.phone.trim() || null,
    permissions: draft.role === "ADMIN" ? [] : draft.permissions,
    groupIds: GROUP_ROLES.includes(draft.role) ? draft.groupIds : [],
  };
}

function NewStaff({ groups, onCreated }: { groups: GroupDto[]; onCreated: (link: PasswordLinkDto, name: string) => void }) {
  const queryClient = useQueryClient();
  const empty: StaffDraft = { displayName: "", role: "TEACHER", phone: "", permissions: [], groupIds: [] };
  const [draft, setDraft] = useState<StaffDraft>(empty);
  const [email, setEmail] = useState("");
  const create = useMutation({
    mutationFn: () => unwrap(api.POST("/api/staff", { body: { ...cleaned(draft), email: email.trim() } })),
    onSuccess: (result) => {
      onCreated(result.passwordLink, result.member.displayName);
      setDraft(empty);
      setEmail("");
      void queryClient.invalidateQueries({ queryKey: staffKey });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };
  return (
    <Card title="Yeni personel">
      <form onSubmit={submit} className="space-y-3">
        <Field label="E-posta" hint="Kişi bu e-postayla girer. Şifreyi kendisi, size verilecek linkle belirler.">
          {(id) => <Input id={id} type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />}
        </Field>
        <StaffFields draft={draft} setDraft={setDraft} groups={groups} />
        {create.isError && <ErrorNotice error={create.error} />}
        <Button type="submit" busy={create.isPending}>
          Hesabı aç
        </Button>
      </form>
    </Card>
  );
}

function StaffEditor({ member, groups, onDone }: { member: StaffMemberDto; groups: GroupDto[]; onDone: () => void }) {
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState<StaffDraft>({
    displayName: member.displayName,
    role: member.role,
    phone: member.phone ?? "",
    permissions: member.grantedPermissions,
    groupIds: member.groupIds,
  });
  const [active, setActive] = useState(member.active);
  const save = useMutation({
    mutationFn: () => unwrap(api.PUT("/api/staff/{userId}", { params: { path: { userId: member.id } }, body: { ...cleaned(draft), active } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: staffKey });
      onDone();
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    save.mutate();
  };
  return (
    <Card title={`${member.displayName} · düzenle`}>
      <form onSubmit={submit} className="space-y-3">
        <StaffFields draft={draft} setDraft={setDraft} groups={groups} />
        <Checkbox
          label="Hesap açık (kapatılırsa kişinin açık oturumları hemen düşer; geçmiş kayıtları silinmez)"
          checked={active}
          onChange={(e) => setActive(e.target.checked)}
        />
        {save.isError && <ErrorNotice error={save.error} />}
        {save.isSuccess && <SuccessNotice>Kaydedildi.</SuccessNotice>}
        <div className="flex gap-2">
          <Button type="submit" busy={save.isPending}>
            Kaydet
          </Button>
          <Button variant="ghost" onClick={onDone}>
            Vazgeç
          </Button>
        </div>
      </form>
    </Card>
  );
}
