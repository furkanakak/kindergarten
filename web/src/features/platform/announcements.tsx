"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Field, Input, Select, Textarea } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Card, PageHeader } from "@/components/ui/layout";
import { PLATFORM_TIME_ZONE, usePlatformSession } from "./platform-shell";

const announcementsKey = ["platform-announcements"] as const;

/** Kurum yöneticilerine duyuru (yeni modül, bakım, sözleşme). Veli ve öğretmenlere gitmez. */
export function PlatformAnnouncementsScreen() {
  const { can } = usePlatformSession();
  const query = useQuery({ queryKey: announcementsKey, queryFn: () => unwrap(api.GET("/api/platform/announcements")) });
  return (
    <>
      <PageHeader title="Duyurular" description="Kurum yöneticilerine gider; Kurum Paneli › Kurum ayarları'nda ve bildirim olarak görünür." color={moduleColor("ann")} />
      <div className="grid gap-[18px] lg:grid-cols-2">
        {can("POST /api/platform/announcements") && <NewAnnouncement />}
        <Card title="Gönderilenler">
          <QueryView query={query}>
            {(items) =>
              items.length === 0 ? (
                <Empty>Henüz duyuru yok.</Empty>
              ) : (
                <ul className="list">
                  {items.map((a) => (
                    <li key={a.id} className="grid gap-1 rounded-[16px] bg-[var(--surface2)] p-3">
                      <b style={{ fontFamily: "var(--fh)" }}>{a.title}</b>
                      <p className="note">
                        {a.organizationName ?? "Tüm kurumlar"} · {a.authorName} · {formatDateTime(a.publishedAt, PLATFORM_TIME_ZONE)}
                      </p>
                      <p className="whitespace-pre-line">{a.body}</p>
                    </li>
                  ))}
                </ul>
              )
            }
          </QueryView>
        </Card>
      </div>
    </>
  );
}

function NewAnnouncement() {
  const queryClient = useQueryClient();
  const organizations = useQuery({ queryKey: ["platform-organizations", ""], queryFn: () => unwrap(api.GET("/api/platform/organizations")) });
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [organizationId, setOrganizationId] = useState("");
  const send = useMutation({
    mutationFn: () => unwrap(api.POST("/api/platform/announcements", { body: { title: title.trim(), body: body.trim(), organizationId: organizationId || null } })),
    onSuccess: () => {
      setTitle("");
      setBody("");
      void queryClient.invalidateQueries({ queryKey: announcementsKey });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    const target = organizationId ? organizations.data?.find((o) => o.id === organizationId)?.name : "tüm kurumların";
    if (window.confirm(`Duyuru ${target} yöneticilerine gönderilecek. Gönderilsin mi?`)) send.mutate();
  };
  return (
    <Card title="Yeni duyuru">
      <form onSubmit={submit} className="grid gap-[14px]">
        <Field label="Kime">
          {(id) => (
            <Select id={id} value={organizationId} onChange={(e) => setOrganizationId(e.target.value)}>
              <option value="">Tüm kurumlar</option>
              {organizations.data?.map((o) => (
                <option key={o.id} value={o.id}>
                  {o.name}
                </option>
              ))}
            </Select>
          )}
        </Field>
        <Field label="Başlık">{(id) => <Input id={id} required value={title} onChange={(e) => setTitle(e.target.value)} />}</Field>
        <Field label="Metin">{(id) => <Textarea id={id} required rows={5} value={body} onChange={(e) => setBody(e.target.value)} />}</Field>
        {send.isError && <ErrorNotice error={send.error} />}
        {send.isSuccess && <SuccessNotice>Duyuru gönderildi.</SuccessNotice>}
        <Button type="submit" icon="send" fill busy={send.isPending}>
          Gönder
        </Button>
      </form>
    </Card>
  );
}
