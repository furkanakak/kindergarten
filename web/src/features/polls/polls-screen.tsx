"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { PollDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { AudienceSelect, useDefaultAudience } from "@/features/community/audience-select";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime, zonedLocalToInstant } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Checkbox, Field, Input } from "@/components/ui/form";
import { Badge, Card, PageHeader } from "@/components/ui/layout";

const key = ["polls"] as const;

export function PollsScreen() {
  const { viewer } = useSession();
  const [composing, setComposing] = useState(false);
  const query = useQuery({ queryKey: key, queryFn: () => unwrap(api.GET("/api/polls")) });
  return (
    <>
      <PageHeader title="Anketler" actions={can(viewer, "POST /api/polls") && !composing && <Button onClick={() => setComposing(true)}>Yeni anket</Button>} />
      {composing && <PollForm onDone={() => setComposing(false)} />}
      <QueryView query={query}>
        {(polls) =>
          polls.length === 0 ? (
            <Empty>Henüz anket yok.</Empty>
          ) : (
            <ul className="space-y-3">
              {polls.map((p) => (
                <li key={p.id}>
                  <PollCard poll={p} />
                </li>
              ))}
            </ul>
          )
        }
      </QueryView>
    </>
  );
}

function PollCard({ poll }: { poll: PollDto }) {
  const { viewer, timeZone } = useSession();
  const queryClient = useQueryClient();
  const [selected, setSelected] = useState<string[]>(poll.myOptionIds);
  const closed = poll.closesAt != null && new Date(poll.closesAt) <= new Date();
  const canVote = can(viewer, "POST /api/polls/{pollId}/votes") && !closed;
  const voted = poll.myOptionIds.length > 0;
  const changed = selected.slice().sort().join() !== poll.myOptionIds.slice().sort().join();

  const vote = useMutation({
    mutationFn: () => unwrap(api.POST("/api/polls/{pollId}/votes", { params: { path: { pollId: poll.id } }, body: { optionIds: selected } })),
    onSuccess: (updated) => queryClient.setQueryData<PollDto[]>(key, (list) => list?.map((p) => (p.id === updated.id ? updated : p))),
  });

  const toggle = (optionId: string) =>
    setSelected((current) =>
      poll.multipleChoice ? (current.includes(optionId) ? current.filter((id) => id !== optionId) : [...current, optionId]) : [optionId],
    );
  // Velinin oyu sonuçları etkilemesin diye sonuçları oy verdikten sonra gösteririz; personel her zaman görür.
  const showResults = !canVote || voted;

  return (
    <Card
      title={poll.question}
      actions={
        <span className="flex gap-1">
          {poll.multipleChoice && <Badge>Çok seçimli</Badge>}
          {closed ? <Badge>Kapandı</Badge> : poll.closesAt && <Badge tone="warning">Son: {formatDateTime(poll.closesAt, timeZone)}</Badge>}
        </span>
      }
    >
      <ul className="space-y-2">
        {poll.options.map((o) => {
          const share = poll.totalVoters > 0 ? Math.round((o.votes / poll.totalVoters) * 100) : 0;
          const isMine = selected.includes(o.id);
          return (
            <li key={o.id}>
              {canVote ? (
                <label className={`flex cursor-pointer items-center gap-3 rounded-lg border p-2 text-sm ${isMine ? "border-brand bg-brand-soft" : "border-stone-200"}`}>
                  <input
                    type={poll.multipleChoice ? "checkbox" : "radio"}
                    name={`poll-${poll.id}`}
                    checked={isMine}
                    onChange={() => toggle(o.id)}
                    className="accent-[var(--brand)]"
                  />
                  <span className="flex-1">{o.text}</span>
                  {showResults && <span className="text-stone-500">%{share}</span>}
                </label>
              ) : (
                <div className="text-sm">
                  <div className="flex justify-between">
                    <span>{o.text}</span>
                    <span className="text-stone-500">
                      {o.votes} oy · %{share}
                    </span>
                  </div>
                  <div className="mt-1 h-2 rounded-full bg-stone-100" role="presentation">
                    <div className="h-2 rounded-full bg-brand" style={{ width: `${share}%` }} />
                  </div>
                </div>
              )}
            </li>
          );
        })}
      </ul>
      <div className="mt-3 flex flex-wrap items-center justify-between gap-2 text-xs text-stone-500">
        <span>
          {poll.totalVoters} kişi oy verdi · {poll.createdByName}
        </span>
        {canVote && (
          <Button size="sm" busy={vote.isPending} disabled={selected.length === 0 || !changed} onClick={() => vote.mutate()}>
            {voted ? "Oyumu değiştir" : "Oy ver"}
          </Button>
        )}
      </div>
      {vote.isError && (
        <div className="mt-2">
          <ErrorNotice error={vote.error} />
        </div>
      )}
    </Card>
  );
}

function PollForm({ onDone }: { onDone: () => void }) {
  const { timeZone } = useSession();
  const queryClient = useQueryClient();
  const [question, setQuestion] = useState("");
  const [options, setOptions] = useState(["", ""]);
  const [multipleChoice, setMultipleChoice] = useState(false);
  const [closesAt, setClosesAt] = useState("");
  const [groupId, setGroupId] = useState(useDefaultAudience());
  const filled = options.map((o) => o.trim()).filter(Boolean);

  const create = useMutation({
    mutationFn: () =>
      unwrap(
        api.POST("/api/polls", {
          body: { question: question.trim(), options: filled, multipleChoice, groupId, closesAt: closesAt ? zonedLocalToInstant(closesAt, timeZone) : null },
        }),
      ),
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
    <Card title="Yeni anket" className="mb-4">
      <form onSubmit={submit} className="space-y-3">
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Soru">{(id) => <Input id={id} required value={question} onChange={(e) => setQuestion(e.target.value)} />}</Field>
          <AudienceSelect value={groupId} onChange={setGroupId} />
        </div>
        <fieldset className="space-y-2">
          <legend className="text-sm font-medium text-stone-700">Seçenekler</legend>
          {options.map((o, i) => (
            <div key={i} className="flex gap-2">
              <Input aria-label={`Seçenek ${i + 1}`} value={o} onChange={(e) => setOptions(options.map((x, j) => (j === i ? e.target.value : x)))} />
              {options.length > 2 && (
                <Button variant="ghost" size="sm" aria-label={`Seçenek ${i + 1} sil`} onClick={() => setOptions(options.filter((_, j) => j !== i))}>
                  Sil
                </Button>
              )}
            </div>
          ))}
          <Button variant="secondary" size="sm" onClick={() => setOptions([...options, ""])}>
            Seçenek ekle
          </Button>
        </fieldset>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Kapanış (isteğe bağlı)">{(id) => <Input id={id} type="datetime-local" value={closesAt} onChange={(e) => setClosesAt(e.target.value)} />}</Field>
          <div className="flex items-end">
            <Checkbox label="Birden çok seçenek işaretlenebilsin" checked={multipleChoice} onChange={(e) => setMultipleChoice(e.target.checked)} />
          </div>
        </div>
        {create.isError && <ErrorNotice error={create.error} />}
        <div className="flex gap-2">
          <Button type="submit" busy={create.isPending} disabled={filled.length < 2}>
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
