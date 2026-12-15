"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useId, useRef, useState, type CSSProperties, type FormEvent } from "react";
import { useOwnAddAction } from "@/components/app/add-action";
import type { MessageDto, ThreadDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { isGuardian } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime, fullName } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { bareControl } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, PageHeader } from "@/components/ui/layout";
import { BubbleMeta, SeenLine, bubbleStyle, dayBreaks } from "./chat-parts";
import { Avatar } from "@/components/ui/remote-image";
import { Sheet } from "@/components/ui/sheet";

export const threadsKey = ["threads"] as const;
const messagesKey = (threadId: string) => ["thread-messages", threadId] as const;

/** Anlık bildirim (push) gelene kadar açık konuşma bu aralıkla yenilenir. */
const OPEN_THREAD_REFRESH_MS = 15_000;
const MAX_LENGTH = 4000;

/** Platform Yönetimi'nin konuşması "Platform · Sistem mesajı"; personel ↔ personel konuşmasında karşıdaki kişi. */
const threadTitle = (t: ThreadDto, guardian: boolean) =>
  t.platform ? "Platform · Sistem mesajı" : t.direct ? (t.peerName ?? "") : guardian ? `${t.participantName} · öğretmenler` : `${t.guardianName} · ${t.participantName}`;

/**
 * Öğretmen ↔ veli birebir mesajlaşma. Konuşma bir çocuk ve bir veli içindir; çocuğun sınıfındaki öğretmenler ve
 * yönetici aynı konuşmayı görür (öğretmen değişse de geçmiş kaybolmaz). Veliler arası mesaj yoktur.
 * Seçili konuşma adreste durur (`?k=`), bildirimden ya da çocuk sayfasından doğrudan açılabilir.
 * Prototipteki gibi önce konuşma listesi, seçilince sohbet ekranı (balonlar, altta sabit yazma alanı) görünür.
 */
export function MessagesScreen() {
  const { viewer, me } = useSession();
  const guardian = isGuardian(viewer);
  const params = useSearchParams();
  const selected = params.get("k");
  const router = useRouter();
  const pathname = usePathname();
  const select = (id: string) => router.replace(`${pathname}?k=${id}`);
  const [composing, setComposing] = useState(false);

  const threads = useQuery({ queryKey: threadsKey, queryFn: () => unwrap(api.GET("/api/threads")) });
  const thread = selected ? threads.data?.find((t) => t.id === selected) : undefined;
  const canStart = guardian && me.children.length > 0;
  // Kendi ekleme düğmesi (öğretmene yaz) ya da altta sabit yazma alanı var: kabuğun hızlı işlem düğmesi gizlenir.
  useOwnAddAction(canStart || !!selected);

  return (
    <>
      <PageHeader
        title={selected ? (thread ? threadTitle(thread, guardian) : "Konuşma") : "Mesajlar"}
        description={
          selected ? "Mesajlar" : guardian ? "Çocuğunuzun öğretmenleriyle birebir yazışma." : "Sınıfınızdaki çocukların velileriyle birebir yazışma."
        }
        color={moduleColor("msg")}
        actions={
          selected ? (
            <BarButton icon="back" label="Konuşmalar" onClick={() => router.replace(pathname)} />
          ) : (
            canStart && <BarButton icon="plus" label="Öğretmene yaz" onClick={() => setComposing(true)} />
          )
        }
      />
      {selected ? (
        <Conversation key={selected} threadId={selected} />
      ) : (
        <QueryView query={threads}>
          {(items) =>
            items.length === 0 ? (
              <Empty>{guardian ? "Henüz mesaj yok. Yukarıdan öğretmene yazabilirsiniz." : "Henüz mesaj yok. Çocuğun sayfasından veliye yazabilirsiniz."}</Empty>
            ) : (
              <ThreadList threads={items} guardian={guardian} onSelect={select} />
            )
          }
        </QueryView>
      )}
      {canStart && (
        <Sheet open={composing} onClose={() => setComposing(false)} title="Öğretmene yaz">
          <NewThreadForGuardian
            onOpened={(id) => {
              setComposing(false);
              select(id);
            }}
          />
        </Sheet>
      )}
    </>
  );
}

/** Konuşma satırları (`.tile`): kişi, son mesaj, saat ve okunmamış sayısı. */
function ThreadList({ threads, guardian, onSelect }: { threads: ThreadDto[]; guardian: boolean; onSelect: (id: string) => void }) {
  const { timeZone } = useSession();
  return (
    <ul className="list">
      {threads.map((t) => {
        const name = guardian && !t.platform && !t.direct ? t.participantName : threadTitle(t, guardian);
        return (
          <li key={t.id}>
            <button type="button" onClick={() => onSelect(t.id)} className={`tile${t.unreadCount > 0 ? " unread" : ""}`} style={{ paddingLeft: 20 }}>
              <Avatar name={t.platform ? "Platform" : t.direct ? (t.peerName ?? "") : guardian ? t.participantName : t.guardianName} />
              <span className="tile-tx min-w-0">
                <b>{name}</b>
                {t.lastMessage && <small className="truncate">{t.lastMessage}</small>}
              </span>
              <span className="tile-end" style={{ display: "grid", justifyItems: "end", alignSelf: "start", gap: 6 }}>
                {t.platform && <Badge tone="brand">Sistem mesajı</Badge>}
                {t.lastMessageAt && <small>{formatDateTime(t.lastMessageAt, timeZone)}</small>}
                {t.unreadCount > 0 && (
                  <span className="badge" style={{ background: "var(--brand)", color: "var(--on-brand)" }}>
                    {t.unreadCount}
                    <span className="sr-only"> yeni</span>
                  </span>
                )}
              </span>
            </button>
          </li>
        );
      })}
    </ul>
  );
}

/** Veli, çocuğunu seçip öğretmenlere yazar (konuşma varsa o açılır). */
function NewThreadForGuardian({ onOpened }: { onOpened: (id: string) => void }) {
  const { me } = useSession();
  const [childId, setChildId] = useState(me.children[0]?.id ?? "");
  const open = useOpenThread(onOpened);
  return (
    <>
      {me.children.length > 1 && (
        <div className="chips" role="group" aria-label="Çocuk">
          {me.children.map((c) => (
            <button key={c.id} type="button" className={`chip${c.id === childId ? " on" : ""}`} aria-pressed={c.id === childId} onClick={() => setChildId(c.id)}>
              {fullName(c)}
            </button>
          ))}
        </div>
      )}
      {open.isError && <ErrorNotice error={open.error} />}
      <Button fill icon="msg" busy={open.isPending} onClick={() => open.mutate({ participantId: childId })}>
        {me.children.length > 1 ? "Yaz" : `${me.children[0].firstName} için yaz`}
      </Button>
    </>
  );
}

/** Konuşmayı açar ya da var olanı getirir. Personel çocuk sayfasından `guardianId` ile çağırır. */
export function useOpenThread(onOpened: (threadId: string) => void) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (body: { participantId: string; guardianId?: string }) => unwrap(api.POST("/api/threads", { body })),
    onSuccess: (thread) => {
      void queryClient.invalidateQueries({ queryKey: threadsKey });
      onOpened(thread.id);
    },
  });
}

function Conversation({ threadId }: { threadId: string }) {
  const queryClient = useQueryClient();
  const messages = useQuery({
    queryKey: messagesKey(threadId),
    queryFn: () => unwrap(api.GET("/api/threads/{threadId}/messages", { params: { path: { threadId } } })),
    refetchInterval: OPEN_THREAD_REFRESH_MS,
  });
  // Mesajları okumak konuşmayı okundu işaretler; listedeki sayaç güncellensin.
  useEffect(() => {
    if (messages.dataUpdatedAt) void queryClient.invalidateQueries({ queryKey: threadsKey });
  }, [messages.dataUpdatedAt, queryClient]);

  return (
    <>
      <QueryView query={messages}>{(items) => <MessageList messages={items} />}</QueryView>
      <Composer threadId={threadId} />
    </>
  );
}

/**
 * Sohbet balonları: kendi mesajın sağda marka renginde, karşı tarafınki solda beyaz. Gün ayracı (Bugün / Dün / tarih),
 * her balonun altında saat, kendi mesajında gönderildi / görüldü işareti ve son kendi mesajının altında görülme saati.
 */
function MessageList({ messages }: { messages: MessageDto[] }) {
  const { me, timeZone } = useSession();
  const end = useRef<HTMLDivElement>(null);
  useEffect(() => end.current?.scrollIntoView({ block: "end" }), [messages.length]);
  if (messages.length === 0) return <p className="note py-6 text-center">İlk mesajı yazın.</p>;
  const breaks = dayBreaks(messages, timeZone);
  const lastMine = messages.findLastIndex((m) => m.senderId === me.user.id);
  return (
    <div className="grid gap-2.5" aria-live="polite">
      {messages.map((m, i) => {
        const mine = m.senderId === me.user.id;
        return (
          <div key={m.id} className="grid gap-2.5">
            {breaks.has(i) && <p className="note text-center font-bold">{breaks.get(i)}</p>}
            <div style={bubbleStyle(mine)}>
              {!mine && (
                <small className="flex items-center gap-1.5 font-extrabold" style={{ opacity: 0.8 }}>
                  {m.senderName}
                  {m.platform && <Badge tone="brand">Sistem mesajı</Badge>}
                </small>
              )}
              <p className="whitespace-pre-line break-words">{m.body}</p>
              <BubbleMeta createdAt={m.createdAt} mine={mine} seenAt={m.seenAt} timeZone={timeZone} />
            </div>
            {i === lastMine && m.seenAt && <SeenLine seenAt={m.seenAt} timeZone={timeZone} />}
          </div>
        );
      })}
      <div ref={end} />
    </div>
  );
}

/** Altta sabit yazma alanı ve yuvarlak gönder düğmesi. Ctrl + Enter da gönderir. */
function Composer({ threadId }: { threadId: string }) {
  const queryClient = useQueryClient();
  const hintId = useId();
  const [body, setBody] = useState("");
  const send = useMutation({
    mutationFn: () => unwrap(api.POST("/api/threads/{threadId}/messages", { params: { path: { threadId } }, body: { body: body.trim() } })),
    onSuccess: (message) => {
      setBody("");
      queryClient.setQueryData<MessageDto[]>(messagesKey(threadId), (old) => [...(old ?? []), message]);
      void queryClient.invalidateQueries({ queryKey: threadsKey });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (body.trim()) send.mutate();
  };
  return (
    // Alt menünün üstünde, cihazın alt güvenli alanı (ana ekran çizgisi) kadar daha yukarıda sabit durur; geniş ekranda alt
    // menü yoktur, yalnızca güvenli alan kadar boşluk kalır.
    <form onSubmit={submit} className="sticky bottom-[calc(96px+env(safe-area-inset-bottom,0px))] z-10 grid gap-2 min-[900px]:bottom-[calc(16px+env(safe-area-inset-bottom,0px))]">
      {send.isError && <ErrorNotice error={send.error} />}
      <div className="row" style={{ gap: 8, flexWrap: "nowrap", alignItems: "end" }}>
        <textarea
          aria-label="Mesaj"
          aria-describedby={hintId}
          rows={1}
          maxLength={MAX_LENGTH}
          placeholder="Mesajınızı yazın"
          value={body}
          onChange={(e) => setBody(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) submit(e);
          }}
          className={`${bareControl} min-w-0 flex-1 py-3`}
          style={{ resize: "none", maxHeight: 160, fieldSizing: "content", background: "var(--surface)", boxShadow: "var(--sh)" } as CSSProperties}
        />
        <Button type="submit" icon="send" aria-label="Gönder" busy={send.isPending} disabled={!body.trim()} />
      </div>
      <span id={hintId} className="sr-only">
        Ctrl + Enter ile gönder
      </span>
    </form>
  );
}
