"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { useOwnAddAction } from "@/components/app/add-action";
import { useSession } from "@/components/app/session-context";
import { AudienceSelect, useDefaultAudience } from "@/features/community/audience-select";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Input, Textarea } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, PageHeader } from "@/components/ui/layout";
import { Avatar } from "@/components/ui/remote-image";
import { Sheet } from "@/components/ui/sheet";

const key = ["announcements"] as const;

/** Akış kartları (`.card.post`): yazar satırı, başlık ve metin. Yeni duyuru alt sayfada yazılır. */
export function AnnouncementsScreen() {
  const { viewer, timeZone } = useSession();
  const [composing, setComposing] = useState(false);
  const query = useQuery({ queryKey: key, queryFn: () => unwrap(api.GET("/api/announcements")) });
  const canCreate = can(viewer, "POST /api/announcements");
  // Ekranın kendi ekleme düğmesi var: kabuğun hızlı işlem düğmesi gizlenir (bir ekranda iki "+" olmaz).
  useOwnAddAction(canCreate);

  return (
    <>
      <PageHeader
        title="Duyurular"
        color={moduleColor("ann")}
        actions={canCreate && <BarButton icon="plus" label="Yeni duyuru" onClick={() => setComposing(true)} />}
      />
      <QueryView query={query}>
        {(items) =>
          items.length === 0 ? (
            <Empty>Henüz duyuru yok.</Empty>
          ) : (
            <ul className="list" style={{ gap: 16 }}>
              {items.map((a) => (
                <li key={a.id}>
                  <article className="card post">
                    <div className="post-h">
                      <Avatar name={a.createdByName} />
                      <div className="min-w-0 flex-1">
                        <b>{a.createdByName}</b>
                        <small>{formatDateTime(a.createdAt, timeZone)}</small>
                      </div>
                      <Badge tone="brand">{a.groupName ?? "Tüm kurum"}</Badge>
                    </div>
                    <h3 className="px-[14px] pb-1.5">{a.title}</h3>
                    <p className="whitespace-pre-line">{a.body}</p>
                  </article>
                </li>
              ))}
            </ul>
          )
        }
      </QueryView>
      {canCreate && (
        <Sheet open={composing} onClose={() => setComposing(false)} title="Yeni duyuru">
          <AnnouncementForm onDone={() => setComposing(false)} />
        </Sheet>
      )}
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
    <form onSubmit={submit} className="grid gap-3.5">
      <Field label="Başlık">{(id) => <Input id={id} required maxLength={120} value={title} onChange={(e) => setTitle(e.target.value)} />}</Field>
      <Field label="Metin">{(id) => <Textarea id={id} required value={body} onChange={(e) => setBody(e.target.value)} />}</Field>
      <AudienceSelect value={groupId} onChange={setGroupId} />
      {create.isError && <ErrorNotice error={create.error} />}
      <Button type="submit" fill icon="check" busy={create.isPending}>
        Yayınla
      </Button>
      <Button variant="ghost" fill onClick={onDone}>
        Vazgeç
      </Button>
    </form>
  );
}
