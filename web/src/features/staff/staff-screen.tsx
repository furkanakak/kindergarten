"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { GroupDto, PasswordLinkDto, Permission, Role, StaffMemberDto } from "@/api/schema";
import { permissionValues } from "@/api/schema";
import { PasswordLinkNotice } from "@/components/app/password-link-notice";
import { useSession } from "@/components/app/session-context";
import { StaffAccessLogList, StaffStatusControl, StaffStatusNote } from "@/components/app/staff-status";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { permissionLabel, roleLabel } from "@/lib/labels";
import { assignableRoles, canManageStaff, grantablePermissions } from "@/lib/staff-access";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Checkbox, Field, Input, Select } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, Card, PageHeader, Section } from "@/components/ui/layout";
import { Sheet } from "@/components/ui/sheet";

/** Sınıf ataması anlamlı olan roller. */
const GROUP_ROLES: Role[] = ["TEACHER", "DRIVER"];

const staffKey = ["staff"] as const;
const accessLogKey = ["staff-access-log"] as const;

/** Ekranı açan kişinin personel yönetimi yetkisi: rolü ve izinleri (kurallar lib/staff-access.ts). */
interface Manager {
  role: Role;
  permissions: readonly Permission[];
}

/**
 * Personel ve izin yönetimi. "Personel yönetimi" izni olan görür (yönetici varsayılan olarak sahiptir).
 * Yeni hesap açılınca şifre belirleme linki döner; link kişiye elle iletilir. Rol değişince ya da kişi
 * sistemden çıkarılınca açık oturumları hemen düşer. Her yetki değişikliği değişiklik kaydına düşer.
 */
export function StaffScreen() {
  const { me, timeZone } = useSession();
  const manager: Manager = { role: me.user.role, permissions: me.user.permissions ?? [] };
  const query = useQuery({ queryKey: staffKey, queryFn: () => unwrap(api.GET("/api/staff")) });
  const [link, setLink] = useState<{ link: PasswordLinkDto; recipient: string } | null>(null);
  const [editing, setEditing] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const editingMember = query.data?.find((m) => m.id === editing);

  return (
    <>
      <PageHeader
        title="Personel"
        description="Öğretmen, personel ve servis hesapları; izinler ve sınıflar."
        color={moduleColor("users")}
        actions={<BarButton icon="plus" label="Yeni personel" onClick={() => setAdding(true)} />}
      />
      {link && <PasswordLinkNotice link={link.link} recipient={link.recipient} timeZone={timeZone} />}
      <QueryView query={query}>
        {(staff) =>
          staff.length === 0 ? (
            <Empty>Henüz personel yok.</Empty>
          ) : (
            <ul className="list">
              {staff.map((member) => (
                <li key={member.id}>
                  <StaffRow
                    member={member}
                    groups={me.groups}
                    timeZone={timeZone}
                    isSelf={member.id === me.user.id}
                    manageable={canManageStaff(manager.role, member.role)}
                    onEdit={() => setEditing(member.id)}
                    onLink={(l) => setLink({ link: l, recipient: member.displayName })}
                  />
                </li>
              ))}
            </ul>
          )
        }
      </QueryView>
      <Section title="Değişiklik kaydı">
        <AccessLog timeZone={timeZone} />
      </Section>
      <Sheet open={adding} onClose={() => setAdding(false)} title="Yeni personel">
        <NewStaff
          manager={manager}
          groups={me.groups}
          onCreated={(l, name) => {
            setLink({ link: l, recipient: name });
            setAdding(false);
          }}
        />
      </Sheet>
      <Sheet open={!!editingMember} onClose={() => setEditing(null)} title={editingMember ? `${editingMember.displayName} · düzenle` : undefined}>
        {editingMember && <StaffEditor key={editingMember.id} member={editingMember} manager={manager} groups={me.groups} onDone={() => setEditing(null)} />}
      </Sheet>
    </>
  );
}

function StaffRow(props: {
  member: StaffMemberDto;
  groups: GroupDto[];
  timeZone: string;
  isSelf: boolean;
  manageable: boolean;
  onEdit: () => void;
  onLink: (link: PasswordLinkDto) => void;
}) {
  const { member, groups, timeZone } = props;
  const queryClient = useQueryClient();
  const reset = useMutation({
    mutationFn: () => unwrap(api.POST("/api/staff/{userId}/password-reset", { params: { path: { userId: member.id } }, body: {} })),
    onSuccess: props.onLink,
  });
  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: staffKey });
    void queryClient.invalidateQueries({ queryKey: accessLogKey });
  };
  const deactivate = useMutation({
    mutationFn: (reason: string | null) => unwrap(api.POST("/api/staff/{userId}/deactivate", { params: { path: { userId: member.id } }, body: { reason } })),
    onSuccess: refresh,
  });
  const reactivate = useMutation({
    mutationFn: () => unwrap(api.POST("/api/staff/{userId}/reactivate", { params: { path: { userId: member.id } }, body: {} })),
    onSuccess: refresh,
  });
  const groupNames = groups.filter((g) => member.groupIds.includes(g.id)).map((g) => g.name);

  return (
    <Card>
      <div className="row" style={{ gap: 12, alignItems: "flex-start", flexWrap: "nowrap" }}>
        <span className="sb-avatar" aria-hidden>
          {member.displayName.slice(0, 1)}
        </span>
        <span className="grid min-w-0 flex-1 gap-1">
          <b style={{ fontFamily: "var(--fh)", fontSize: 16 }}>
            {member.displayName} {props.isSelf && <small className="muted">(siz)</small>}
          </b>
          <small className="muted">{[member.email, member.phone].filter(Boolean).join(" · ")}</small>
          <span className="role-r">
            <Badge tone={member.role === "ADMIN" ? "success" : "brand"}>{roleLabel[member.role]}</Badge>
            {!member.active && <Badge tone="danger">Sistemden çıkarıldı</Badge>}
            {!member.passwordSet && member.active && <Badge tone="warning">Şifre belirlemedi</Badge>}
            {member.grantedPermissions.map((p) => (
              <Badge key={p}>{permissionLabel[p]}</Badge>
            ))}
            {groupNames.map((n) => (
              <Badge key={n}>{n}</Badge>
            ))}
          </span>
          <small className="note">Son giriş: {member.lastLoginAt ? formatDateTime(member.lastLoginAt, timeZone) : "hiç girmedi"}</small>
          {member.lastStatusChange && <StaffStatusNote change={member.lastStatusChange} timeZone={timeZone} />}
        </span>
      </div>
      {props.manageable ? (
        member.active && (
          <div className="btns">
            <Button size="sm" variant="secondary" icon="edit" onClick={props.onEdit}>
              Düzenle
            </Button>
            <Button size="sm" variant="neutral" icon="lock" busy={reset.isPending} onClick={() => reset.mutate()}>
              Şifre linki
            </Button>
          </div>
        )
      ) : (
        <p className="note">Yönetici hesabını yalnızca yönetici değiştirebilir.</p>
      )}
      {props.manageable && !props.isSelf && (
        <div className="btns">
          <StaffStatusControl
            name={member.displayName}
            active={member.active}
            busy={deactivate.isPending || reactivate.isPending}
            error={deactivate.error ?? reactivate.error}
            onDeactivate={(reason) => deactivate.mutate(reason)}
            onReactivate={() => reactivate.mutate()}
          />
        </div>
      )}
      {reset.isError && <ErrorNotice error={reset.error} />}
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

/**
 * Rol, izin ve sınıf alanları. Yalnızca açanın atayabileceği roller ve verebileceği izinler seçilebilir;
 * veremediği bir izin kişide zaten varsa işaretli ve kilitli görünür (sunucu da onu olduğu gibi bırakır).
 */
function StaffFields({ draft, setDraft, groups, manager }: { draft: StaffDraft; setDraft: (d: StaffDraft) => void; groups: GroupDto[]; manager: Manager }) {
  const roles = assignableRoles(manager.role);
  const grantable = grantablePermissions(manager.role, manager.permissions);
  const toggle = <T,>(list: T[], value: T) => (list.includes(value) ? list.filter((v) => v !== value) : [...list, value]);
  return (
    <>
      <div className="grid gap-[14px]">
        <Field label="Ad soyad">
          {(id) => <Input id={id} required value={draft.displayName} onChange={(e) => setDraft({ ...draft, displayName: e.target.value })} />}
        </Field>
        <Field label="Rol">
          {(id) => (
            <Select id={id} value={draft.role} onChange={(e) => setDraft({ ...draft, role: e.target.value as Role })}>
              {(roles.includes(draft.role) ? roles : [draft.role, ...roles]).map((r) => (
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
          <legend className="lbl mb-2">İzinler</legend>
          <div className="grid gap-2 sm:grid-cols-2">
            {permissionValues.map((p) => (
              <div key={p} className="opt">
                <Checkbox
                  label={permissionLabel[p]}
                  checked={draft.permissions.includes(p)}
                  disabled={!grantable.includes(p)}
                  onChange={() => setDraft({ ...draft, permissions: toggle(draft.permissions, p) })}
                />
              </div>
            ))}
          </div>
        </fieldset>
      )}
      {GROUP_ROLES.includes(draft.role) && (
        <fieldset>
          <legend className="lbl mb-2">Sınıflar</legend>
          <div className="grid gap-2 sm:grid-cols-2">
            {groups.map((g) => (
              <div key={g.id} className="opt">
                <Checkbox label={g.name} checked={draft.groupIds.includes(g.id)} onChange={() => setDraft({ ...draft, groupIds: toggle(draft.groupIds, g.id) })} />
              </div>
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

function NewStaff({ manager, groups, onCreated }: { manager: Manager; groups: GroupDto[]; onCreated: (link: PasswordLinkDto, name: string) => void }) {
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
      void queryClient.invalidateQueries({ queryKey: accessLogKey });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };
  return (
    <form onSubmit={submit} className="grid gap-[14px]">
      <Field label="E-posta" hint="Kişi bu e-postayla girer. Şifreyi kendisi, size verilecek linkle belirler.">
        {(id) => <Input id={id} type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />}
      </Field>
      <StaffFields draft={draft} setDraft={setDraft} groups={groups} manager={manager} />
      {create.isError && <ErrorNotice error={create.error} />}
      <Button type="submit" icon="send" fill busy={create.isPending}>
        Hesabı aç
      </Button>
    </form>
  );
}

function StaffEditor({ member, manager, groups, onDone }: { member: StaffMemberDto; manager: Manager; groups: GroupDto[]; onDone: () => void }) {
  const queryClient = useQueryClient();
  const [draft, setDraft] = useState<StaffDraft>({
    displayName: member.displayName,
    role: member.role,
    phone: member.phone ?? "",
    permissions: member.grantedPermissions,
    groupIds: member.groupIds,
  });
  const save = useMutation({
    mutationFn: () => unwrap(api.PUT("/api/staff/{userId}", { params: { path: { userId: member.id } }, body: cleaned(draft) })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: staffKey });
      void queryClient.invalidateQueries({ queryKey: accessLogKey });
      onDone();
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    save.mutate();
  };
  return (
    <form onSubmit={submit} className="grid gap-[14px]">
      <StaffFields draft={draft} setDraft={setDraft} groups={groups} manager={manager} />
      {save.isError && <ErrorNotice error={save.error} />}
      {save.isSuccess && <SuccessNotice>Kaydedildi.</SuccessNotice>}
      <Button type="submit" fill busy={save.isPending}>
        Kaydet
      </Button>
      <Button variant="ghost" fill onClick={onDone}>
        Vazgeç
      </Button>
    </form>
  );
}

/** Yetki değişiklik kaydı: hesap açma, rol, izin, sistemden çıkarma ve geri açma; kim, kime, ne zaman. */
function AccessLog({ timeZone }: { timeZone: string }) {
  const query = useQuery({ queryKey: accessLogKey, queryFn: () => unwrap(api.GET("/api/staff/access-log")) });
  return (
    <Card>
      <QueryView query={query}>{(events) => <StaffAccessLogList events={events} timeZone={timeZone} />}</QueryView>
    </Card>
  );
}
