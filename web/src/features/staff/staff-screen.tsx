"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useState, type CSSProperties, type FormEvent } from "react";
import type { GroupDto, PasswordLinkDto, Permission, Role, StaffMemberDto } from "@/api/schema";
import { permissionValues } from "@/api/schema";
import { PasswordLinkNotice } from "@/components/app/password-link-notice";
import { PhoneField, phoneToSend, type PhoneValue } from "@/components/app/phone-field";
import { useSession } from "@/components/app/session-context";
import { StaffAccessLogList } from "@/components/app/staff-status";
import { api, unwrap } from "@/lib/api/client";
import { permissionLabel, roleLabel } from "@/lib/labels";
import { countryForTimeZone, parsePhone } from "@/lib/phone";
import { assignableRoles, grantablePermissions } from "@/lib/staff-access";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Checkbox, Field, Input, Select } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, Card, PageHeader, Section } from "@/components/ui/layout";
import { Avatar } from "@/components/ui/remote-image";
import { Sheet } from "@/components/ui/sheet";

/** Sınıf ataması anlamlı olan roller. */
const GROUP_ROLES: Role[] = ["TEACHER", "DRIVER"];

export const staffKey = ["staff"] as const;
export const accessLogKey = ["staff-access-log"] as const;

/** Ekranı açan kişinin personel yönetimi yetkisi: rolü ve izinleri (kurallar lib/staff-access.ts). */
export interface Manager {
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
  const [adding, setAdding] = useState(false);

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
            <ul className="list lg:grid-cols-2">
              {staff.map((member) => (
                <li key={member.id}>
                  <StaffRow member={member} isSelf={member.id === me.user.id} selfPhoto={me.user.photoUrl} />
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
    </>
  );
}

/** Liste satırı: yüz, ad, rol ve izin rozetleri, ok. İşlem düğmesi yoktur; dokununca kişinin ayrıntı sayfası açılır. */
function StaffRow({ member, isSelf, selfPhoto }: { member: StaffMemberDto; isSelf: boolean; selfPhoto?: string | null }) {
  return (
    <Link href={`/personel/${member.id}`} className="tile" style={{ "--cx": moduleColor("users"), alignItems: "flex-start" } as CSSProperties}>
      <span className="tile-ic">
        <Avatar name={member.displayName} photoUrl={isSelf ? selfPhoto : null} />
      </span>
      <span className="tile-tx min-w-0 flex-1">
        <b>
          {member.displayName} {isSelf && <small className="muted">(siz)</small>}
        </b>
        <StaffBadges member={member} />
      </span>
      <span className="tile-end">
        <Icon name="chev" />
      </span>
    </Link>
  );
}

/** Rol, durum ve izin rozetleri. */
export function StaffBadges({ member, groups }: { member: StaffMemberDto; groups?: GroupDto[] }) {
  const groupNames = (groups ?? []).filter((g) => member.groupIds.includes(g.id)).map((g) => g.name);
  return (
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
  );
}

interface StaffDraft {
  displayName: string;
  role: Role;
  phone: PhoneValue;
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
        <PhoneField label="Telefon (isteğe bağlı)" value={draft.phone} onChange={(phone) => setDraft({ ...draft, phone })} />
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
    phone: phoneToSend(draft.phone) ?? null,
    permissions: draft.role === "ADMIN" ? [] : draft.permissions,
    groupIds: GROUP_ROLES.includes(draft.role) ? draft.groupIds : [],
  };
}

function NewStaff({ manager, groups, onCreated }: { manager: Manager; groups: GroupDto[]; onCreated: (link: PasswordLinkDto, name: string) => void }) {
  const queryClient = useQueryClient();
  const { me } = useSession();
  const empty: StaffDraft = { displayName: "", role: "TEACHER", phone: { country: countryForTimeZone(me.organization.timezone), national: "" }, permissions: [], groupIds: [] };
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
    if (phoneToSend(draft.phone) === undefined) return; // Geçersiz numaranın hatası alanın altında.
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

export function StaffEditor({ member, manager, groups, onDone }: { member: StaffMemberDto; manager: Manager; groups: GroupDto[]; onDone: () => void }) {
  const queryClient = useQueryClient();
  const { timeZone } = useSession();
  const [draft, setDraft] = useState<StaffDraft>({
    displayName: member.displayName,
    role: member.role,
    phone: parsePhone(member.phone, countryForTimeZone(timeZone)),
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
    if (phoneToSend(draft.phone) === undefined) return;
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
export function AccessLog({ timeZone, userId }: { timeZone: string; userId?: string }) {
  const query = useQuery({ queryKey: accessLogKey, queryFn: () => unwrap(api.GET("/api/staff/access-log")) });
  return (
    <Card>
      <QueryView query={query}>{(events) => <StaffAccessLogList events={userId ? events.filter((e) => e.userId === userId) : events} timeZone={timeZone} />}</QueryView>
    </Card>
  );
}
