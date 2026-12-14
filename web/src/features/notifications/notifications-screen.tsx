"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState, type CSSProperties } from "react";
import type { MarkNotificationsReadRequest, NotificationDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { notificationHref } from "@/lib/notification-target";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Icon, moduleColor, type IconName } from "@/components/ui/icon";
import { PageHeader } from "@/components/ui/layout";

const key = ["notifications"] as const;

/** Bildirim türünün ikonu (rengi modül renginden gelir). */
const TYPE_ICONS: Record<string, IconName> = {
  announcement: "ann",
  event: "event",
  poll: "poll",
  absence: "att",
  medication_added: "med",
  medication_given: "med",
  vaccination_added: "vac",
  handover: "bus",
  media: "gal",
  message: "msg",
  fee_reminder: "fee",
  institution_notice: "gear",
};

/**
 * Uygulama içi bildirimler. Anlık bildirim (FCM) telefon uygulamasındadır; web bu listeyi gösterir.
 * Tıklanan bildirim okundu işaretlenir ve ilgili ekran varsa oraya gidilir.
 */
export function NotificationsScreen() {
  const { timeZone, viewer } = useSession();
  const router = useRouter();
  const queryClient = useQueryClient();
  const [onlyUnread, setOnlyUnread] = useState(false);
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
        color={moduleColor("bell")}
        description={query.data && (unread > 0 ? `${unread} okunmamış` : "Hepsi okundu")}
        extra={
          <div className="chips" role="group" aria-label="Filtre">
            <button type="button" className={`chip${onlyUnread ? "" : " on"}`} aria-pressed={!onlyUnread} onClick={() => setOnlyUnread(false)}>
              Tümü
            </button>
            <button type="button" className={`chip${onlyUnread ? " on" : ""}`} aria-pressed={onlyUnread} onClick={() => setOnlyUnread(true)}>
              Okunmamış
            </button>
          </div>
        }
      />
      {markRead.isError && <ErrorNotice error={markRead.error} />}
      <QueryView query={query}>
        {(all) => {
          const items = onlyUnread ? all.filter((n) => !n.readAt) : all;
          return items.length === 0 ? (
            <Empty>{all.length === 0 ? "Bildirim yok." : "Okunmamış bildirim yok."}</Empty>
          ) : (
            <ul className="list">
              {items.map((n) => {
                const icon = TYPE_ICONS[n.type] ?? "bell";
                return (
                  <li key={n.id}>
                    <button
                      type="button"
                      disabled={!!n.readAt && !notificationHref(n, viewer)}
                      onClick={() => open(n)}
                      className={`tile${n.readAt ? "" : " unread"}`}
                      style={{ "--cx": moduleColor(icon), paddingLeft: 20 } as CSSProperties}
                    >
                      <span className="tile-ic">
                        <Icon name={icon} />
                      </span>
                      <span className="tile-tx">
                        <b style={{ fontSize: 14.5 }}>{n.title}</b>
                        <small className="whitespace-pre-line">{n.body}</small>
                      </span>
                      <span className="tile-end" style={{ alignSelf: "start" }}>
                        <small>{formatDateTime(n.createdAt, timeZone)}</small>
                      </span>
                      {!n.readAt && <span className="sr-only">Okunmadı</span>}
                    </button>
                  </li>
                );
              })}
            </ul>
          );
        }}
      </QueryView>
      {unread > 0 && (
        <Button variant="ghost" fill icon="check" busy={markRead.isPending} onClick={() => markRead.mutate({ all: true })}>
          Tümünü okundu yap
        </Button>
      )}
    </>
  );
}
