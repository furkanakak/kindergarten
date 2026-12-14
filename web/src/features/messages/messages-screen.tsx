"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useEffect, useRef, useState, type FormEvent } from "react";
import type { MessageDto, ThreadDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { isGuardian } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { dateIn, formatDate, formatDateTime, formatTime, fullName } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Select, Textarea } from "@/components/ui/form";
import { Badge, Card, PageHeader } from "@/components/ui/layout";

export const threadsKey = ["threads"] as const;
const messagesKey = (threadId: string) => ["thread-messages", threadId] as const;

/** Anlık bildirim (push) gelene kadar açık konuşma bu aralıkla yenilenir. */
const OPEN_THREAD_REFRESH_MS = 15_000;
const MAX_LENGTH = 4000;

/**
 * Öğretmen ↔ veli birebir mesajlaşma. Konuşma bir çocuk ve bir veli içindir; çocuğun sınıfındaki öğretmenler ve
 * yönetici aynı konuşmayı görür (öğretmen değişse de geçmiş kaybolmaz). Veliler arası mesaj yoktur.
 * Seçili konuşma adreste durur (`?k=`), bildirimden ya da çocuk sayfasından doğrudan açılabilir.
 */
export function MessagesScreen() {
  const { viewer } = useSession();
  const guardian = isGuardian(viewer);
  const params = useSearchParams();
  const selected = params.get("k");
  const router = useRouter();
  const pathname = usePathname();
  const select = (id: string) => router.replace(`${pathname}?k=${id}`);

  const threads = useQuery({ queryKey: threadsKey, queryFn: () => unwrap(api.GET("/api/threads")) });

  return (
    <>
      <PageHeader
        title="Mesajlar"
        description={guardian ? "Çocuğunuzun öğretmenleriyle birebir yazışma." : "Sınıfınızdaki çocukların velileriyle birebir yazışma."}
      />
      <div className="grid gap-4 lg:grid-cols-[20rem_1fr]">
        <div className="space-y-4">
          {guardian && <NewThreadForGuardian onOpened={select} />}
          <Card title="Konuşmalar">
            <QueryView query={threads}>
              {(items) =>
                items.length === 0 ? (
                  <Empty>{guardian ? "Henüz mesaj yok. Yukarıdan öğretmene yazabilirsiniz." : "Henüz mesaj yok. Çocuğun sayfasından veliye yazabilirsiniz."}</Empty>
                ) : (
                  <ThreadList threads={items} selected={selected} guardian={guardian} onSelect={select} />
                )
              }
            </QueryView>
          </Card>
        </div>
        {selected ? (
          <Conversation key={selected} threadId={selected} thread={threads.data?.find((t) => t.id === selected)} guardian={guardian} />
        ) : (
          <Card>
            <p className="py-10 text-center text-sm text-stone-500">Bir konuşma seçin.</p>
          </Card>
        )}
      </div>
    </>
  );
}

function ThreadList({ threads, selected, guardian, onSelect }: { threads: ThreadDto[]; selected: string | null; guardian: boolean; onSelect: (id: string) => void }) {
  const { timeZone } = useSession();
  return (
    <ul className="-mx-2 divide-y divide-stone-100">
      {threads.map((t) => (
        <li key={t.id}>
          <button
            type="button"
            onClick={() => onSelect(t.id)}
            aria-current={t.id === selected ? "true" : undefined}
            className={`w-full rounded-lg px-2 py-2 text-left text-sm hover:bg-stone-50 ${t.id === selected ? "bg-stone-100" : ""}`}
          >
            <span className="flex items-center justify-between gap-2">
              <span className="font-medium">{guardian ? t.participantName : `${t.guardianName} · ${t.participantName}`}</span>
              {t.unreadCount > 0 && <Badge tone="warning">{t.unreadCount} yeni</Badge>}
            </span>
            {t.lastMessage && <span className="block truncate text-stone-600">{t.lastMessage}</span>}
            {t.lastMessageAt && <span className="text-xs text-stone-400">{formatDateTime(t.lastMessageAt, timeZone)}</span>}
          </button>
        </li>
      ))}
    </ul>
  );
}

/** Veli, çocuğunu seçip öğretmenlere yazar (konuşma varsa o açılır). */
function NewThreadForGuardian({ onOpened }: { onOpened: (id: string) => void }) {
  const { me } = useSession();
  const [childId, setChildId] = useState(me.children[0]?.id ?? "");
  const open = useOpenThread(onOpened);
  if (me.children.length === 0) return null;
  return (
    <Card title="Öğretmene yaz">
      <div className="flex gap-2">
        {me.children.length > 1 && (
          <Select inline aria-label="Çocuk" value={childId} onChange={(e) => setChildId(e.target.value)}>
            {me.children.map((c) => (
              <option key={c.id} value={c.id}>
                {fullName(c)}
              </option>
            ))}
          </Select>
        )}
        <Button busy={open.isPending} onClick={() => open.mutate({ participantId: childId })}>
          {me.children.length > 1 ? "Yaz" : `${me.children[0].firstName} için yaz`}
        </Button>
      </div>
      {open.isError && <ErrorNotice error={open.error} />}
    </Card>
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

function Conversation({ threadId, thread, guardian }: { threadId: string; thread?: ThreadDto; guardian: boolean }) {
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

  const title = thread ? (guardian ? `${thread.participantName} · öğretmenler` : `${thread.guardianName} · ${thread.participantName}`) : "Konuşma";
  return (
    <Card title={title}>
      <QueryView query={messages}>{(items) => <MessageList messages={items} />}</QueryView>
      <Composer threadId={threadId} />
    </Card>
  );
}

function MessageList({ messages }: { messages: MessageDto[] }) {
  const { me, timeZone } = useSession();
  const end = useRef<HTMLDivElement>(null);
  useEffect(() => end.current?.scrollIntoView({ block: "end" }), [messages.length]);
  if (messages.length === 0) return <p className="py-6 text-center text-sm text-stone-500">İlk mesajı yazın.</p>;
  return (
    <div className="max-h-[60vh] space-y-2 overflow-y-auto pr-1" aria-live="polite">
      {messages.map((m, i) => {
        const day = dateIn(m.createdAt, timeZone);
        const showDay = i === 0 || day !== dateIn(messages[i - 1].createdAt, timeZone);
        const mine = m.senderId === me.user.id;
        return (
          <div key={m.id}>
            {showDay && <p className="my-2 text-center text-xs text-stone-400">{formatDate(day)}</p>}
            <div className={`flex ${mine ? "justify-end" : "justify-start"}`}>
              <div className={`max-w-[80%] rounded-2xl px-3 py-2 text-sm ${mine ? "bg-brand text-white" : "bg-stone-100 text-stone-900"}`}>
                {!mine && <p className="text-xs font-medium opacity-70">{m.senderName}</p>}
                <p className="whitespace-pre-line break-words">{m.body}</p>
                <p className={`text-right text-[0.7rem] ${mine ? "text-white/70" : "text-stone-500"}`}>{formatTime(m.createdAt, timeZone)}</p>
              </div>
            </div>
          </div>
        );
      })}
      <div ref={end} />
    </div>
  );
}

function Composer({ threadId }: { threadId: string }) {
  const queryClient = useQueryClient();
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
    <form onSubmit={submit} className="mt-3 space-y-2 border-t border-stone-100 pt-3">
      <Textarea
        aria-label="Mesaj"
        rows={3}
        maxLength={MAX_LENGTH}
        placeholder="Mesajınızı yazın"
        value={body}
        onChange={(e) => setBody(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) submit(e);
        }}
      />
      {send.isError && <ErrorNotice error={send.error} />}
      <div className="flex items-center justify-between">
        <span className="text-xs text-stone-400">Ctrl + Enter ile gönder</span>
        <Button type="submit" busy={send.isPending} disabled={!body.trim()}>
          Gönder
        </Button>
      </div>
    </form>
  );
}
