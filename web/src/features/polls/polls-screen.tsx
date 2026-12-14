"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { useOwnAddAction } from "@/components/app/add-action";
import type { PollDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { AudienceSelect, useDefaultAudience } from "@/features/community/audience-select";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime, zonedLocalToInstant } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Input, Switch } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, PageHeader } from "@/components/ui/layout";
import { Sheet } from "@/components/ui/sheet";

const key = ["polls"] as const;

export function PollsScreen() {
  const { viewer } = useSession();
  const [composing, setComposing] = useState(false);
  const query = useQuery({ queryKey: key, queryFn: () => unwrap(api.GET("/api/polls")) });
  const canCreate = can(viewer, "POST /api/polls");
  // Ekranın kendi ekleme düğmesi var: kabuğun hızlı işlem düğmesi gizlenir (bir ekranda iki "+" olmaz).
  useOwnAddAction(canCreate);
  return (
    <>
      <PageHeader
        title="Anketler"
        color={moduleColor("poll")}
        actions={canCreate && <BarButton icon="plus" label="Yeni anket" onClick={() => setComposing(true)} />}
      />
      <QueryView query={query}>
        {(polls) =>
          polls.length === 0 ? (
            <Empty>Henüz anket yok.</Empty>
          ) : (
            <ul className="list" style={{ gap: 16 }}>
              {polls.map((p) => (
                <li key={p.id}>
                  <PollCard poll={p} />
                </li>
              ))}
            </ul>
          )
        }
      </QueryView>
      {canCreate && (
        <Sheet open={composing} onClose={() => setComposing(false)} title="Yeni anket">
          <PollForm onDone={() => setComposing(false)} />
        </Sheet>
      )}
    </>
  );
}

/** Prototipteki soru kartı (`.card.q`): üstte tür satırı, soru, `.opt` seçenekleri ya da `.bars` sonuçları. */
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
    <section className="card q">
      <div className="row between">
        <span className="qn">{poll.multipleChoice ? "Birden çok seçim" : "Tek seçim"}</span>
        {closed ? <Badge>Kapandı</Badge> : poll.closesAt && <Badge tone="warning">Son: {formatDateTime(poll.closesAt, timeZone)}</Badge>}
      </div>
      <h3>{poll.question}</h3>
      {canVote ? (
        <ul className="list">
          {poll.options.map((o) => {
            const share = poll.totalVoters > 0 ? Math.round((o.votes / poll.totalVoters) * 100) : 0;
            return (
              <li key={o.id} className="opt">
                <label className={poll.multipleChoice ? "ck" : "rd"}>
                  <input
                    type={poll.multipleChoice ? "checkbox" : "radio"}
                    name={`poll-${poll.id}`}
                    checked={selected.includes(o.id)}
                    onChange={() => toggle(o.id)}
                  />
                  <span className="bx" aria-hidden>
                    {poll.multipleChoice && (
                      <svg viewBox="0 0 24 24">
                        <path d="M5 12.5l4.5 4.5L19 7" />
                      </svg>
                    )}
                  </span>
                  <span className="flex-1">{o.text}</span>
                  {showResults && <span className="muted">%{share}</span>}
                </label>
              </li>
            );
          })}
        </ul>
      ) : (
        <div className="bars">
          {poll.options.map((o) => {
            const share = poll.totalVoters > 0 ? Math.round((o.votes / poll.totalVoters) * 100) : 0;
            return (
              <div key={o.id} className="br">
                <div>
                  <span>{o.text}</span>
                  <span>
                    {o.votes} oy · %{share}
                  </span>
                </div>
                <div className="prog" role="presentation">
                  <i style={{ width: `${share}%` }} />
                </div>
              </div>
            );
          })}
        </div>
      )}
      <p className="note">
        {poll.totalVoters} kişi oy verdi · {poll.createdByName}
      </p>
      {canVote && (
        <Button fill busy={vote.isPending} disabled={selected.length === 0 || !changed} onClick={() => vote.mutate()}>
          {voted ? "Oyumu değiştir" : "Oy ver"}
        </Button>
      )}
      {vote.isError && <ErrorNotice error={vote.error} />}
    </section>
  );
}

function PollForm({ onDone }: { onDone: () => void }) {
  const { timeZone, today } = useSession();
  const queryClient = useQueryClient();
  const [question, setQuestion] = useState("");
  const [options, setOptions] = useState(["", ""]);
  const [multipleChoice, setMultipleChoice] = useState(false);
  // İsteğe bağlı kapanış: gün seçilmezse anket açık kalır; saat seçilmezse gün sonunda kapanır.
  const [closeDate, setCloseDate] = useState("");
  const [closeTime, setCloseTime] = useState("");
  const [groupId, setGroupId] = useState(useDefaultAudience());
  const filled = options.map((o) => o.trim()).filter(Boolean);

  const create = useMutation({
    mutationFn: () =>
      unwrap(
        api.POST("/api/polls", {
          body: { question: question.trim(), options: filled, multipleChoice, groupId, closesAt: closeDate ? zonedLocalToInstant(`${closeDate}T${closeTime || "23:59"}`, timeZone) : null },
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
    <form onSubmit={submit} className="grid gap-3.5">
      <Field label="Soru">{(id) => <Input id={id} required value={question} onChange={(e) => setQuestion(e.target.value)} />}</Field>
      <AudienceSelect value={groupId} onChange={setGroupId} />
      <div className="grid2">
        <Field label="Kapanış (isteğe bağlı)">{(id) => <Input id={id} type="date" min={today} value={closeDate} onChange={(e) => setCloseDate(e.target.value)} />}</Field>
        {closeDate && <Field label="Saat">{(id) => <Input id={id} type="time" value={closeTime} onChange={(e) => setCloseTime(e.target.value)} />}</Field>}
      </div>
      <fieldset className="grid gap-2.5">
        <legend className="lbl mb-2">Seçenekler</legend>
        {options.map((o, i) => (
          <div key={i} className="flex items-center gap-2">
            <div className="flex-1">
              <Field label={`Seçenek ${i + 1}`}>
                {(id) => <Input id={id} value={o} onChange={(e) => setOptions(options.map((x, j) => (j === i ? e.target.value : x)))} />}
              </Field>
            </div>
            {options.length > 2 && (
              <Button variant="ghost" size="sm" icon="trash" aria-label={`Seçenek ${i + 1} sil`} onClick={() => setOptions(options.filter((_, j) => j !== i))} />
            )}
          </div>
        ))}
        <div>
          <Button variant="ghost" size="sm" icon="plus" onClick={() => setOptions([...options, ""])}>
            Seçenek ekle
          </Button>
        </div>
      </fieldset>
      <Switch label="Birden çok seçenek işaretlenebilsin" checked={multipleChoice} onChange={(e) => setMultipleChoice(e.target.checked)} />
      {create.isError && <ErrorNotice error={create.error} />}
      <Button type="submit" fill icon="check" busy={create.isPending} disabled={filled.length < 2}>
        Yayınla
      </Button>
      <Button variant="ghost" fill onClick={onDone}>
        Vazgeç
      </Button>
    </form>
  );
}
