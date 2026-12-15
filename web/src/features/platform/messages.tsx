"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState, type CSSProperties, type FormEvent } from "react";
import type { PlatformMessageDto, PlatformThreadDto } from "@/api/schema";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Checkbox, Field, Select, Textarea, bareControl } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { BubbleMeta, SeenLine, bubbleStyle, dayBreaks } from "@/features/messages/chat-parts";
import { PLATFORM_TIME_ZONE } from "./platform-shell";

export const platformThreadsKey = ["platform-threads"] as const;
const threadKey = (id: string) => ["platform-thread", id] as const;

/** Açık konuşma bu aralıkla yenilenir (platform tarafına anlık bildirim gitmez). */
const OPEN_THREAD_REFRESH_MS = 15_000;
const LIST_REFRESH_MS = 30_000;
const MAX_LENGTH = 4000;

type Selection = { kind: "thread"; id: string } | { kind: "new" } | null;

/**
 * Platform Yönetimi › Mesajlar: kurum yöneticileriyle (müdür) uygulama içi mesajlaşma. Duyuru değildir: her yöneticiyle
 * ayrı konuşma vardır, yönetici uygulamadan ("Platform · Sistem mesajı") cevap verir, geçmiş burada görünür. Yeni mesaj
 * alıcının telefonuna anlık bildirim olarak gider. Burada yalnızca konuşma ve yöneticinin adı / e-postası vardır.
 */
export function PlatformMessagesScreen() {
  const [selection, setSelection] = useState<Selection>(null);
  const threads = useQuery({
    queryKey: platformThreadsKey,
    queryFn: () => unwrap(api.GET("/api/platform/threads")),
    refetchInterval: LIST_REFRESH_MS,
  });
  const unread = threads.data?.reduce((sum, t) => sum + t.unreadCount, 0) ?? 0;
  return (
    <>
      <PageHeader
        title="Mesajlar"
        description={`Kurum yöneticileriyle konuşmalar; yönetici uygulamada cevap verir.${unread > 0 ? ` ${unread} okunmamış mesaj.` : ""}`}
        color={moduleColor("msg")}
      />
      <div className="grid gap-[18px] lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]">
        <Card
          title="Konuşmalar"
          actions={
            <Button size="sm" icon="plus" onClick={() => setSelection({ kind: "new" })}>
              Yeni mesaj
            </Button>
          }
        >
          <QueryView query={threads}>
            {(items) =>
              items.length === 0 ? (
                <Empty>Henüz konuşma yok. &quot;Yeni mesaj&quot; ile bir kurumun yöneticisine yazın.</Empty>
              ) : (
                <ThreadList threads={items} selectedId={selection?.kind === "thread" ? selection.id : null} onSelect={(id) => setSelection({ kind: "thread", id })} />
              )
            }
          </QueryView>
        </Card>
        {selection?.kind === "thread" && <ThreadView key={selection.id} threadId={selection.id} />}
        {selection?.kind === "new" && (
          <NewMessage
            onSent={(sent) => setSelection(sent.length === 1 ? { kind: "thread", id: sent[0].id } : null)}
            onCancel={() => setSelection(null)}
          />
        )}
      </div>
    </>
  );
}

/** Konuşma satırları: kurum, yönetici, son mesaj, saat ve okunmamış sayısı. */
export function ThreadList({ threads, selectedId, onSelect }: { threads: PlatformThreadDto[]; selectedId: string | null; onSelect: (id: string) => void }) {
  return (
    <ul className="list">
      {threads.map((t) => (
        <li key={t.id}>
          <button
            type="button"
            onClick={() => onSelect(t.id)}
            aria-current={t.id === selectedId ? "true" : undefined}
            className={`tile${t.unreadCount > 0 ? " unread" : ""}`}
            style={{ paddingLeft: 20, outline: t.id === selectedId ? "2px solid var(--brand)" : undefined }}
          >
            <span className="tile-tx min-w-0">
              <b>
                {t.recipientName} · {t.organizationName}
              </b>
              {t.lastMessage && (
                <small className="truncate">
                  {t.lastFromPlatform ? "Siz: " : ""}
                  {t.lastMessage}
                </small>
              )}
            </span>
            <span className="tile-end" style={{ display: "grid", justifyItems: "end", alignSelf: "start", gap: 6 }}>
              {t.lastMessageAt && <small>{formatDateTime(t.lastMessageAt, PLATFORM_TIME_ZONE)}</small>}
              {!t.recipientActive && <Badge tone="warning">Hesap kapalı</Badge>}
              {t.unreadCount > 0 && (
                <span className="badge" style={{ background: "var(--brand)", color: "var(--on-brand)" }}>
                  {t.unreadCount}
                  <span className="sr-only"> okunmamış</span>
                </span>
              )}
            </span>
          </button>
        </li>
      ))}
    </ul>
  );
}

/** Konuşma geçmişi ve cevap alanı. Açık kaldıkça yenilenir; açmak yöneticinin mesajlarını görüldü yapar. */
function ThreadView({ threadId }: { threadId: string }) {
  const queryClient = useQueryClient();
  const detail = useQuery({
    queryKey: threadKey(threadId),
    queryFn: () => unwrap(api.GET("/api/platform/threads/{threadId}", { params: { path: { threadId } } })),
    refetchInterval: OPEN_THREAD_REFRESH_MS,
  });
  // Açmak okunmamışı sıfırlar; listedeki sayaç güncellensin.
  useEffect(() => {
    if (detail.dataUpdatedAt) void queryClient.invalidateQueries({ queryKey: platformThreadsKey });
  }, [detail.dataUpdatedAt, queryClient]);
  return (
    <Card title={detail.data ? `${detail.data.thread.recipientName} · ${detail.data.thread.organizationName}` : "Konuşma"}>
      <QueryView query={detail}>
        {({ thread, messages }) => (
          <div className="grid gap-[14px]">
            {thread.recipientEmail && <p className="note">{thread.recipientEmail}</p>}
            <PlatformMessageList messages={messages} />
            {thread.recipientActive ? (
              <Reply threadId={threadId} />
            ) : (
              <p className="note text-[var(--danger-ink)]" style={{ fontWeight: 700 }}>Bu yöneticinin hesabı kapalı ya da artık yönetici değil; cevap yazılamaz.</p>
            )}
          </div>
        )}
      </QueryView>
    </Card>
  );
}

/**
 * Balonlar: platformun mesajları sağda (ekibin ortak kutusu; yazan çalışanın adı balonda), yöneticininki solda. Gün
 * ayracı, balon saatleri, platform mesajında gönderildi / görüldü işareti ve son platform mesajının altında görülme saati.
 */
export function PlatformMessageList({ messages }: { messages: PlatformMessageDto[] }) {
  const end = useRef<HTMLDivElement>(null);
  useEffect(() => end.current?.scrollIntoView?.({ block: "end" }), [messages.length]);
  if (messages.length === 0) return <p className="note py-6 text-center">Henüz mesaj yok.</p>;
  const breaks = dayBreaks(messages, PLATFORM_TIME_ZONE);
  const lastMine = messages.findLastIndex((m) => m.fromPlatform);
  return (
    <div className="grid gap-2.5" aria-live="polite" style={{ maxHeight: 520, overflowY: "auto" }}>
      {messages.map((m, i) => (
        <div key={m.id} className="grid gap-2.5">
          {breaks.has(i) && <p className="note text-center font-bold">{breaks.get(i)}</p>}
          <div style={bubbleStyle(m.fromPlatform)}>
            <small className="block font-extrabold" style={{ opacity: 0.75 }}>
              {m.senderName}
            </small>
            <p className="whitespace-pre-line break-words">{m.body}</p>
            <BubbleMeta createdAt={m.createdAt} mine={m.fromPlatform} seenAt={m.seenAt} timeZone={PLATFORM_TIME_ZONE} />
          </div>
          {i === lastMine && m.seenAt && <SeenLine seenAt={m.seenAt} timeZone={PLATFORM_TIME_ZONE} />}
        </div>
      ))}
      <div ref={end} />
    </div>
  );
}

function Reply({ threadId }: { threadId: string }) {
  const queryClient = useQueryClient();
  const [body, setBody] = useState("");
  const send = useMutation({
    mutationFn: () =>
      unwrap(api.POST("/api/platform/threads/{threadId}/messages", { params: { path: { threadId } }, body: { body: body.trim() } })),
    onSuccess: () => {
      setBody("");
      void queryClient.invalidateQueries({ queryKey: threadKey(threadId) });
      void queryClient.invalidateQueries({ queryKey: platformThreadsKey });
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (body.trim()) send.mutate();
  };
  return (
    <form onSubmit={submit} className="grid gap-2">
      {send.isError && <ErrorNotice error={send.error} />}
      <div className="row" style={{ gap: 8, flexWrap: "nowrap", alignItems: "end" }}>
        <textarea
          aria-label="Cevap"
          rows={2}
          maxLength={MAX_LENGTH}
          placeholder="Cevabınızı yazın"
          value={body}
          onChange={(e) => setBody(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) submit(e);
          }}
          className={`${bareControl} min-w-0 flex-1 py-3`}
          style={{ resize: "vertical", background: "var(--surface)", boxShadow: "var(--sh)" } as CSSProperties}
        />
        <Button type="submit" icon="send" aria-label="Gönder" busy={send.isPending} disabled={!body.trim()} />
      </div>
    </form>
  );
}

/** Yeni mesaj: kurum seç → yöneticilerden birini ya da birkaçını seç → yaz → gönder (her yöneticiye ayrı konuşma). */
export function NewMessage({ onSent, onCancel }: { onSent: (threads: PlatformThreadDto[]) => void; onCancel: () => void }) {
  const queryClient = useQueryClient();
  const organizations = useQuery({ queryKey: ["platform-organizations", ""], queryFn: () => unwrap(api.GET("/api/platform/organizations")) });
  const [organizationId, setOrganizationId] = useState("");
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [body, setBody] = useState("");
  const recipients = useQuery({
    queryKey: ["platform-message-recipients", organizationId],
    queryFn: () => unwrap(api.GET("/api/platform/organizations/{organizationId}/message-recipients", { params: { path: { organizationId } } })),
    enabled: organizationId !== "",
  });
  const send = useMutation({
    mutationFn: () =>
      unwrap(api.POST("/api/platform/threads", { body: { organizationId, recipientIds: [...selected], body: body.trim() } })),
    onSuccess: (threads) => {
      setBody("");
      setSelected(new Set());
      void queryClient.invalidateQueries({ queryKey: platformThreadsKey });
      onSent(threads);
    },
  });
  const chooseOrganization = (id: string) => {
    setOrganizationId(id);
    setSelected(new Set());
  };
  const toggle = (id: string) =>
    setSelected((current) => {
      const next = new Set(current);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  const canSend = organizationId !== "" && selected.size > 0 && body.trim() !== "";
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (canSend) send.mutate();
  };
  return (
    <Card title="Yeni mesaj">
      <form onSubmit={submit} className="grid gap-[14px]">
        <Field label="Kurum">
          {(id) => (
            <Select id={id} value={organizationId} onChange={(e) => chooseOrganization(e.target.value)}>
              <option value="">Kurum seçin</option>
              {organizations.data?.map((o) => (
                <option key={o.id} value={o.id}>
                  {o.name}
                </option>
              ))}
            </Select>
          )}
        </Field>
        {organizationId !== "" && (
          <fieldset className="grid gap-2">
            <legend className="sb-card-t" style={{ fontSize: 15 }}>
              Kime (kurum yöneticileri)
            </legend>
            <QueryView query={recipients}>
              {(items) =>
                items.length === 0 ? (
                  <p className="note">Bu kurumda hesabı açık yönetici yok.</p>
                ) : (
                  <div className="grid gap-1.5">
                    {items.map((r) => (
                      <Checkbox
                        key={r.id}
                        checked={selected.has(r.id)}
                        onChange={() => toggle(r.id)}
                        label={
                          <>
                            {r.displayName}
                            {r.email && <small className="note"> · {r.email}</small>}
                          </>
                        }
                      />
                    ))}
                  </div>
                )
              }
            </QueryView>
          </fieldset>
        )}
        <Field label="Mesaj" hint={'Her yöneticiye ayrı konuşma olarak, uygulamada "Platform · Sistem mesajı" adıyla ve anlık bildirimle gider.'}>
          {(id) => <Textarea id={id} rows={5} maxLength={MAX_LENGTH} value={body} onChange={(e) => setBody(e.target.value)} />}
        </Field>
        {send.isError && <ErrorNotice error={send.error} />}
        {send.isSuccess && <SuccessNotice>Mesaj gönderildi.</SuccessNotice>}
        <div className="row" style={{ gap: 8 }}>
          <Button type="submit" icon="send" busy={send.isPending} disabled={!canSend}>
            Gönder{selected.size > 1 ? ` (${selected.size} yönetici)` : ""}
          </Button>
          <Button type="button" variant="neutral" onClick={onCancel}>
            Vazgeç
          </Button>
        </div>
      </form>
    </Card>
  );
}
