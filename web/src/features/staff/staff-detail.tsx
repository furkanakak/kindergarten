"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useParams, useRouter } from "next/navigation";
import { useState } from "react";
import type { PasswordLinkDto } from "@/api/schema";
import { PasswordLinkNotice } from "@/components/app/password-link-notice";
import { useSession } from "@/components/app/session-context";
import { StaffStatusControl, StaffStatusNote } from "@/components/app/staff-status";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { canManageStaff } from "@/lib/staff-access";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { moduleColor } from "@/components/ui/icon";
import { BarButton, Card, Detail, PageHeader, Section } from "@/components/ui/layout";
import { Avatar } from "@/components/ui/remote-image";
import { Sheet } from "@/components/ui/sheet";
import { AccessLog, accessLogKey, StaffBadges, StaffEditor, staffKey, type Manager } from "./staff-screen";

/**
 * Personelin ayrıntı sayfası: bilgiler, düzenleme ve şifre linki, kişinin değişiklik kaydı; en altta "Sistemden çıkar"
 * (ortada kısa onay, gerekçe isteğe bağlı) ya da "Geri aç". Listede işlem düğmesi yoktur.
 */
export function StaffDetail() {
  const { id } = useParams<{ id: string }>();
  const router = useRouter();
  const { me, timeZone } = useSession();
  const queryClient = useQueryClient();
  const manager: Manager = { role: me.user.role, permissions: me.user.permissions ?? [] };
  const query = useQuery({ queryKey: staffKey, queryFn: () => unwrap(api.GET("/api/staff")) });
  const [editing, setEditing] = useState(false);
  const [link, setLink] = useState<PasswordLinkDto | null>(null);
  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: staffKey });
    void queryClient.invalidateQueries({ queryKey: accessLogKey });
  };
  const reset = useMutation({
    mutationFn: () => unwrap(api.POST("/api/staff/{userId}/password-reset", { params: { path: { userId: id } }, body: {} })),
    onSuccess: setLink,
  });
  const deactivate = useMutation({
    mutationFn: (reason: string | null) => unwrap(api.POST("/api/staff/{userId}/deactivate", { params: { path: { userId: id } }, body: { reason } })),
    onSuccess: refresh,
  });
  const reactivate = useMutation({
    mutationFn: () => unwrap(api.POST("/api/staff/{userId}/reactivate", { params: { path: { userId: id } }, body: {} })),
    onSuccess: refresh,
  });
  const member = query.data?.find((m) => m.id === id);
  const back = <BarButton icon="back" label="Personel" onClick={() => router.push("/personel")} />;

  if (!member)
    return (
      <>
        <PageHeader title="Personel" color={moduleColor("users")} actions={back} />
        <QueryView query={query}>{() => <Empty>Kişi bulunamadı.</Empty>}</QueryView>
      </>
    );

  const isSelf = member.id === me.user.id;
  const manageable = canManageStaff(manager.role, member.role);
  return (
    <>
      <PageHeader
        title={member.displayName}
        color={moduleColor("users")}
        actions={back}
        extra={
          <div className="row" style={{ gap: 12, flexWrap: "nowrap" }}>
            <Avatar name={member.displayName} photoUrl={isSelf ? me.user.photoUrl : null} size="lg" />
            <StaffBadges member={member} groups={me.groups} />
          </div>
        }
      />
      {link && <PasswordLinkNotice link={link} recipient={member.displayName} timeZone={timeZone} />}
      <div className="grid items-start gap-[18px] lg:grid-cols-2">
        <Card title="Bilgiler">
          <dl>
            {member.email && <Detail label="E-posta">{member.email}</Detail>}
            {member.phone && <Detail label="Telefon">{member.phone}</Detail>}
            <Detail label="Son giriş">{member.lastLoginAt ? formatDateTime(member.lastLoginAt, timeZone) : "hiç girmedi"}</Detail>
          </dl>
          {member.lastStatusChange && <StaffStatusNote change={member.lastStatusChange} timeZone={timeZone} />}
          {manageable && member.active && (
            <div className="btns">
              <Button size="sm" variant="secondary" icon="edit" onClick={() => setEditing(true)}>
                Düzenle
              </Button>
              <Button size="sm" variant="neutral" icon="lock" busy={reset.isPending} onClick={() => reset.mutate()}>
                Şifre linki
              </Button>
            </div>
          )}
          {!manageable && <p className="note">Yönetici hesabını yalnızca yönetici değiştirebilir.</p>}
          {reset.isError && <ErrorNotice error={reset.error} />}
        </Card>
        <Section title="Değişiklik kaydı">
          <AccessLog timeZone={timeZone} userId={member.id} />
        </Section>
      </div>
      {manageable && !isSelf && (
        <div className="btns" style={{ marginTop: 24 }}>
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
      <Sheet open={editing} onClose={() => setEditing(false)} title={`${member.displayName} · düzenle`}>
        <StaffEditor key={member.id} member={member} manager={manager} groups={me.groups} onDone={() => setEditing(false)} />
      </Sheet>
    </>
  );
}
