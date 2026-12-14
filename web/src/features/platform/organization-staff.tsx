"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { Permission, PlatformStaffMemberDto, Role } from "@/api/schema";
import { permissionValues } from "@/api/schema";
import { StaffAccessLogList, StaffStatusControl, StaffStatusNote } from "@/components/app/staff-status";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { permissionLabel, roleLabel } from "@/lib/labels";
import { STAFF_ROLES } from "@/lib/staff-access";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Checkbox, Field, Input, Select } from "@/components/ui/form";
import { Badge, Card } from "@/components/ui/layout";
import { PLATFORM_TIME_ZONE, usePlatformSession } from "./platform-shell";

const staffKey = (organizationId: string) => ["platform-staff", organizationId] as const;
const logKey = (organizationId: string) => ["platform-staff-log", organizationId] as const;

/**
 * Kurumun öğretmen ve personeli: ad, rol, izinler, son giriş, durum. Çocuk, veli ya da iletişim bilgisi yoktur.
 * Platform yöneticisi kurum içi izin gerekmeden rol ve izin değiştirir, kişiyi sistemden çıkarır ya da geri açar
 * (ör. müdür ayrıldığında ya da kuruma ulaşılamadığında). Kurallar sunucuda: kurumda en az bir yönetici kalır.
 */
export function OrganizationStaffCard({ organizationId }: { organizationId: string }) {
  const { can } = usePlatformSession();
  const query = useQuery({
    queryKey: staffKey(organizationId),
    queryFn: () => unwrap(api.GET("/api/platform/organizations/{organizationId}/staff", { params: { path: { organizationId } } })),
  });
  const editable = can("PUT /api/platform/organizations/{organizationId}/staff/{userId}/access");
  const statusEditable = can("POST /api/platform/organizations/{organizationId}/staff/{userId}/deactivate");
  const [editing, setEditing] = useState<string | null>(null);

  return (
    <Card title="Öğretmen ve personel" className="lg:col-span-2">
      <p className="mb-3 text-sm text-stone-600">
        Kurumda en az bir yönetici kalmalı: müdür ayrıldıysa önce başka birini yönetici yapın, sonra eskisini çıkarın.
        Çıkarılan kişinin oturumları hemen kapanır; hesap silinmez, geri açılabilir.
      </p>
      <QueryView query={query}>
        {(staff) =>
          staff.length === 0 ? (
            <Empty>Personel yok.</Empty>
          ) : (
            <ul className="divide-y divide-stone-100">
              {staff.map((member) => (
                <li key={member.id} className="py-3">
                  {editing === member.id ? (
                    <AccessEditor organizationId={organizationId} member={member} onDone={() => setEditing(null)} />
                  ) : (
                    <StaffLine
                      organizationId={organizationId}
                      member={member}
                      editable={editable}
                      statusEditable={statusEditable}
                      onEdit={() => setEditing(member.id)}
                    />
                  )}
                </li>
              ))}
            </ul>
          )
        }
      </QueryView>
    </Card>
  );
}

function StaffLine(props: { organizationId: string; member: PlatformStaffMemberDto; editable: boolean; statusEditable: boolean; onEdit: () => void }) {
  const { organizationId, member } = props;
  const queryClient = useQueryClient();
  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: staffKey(organizationId) });
    void queryClient.invalidateQueries({ queryKey: logKey(organizationId) });
  };
  const path = { organizationId, userId: member.id };
  const deactivate = useMutation({
    mutationFn: (reason: string | null) => unwrap(api.POST("/api/platform/organizations/{organizationId}/staff/{userId}/deactivate", { params: { path }, body: { reason } })),
    onSuccess: refresh,
  });
  const reactivate = useMutation({
    mutationFn: () => unwrap(api.POST("/api/platform/organizations/{organizationId}/staff/{userId}/reactivate", { params: { path }, body: {} })),
    onSuccess: refresh,
  });

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <div className="min-w-0 space-y-1">
          <p className="font-semibold">{member.displayName}</p>
          <div className="flex flex-wrap gap-1">
            <Badge tone="brand">{roleLabel[member.role]}</Badge>
            {!member.active && <Badge tone="danger">Sistemden çıkarıldı</Badge>}
            {member.active && !member.passwordSet && <Badge tone="warning">Şifre belirlemedi</Badge>}
            {member.role === "ADMIN" ? <Badge>Bütün izinler</Badge> : member.grantedPermissions.map((p) => <Badge key={p}>{permissionLabel[p]}</Badge>)}
          </div>
          <p className="text-xs text-stone-500">
            Son giriş: {member.lastLoginAt ? formatDateTime(member.lastLoginAt, PLATFORM_TIME_ZONE) : "hiç girmedi"}
          </p>
          {member.lastStatusChange && <StaffStatusNote change={member.lastStatusChange} timeZone={PLATFORM_TIME_ZONE} />}
        </div>
        {props.editable && member.active && (
          <Button size="sm" variant="secondary" onClick={props.onEdit}>
            Yetkileri düzenle
          </Button>
        )}
      </div>
      {props.statusEditable && (
        <StaffStatusControl
          name={member.displayName}
          active={member.active}
          busy={deactivate.isPending || reactivate.isPending}
          error={deactivate.error ?? reactivate.error}
          onDeactivate={(reason) => deactivate.mutate(reason)}
          onReactivate={() => reactivate.mutate()}
        />
      )}
    </div>
  );
}

/** Rol ve izinler. Yönetici bütün izinlere sahiptir; izin listesi yalnızca diğer roller için anlamlıdır. */
function AccessEditor({ organizationId, member, onDone }: { organizationId: string; member: PlatformStaffMemberDto; onDone: () => void }) {
  const queryClient = useQueryClient();
  const [role, setRole] = useState<Role>(member.role);
  const [permissions, setPermissions] = useState<Permission[]>(member.grantedPermissions);
  const [reason, setReason] = useState("");
  const save = useMutation({
    mutationFn: () =>
      unwrap(
        api.PUT("/api/platform/organizations/{organizationId}/staff/{userId}/access", {
          params: { path: { organizationId, userId: member.id } },
          body: { role, permissions: role === "ADMIN" ? [] : permissions, reason: reason.trim() || null },
        }),
      ),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: staffKey(organizationId) });
      void queryClient.invalidateQueries({ queryKey: logKey(organizationId) });
      onDone();
    },
  });
  const toggle = (p: Permission) => setPermissions(permissions.includes(p) ? permissions.filter((x) => x !== p) : [...permissions, p]);
  const submit = (event: FormEvent) => {
    event.preventDefault();
    save.mutate();
  };
  return (
    <form onSubmit={submit} className="space-y-3 rounded-lg border border-stone-200 p-3">
      <p className="font-semibold">{member.displayName} · yetkiler</p>
      <Field label="Rol" hint="Rol değişince kişinin açık oturumları kapanır; yeniden girer.">
        {(id) => (
          <Select id={id} value={role} onChange={(e) => setRole(e.target.value as Role)}>
            {STAFF_ROLES.map((r) => (
              <option key={r} value={r}>
                {roleLabel[r]}
              </option>
            ))}
          </Select>
        )}
      </Field>
      {role !== "ADMIN" && (
        <fieldset>
          <legend className="mb-1 text-sm font-medium text-stone-700">İzinler</legend>
          <div className="grid gap-1 sm:grid-cols-3">
            {permissionValues.map((p) => (
              <Checkbox key={p} label={permissionLabel[p]} checked={permissions.includes(p)} onChange={() => toggle(p)} />
            ))}
          </div>
        </fieldset>
      )}
      <Field label="Gerekçe (isteğe bağlı, değişiklik kaydına yazılır)">
        {(id) => <Input id={id} maxLength={300} placeholder="Ör. müdür ayrıldı, kurumun yazılı talebi" value={reason} onChange={(e) => setReason(e.target.value)} />}
      </Field>
      {save.isError && <ErrorNotice error={save.error} />}
      <div className="flex gap-2">
        <Button type="submit" size="sm" busy={save.isPending}>
          Kaydet
        </Button>
        <Button size="sm" variant="ghost" onClick={onDone}>
          Vazgeç
        </Button>
      </div>
    </form>
  );
}

/** Kurumun personel yetki değişiklik kaydı: kim (platform çalışanı ya da kurum personeli), kimin, neyini, ne zaman. */
export function OrganizationStaffLogCard({ organizationId }: { organizationId: string }) {
  const query = useQuery({
    queryKey: logKey(organizationId),
    queryFn: () => unwrap(api.GET("/api/platform/organizations/{organizationId}/staff-log", { params: { path: { organizationId } } })),
  });
  return (
    <Card title="Personel yetki kaydı">
      <QueryView query={query}>{(events) => <StaffAccessLogList events={events} timeZone={PLATFORM_TIME_ZONE} />}</QueryView>
    </Card>
  );
}
