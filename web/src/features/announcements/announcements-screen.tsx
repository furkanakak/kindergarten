"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { useSession } from "@/components/app/session-context";
import { AudienceSelect, useDefaultAudience } from "@/features/community/audience-select";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Input, Textarea } from "@/components/ui/form";
import { Badge, Card, PageHeader } from "@/components/ui/layout";

const key = ["announcements"] as const;

export function AnnouncementsScreen() {
  const { viewer, timeZone } = useSession();
  const [composing, setComposing] = useState(false);
  const query = useQuery({ queryKey: key, queryFn: () => unwrap(api.GET("/api/announcements")) });
  const canCreate = can(viewer, "POST /api/announcements");

  return (
    <>
      <PageHeader title="Duyurular" actions={canCreate && !composing && <Button onClick={() => setComposing(true)}>Yeni duyuru</Button>} />
      {composing && <AnnouncementForm onDone={() => setComposing(false)} />}
      <QueryView query={query}>
        {(items) =>
          items.length === 0 ? (
            <Empty>Henüz duyuru yok.</Empty>
          ) : (
            <ul className="space-y-3">
              {items.map((a) => (
                <li key={a.id}>
                  <Card title={a.title} actions={<Badge tone="brand">{a.groupName ?? "Tüm kurum"}</Badge>}>
                    <p className="text-sm whitespace-pre-line">{a.body}</p>
                    <p className="mt-2 text-xs text-stone-500">
                      {a.createdByName} · {formatDateTime(a.createdAt, timeZone)}
                    </p>
                  </Card>
                </li>
              ))}
            </ul>
          )
        }
      </QueryView>
    </>
  );
}

function AnnouncementForm({ onDone }: { onDone: () => void }) {
  const queryClient = useQueryClient();
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [groupId, setGroupId] = useState(useDefaultAudience());
  const create = useMutation({
    mutationFn: () => unwrap(api.POST("/api/announcements", { body: { title: title.trim(), body: body.trim(), groupId } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: key });
      onDone();
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };

  return (
    <Card title="Yeni duyuru" className="mb-4">
      <form onSubmit={submit} className="space-y-3">
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Başlık">{(id) => <Input id={id} required maxLength={120} value={title} onChange={(e) => setTitle(e.target.value)} />}</Field>
          <AudienceSelect value={groupId} onChange={setGroupId} />
        </div>
        <Field label="Metin">{(id) => <Textarea id={id} required value={body} onChange={(e) => setBody(e.target.value)} />}</Field>
        {create.isError && <ErrorNotice error={create.error} />}
        <div className="flex gap-2">
          <Button type="submit" busy={create.isPending}>
            Yayınla
          </Button>
          <Button variant="ghost" onClick={onDone}>
            Vazgeç
          </Button>
        </div>
      </form>
    </Card>
  );
}
