"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import type { MarkNotificationsReadRequest, NotificationDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { notificationHref } from "@/lib/notification-target";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { PageHeader } from "@/components/ui/layout";

const key = ["notifications"] as const;

/**
 * Uygulama içi bildirimler. Anlık bildirim (FCM) telefon uygulamasındadır; web bu listeyi gösterir.
 * Tıklanan bildirim okundu işaretlenir ve ilgili ekran varsa oraya gidilir.
 */
export function NotificationsScreen() {
  const { timeZone, viewer } = useSession();
  const router = useRouter();
  const queryClient = useQueryClient();
  const query = useQuery({ queryKey: key, queryFn: () => unwrap(api.GET("/api/notifications")) });
  const markRead = useMutation({
    mutationFn: (body: MarkNotificationsReadRequest) => unwrap(api.POST("/api/notifications/read", { body })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: key });
      void queryClient.invalidateQueries({ queryKey: ["me"] });
    },
  });
  const open = (n: NotificationDto) => {
    if (!n.readAt) markRead.mutate({ ids: [n.id] });
    const href = notificationHref(n, viewer);
    if (href) router.push(href);
  };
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
                    disabled={!!n.readAt && !notificationHref(n, viewer)}
                    onClick={() => open(n)}
                    className={`w-full rounded-xl border p-3 text-left ${n.readAt ? "border-stone-200 bg-white" : "border-brand bg-brand-soft"}`}
                  >
                    <p className="flex justify-between gap-2 text-sm font-medium">
                      {n.title}
                      <span className="shrink-0 text-xs font-normal text-stone-500">{formatDateTime(n.createdAt, timeZone)}</span>
                    </p>
                    <p className="text-sm text-stone-700">{n.body}</p>
                    {!n.readAt && <span className="sr-only">Okunmadı</span>}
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
