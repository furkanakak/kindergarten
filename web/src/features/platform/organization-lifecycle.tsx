"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import type { PlatformOrganizationDto } from "@/api/schema";
import { Button } from "@/components/ui/button";
import { ErrorNotice } from "@/components/ui/feedback";
import { Field, Input, Textarea } from "@/components/ui/form";
import { Card, Detail } from "@/components/ui/layout";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { detailKey, organizationsKey } from "./organizations";
import { PLATFORM_TIME_ZONE, usePlatformSession } from "./platform-shell";

/** Kapatılan kurumun verileri kaç gün sonra silinir (sunucudaki LifecycleRules.GRACE_DAYS). */
export const GRACE_DAYS = 30;

/**
 * Kurumu kapatma, geri açma ve kalıcı silme. Kapatılan kurumda yalnızca kurum yöneticisi girip verileri indirebilir;
 * {@link GRACE_DAYS} gün sonra veriler (medya dahil) kendiliğinden silinir. Hemen silme geri alınamaz; kurumun adı
 * aynen yazılarak onaylanır. Yalnızca platform yöneticisi yapar; her adım değişiklik kaydına düşer.
 */
export function OrganizationLifecycleCard({ organization: o }: { organization: PlatformOrganizationDto }) {
  const { can } = usePlatformSession();
  const closed = o.status === "CANCELLED";
  return (
    <Card title="Kapatma ve silme">
      <div className="grid gap-[18px]">
        {closed ? (
          <dl>
            <Detail label="Kapatıldı">{o.closedAt ? formatDateTime(o.closedAt, PLATFORM_TIME_ZONE) : "—"}</Detail>
            <Detail label="Neden">{o.closedReason ?? "—"}</Detail>
            <Detail label="Kalıcı silinecek">
              {o.deletionDueAt ? <span className="text-[var(--danger-ink)]">{formatDateTime(o.deletionDueAt, PLATFORM_TIME_ZONE)}</span> : "—"}
            </Detail>
          </dl>
        ) : (
          <p className="muted">
            Kapatılan kurumda yalnızca kurum yöneticisi girip verilerini indirebilir. {GRACE_DAYS} gün içinde geri açılmazsa bütün verileri (fotoğraf ve
            videolar dahil) kendiliğinden kalıcı olarak silinir.
          </p>
        )}
        {closed
          ? can("POST /api/platform/organizations/{organizationId}/reopen") && <Reopen organization={o} />
          : can("POST /api/platform/organizations/{organizationId}/close") && <Close organization={o} />}
        {can("POST /api/platform/organizations/{organizationId}/delete") && <DeleteNow organization={o} />}
      </div>
    </Card>
  );
}

function useRefresh(id: string) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: detailKey(id) });
    void queryClient.invalidateQueries({ queryKey: organizationsKey });
  };
}

function Close({ organization: o }: { organization: PlatformOrganizationDto }) {
  const refresh = useRefresh(o.id);
  const [reason, setReason] = useState("");
  const close = useMutation({
    mutationFn: () =>
      unwrap(api.POST("/api/platform/organizations/{organizationId}/close", { params: { path: { organizationId: o.id } }, body: { reason: reason.trim() } })),
    onSuccess: refresh,
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!window.confirm(`${o.name} kapatılacak. Herkesin oturumu kapanır; ${GRACE_DAYS} gün sonra veriler kalıcı silinir. Devam edilsin mi?`)) return;
    close.mutate();
  };
  return (
    <form onSubmit={submit} className="grid gap-[10px]">
      <Field label="Kapatma nedeni" hint="Kurum ayrıldı, sözleşme bitti… Silme kaydında saklanır.">
        {(id) => <Textarea id={id} required maxLength={500} rows={2} value={reason} onChange={(e) => setReason(e.target.value)} />}
      </Field>
      {close.isError && <ErrorNotice error={close.error} />}
      <Button type="submit" variant="dangerOutline" busy={close.isPending} disabled={!reason.trim()}>
        Kurumu kapat
      </Button>
    </form>
  );
}

function Reopen({ organization: o }: { organization: PlatformOrganizationDto }) {
  const refresh = useRefresh(o.id);
  const reopen = useMutation({
    mutationFn: () => unwrap(api.POST("/api/platform/organizations/{organizationId}/reopen", { params: { path: { organizationId: o.id } }, body: {} })),
    onSuccess: refresh,
  });
  return (
    <div className="grid gap-[10px]">
      {reopen.isError && <ErrorNotice error={reopen.error} />}
      <Button variant="secondary" busy={reopen.isPending} onClick={() => reopen.mutate()}>
        Geri aç (aktif)
      </Button>
    </div>
  );
}

function DeleteNow({ organization: o }: { organization: PlatformOrganizationDto }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [open, setOpen] = useState(false);
  const [confirmName, setConfirmName] = useState("");
  const remove = useMutation({
    mutationFn: () =>
      unwrap(api.POST("/api/platform/organizations/{organizationId}/delete", { params: { path: { organizationId: o.id } }, body: { confirmName } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: organizationsKey });
      router.replace("/platform/silme-kayitlari");
    },
  });
  if (!open) {
    return (
      <Button variant="danger" onClick={() => setOpen(true)}>
        Hemen kalıcı sil
      </Button>
    );
  }
  return (
    <form
      className="card flat grid gap-[10px]"
      style={{ background: "color-mix(in srgb,var(--danger) 8%,var(--surface))" }}
      onSubmit={(event) => {
        event.preventDefault();
        remove.mutate();
      }}
    >
      <p style={{ color: "var(--danger-ink)" }}>
        Bu işlem <strong>geri alınamaz</strong>. Kurumun bütün kayıtları, fotoğrafları ve videoları silinir; faturalar yasal saklama için kalır. Onaylamak için kurumun adını
        aynen yazın: <strong>{o.name}</strong>
      </p>
      <Field label="Kurum adı">{(id) => <Input id={id} autoComplete="off" value={confirmName} onChange={(e) => setConfirmName(e.target.value)} />}</Field>
      {remove.isError && <ErrorNotice error={remove.error} />}
      <div className="btns">
        <Button type="submit" variant="danger" busy={remove.isPending} disabled={confirmName.trim() !== o.name}>
          Kalıcı olarak sil
        </Button>
        <Button type="button" variant="ghost" onClick={() => setOpen(false)}>
          Vazgeç
        </Button>
      </div>
    </form>
  );
}
