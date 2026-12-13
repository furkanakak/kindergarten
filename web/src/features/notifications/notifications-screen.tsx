"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { MarkNotificationsReadRequest } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { PageHeader } from "@/components/ui/layout";

const key = ["notifications"] as const;

/**
 * Uygulama içi bildirimler. Anlık bildirim (FCM) telefon uygulamasındadır; web bu listeyi gösterir.
 */
export function NotificationsScreen() {
  const { timeZone } = useSession();
  const queryClient = useQueryClient();
  const query = useQuery({ queryKey: key, queryFn: () => unwrap(api.GET("/api/notifications")) });
  const markRead = useMutation({
    mutationFn: (body: MarkNotificationsReadRequest) => unwrap(api.POST("/api/notifications/read", { body })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: key });
      void queryClient.invalidateQueries({ queryKey: ["me"] });
    },
  });
  const unread = query.data?.filter((n) => !n.readAt).length ?? 0;

  return (
    <>
      <PageHeader
        title="Bildirimler"
        actions={
          unread > 0 && (
            <Button variant="secondary" busy={markRead.isPending} onClick={() => markRead.mutate({ all: true })}>
              Tümünü okundu yap
            </Button>
          )
        }
      />
      {markRead.isError && <ErrorNotice error={markRead.error} />}
      <QueryView query={query}>
        {(items) =>
          items.length === 0 ? (
            <Empty>Bildirim yok.</Empty>
          ) : (
            <ul className="space-y-2">
              {items.map((n) => (
                <li key={n.id}>
                  <button
                    type="button"
                    disabled={!!n.readAt}
                    onClick={() => markRead.mutate({ ids: [n.id] })}
                    className={`w-full rounded-xl border p-3 text-left ${n.readAt ? "border-stone-200 bg-white" : "border-brand bg-brand-soft"}`}
                  >
                    <p className="flex justify-between gap-2 text-sm font-medium">
                      {n.title}
                      <span className="shrink-0 text-xs font-normal text-stone-500">{formatDateTime(n.createdAt, timeZone)}</span>
                    </p>
                    <p className="text-sm text-stone-700">{n.body}</p>
                    {!n.readAt && <span className="sr-only">Okunmadı; okundu işaretlemek için tıklayın</span>}
                  </button>
                </li>
              ))}
            </ul>
          )
        }
      </QueryView>
    </>
  );
}
