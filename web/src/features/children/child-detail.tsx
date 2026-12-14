"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import type { InviteDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { VaccinationList } from "@/features/vaccination/vaccinations";
import { MedicationForm } from "@/features/medication/medication-form";
import { useOpenThread } from "@/features/messages/messages-screen";
import { MedicationList } from "@/features/medication/medication-screen";
import { ReportFields } from "@/features/today/child-today";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { addDays, formatDate, formatDateTime, fullName } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Badge, Card, Detail, PageHeader } from "@/components/ui/layout";
import { Avatar } from "@/components/ui/remote-image";

const REPORT_HISTORY_DAYS = 14;

export function ChildDetail() {
  const { id } = useParams<{ id: string }>();
  const { viewer } = useSession();
  const query = useQuery({
    queryKey: ["participant", id],
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}", { params: { path: { participantId: id } } })),
  });

  return (
    <QueryView query={query}>
      {({ participant: p, groupName, guardians }) => (
        <>
          <PageHeader title={fullName(p)} description={groupName} actions={<Link href="/cocuklar" className="text-sm text-brand">← Çocuklar</Link>} />
          <div className="grid gap-4 lg:grid-cols-2">
            <Card title="Bilgiler">
              <div className="mb-3 flex items-center gap-3">
                <Avatar name={fullName(p)} photoUrl={p.photoUrl} size="lg" />
                {p.mediaConsent ? <Badge tone="success">Fotoğraf izni var</Badge> : <Badge tone="danger">Fotoğraf izni yok</Badge>}
              </div>
              <dl>
                {p.birthDate && <Detail label="Doğum tarihi">{formatDate(p.birthDate)}</Detail>}
                <Detail label="Alerjiler">{p.allergies ?? "—"}</Detail>
                {p.notes && <Detail label="Notlar">{p.notes}</Detail>}
              </dl>
            </Card>
            <Card title="Veliler">
              {guardians.length === 0 ? (
                <Empty>Henüz bağlı veli yok. Aşağıdan davet bağlantısı oluşturun.</Empty>
              ) : (
                <ul className="divide-y divide-stone-100 text-sm">
                  {guardians.map((g) => (
                    <li key={g.userId} className="flex justify-between py-2">
                      <span>
                        {g.displayName} <span className="text-stone-500">· {g.relation}</span>
                      </span>
                      <span className="flex items-center gap-3">
                        {g.phone && (
                          <a href={`tel:${g.phone.replace(/\s/g, "")}`} className="text-brand">
                            {g.phone}
                          </a>
                        )}
                        {can(viewer, "POST /api/threads") && <MessageGuardianButton participantId={p.id} guardianId={g.userId} />}
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </Card>
            {can(viewer, "GET /api/participants/{participantId}/invites") && <Invites participantId={p.id} />}
            {can(viewer, "GET /api/participants/{participantId}/daily-reports") && <ReportHistory participantId={p.id} />}
            {can(viewer, "GET /api/participants/{participantId}/medications") && (
              <Card title="İlaç talimatları">
                <MedicationList participantId={p.id} />
                {can(viewer, "POST /api/participants/{participantId}/medications") && (
                  <details className="mt-3">
                    <summary className="cursor-pointer text-sm font-medium text-brand">Talimat ekle</summary>
                    <div className="mt-3">
                      <MedicationForm participantId={p.id} />
                    </div>
                  </details>
                )}
              </Card>
            )}
            {can(viewer, "GET /api/participants/{participantId}/vaccinations") && (
              <Card title="Aşı kartı">
                <VaccinationList participantId={p.id} />
              </Card>
            )}
          </div>
        </>
      )}
    </QueryView>
  );
}

function ReportHistory({ participantId }: { participantId: string }) {
  const { today } = useSession();
  const from = addDays(today, -(REPORT_HISTORY_DAYS - 1));
  const query = useQuery({
    queryKey: ["participant-reports", participantId, from, today],
    queryFn: () =>
      unwrap(api.GET("/api/participants/{participantId}/daily-reports", { params: { path: { participantId }, query: { from, to: today } } })),
  });
  return (
    <Card title={`Son ${REPORT_HISTORY_DAYS} günün raporları`}>
      <QueryView query={query}>
        {(reports) => {
          const filled = reports.filter((r) => r.updatedAt);
          return filled.length === 0 ? (
            <Empty>Bu dönemde rapor yok.</Empty>
          ) : (
            <ul className="max-h-96 divide-y divide-stone-100 overflow-y-auto">
              {filled.map((r) => (
                <li key={r.date} className="py-2">
                  <p className="text-sm font-medium">{formatDate(r.date, { weekday: "long", day: "numeric", month: "long" })}</p>
                  <ReportFields fields={r.fields} updatedBy={r.updatedBy} />
                </li>
              ))}
            </ul>
          );
        }}
      </QueryView>
    </Card>
  );
}

function Invites({ participantId }: { participantId: string }) {
  const { viewer, timeZone } = useSession();
  const queryClient = useQueryClient();
  const [relation, setRelation] = useState("");
  const queryKey = ["invites", participantId];
  const invites = useQuery({
    queryKey,
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}/invites", { params: { path: { participantId } } })),
  });
  const create = useMutation({
    mutationFn: () => unwrap(api.POST("/api/invites", { body: { participantId, relation: relation.trim() } })),
    onSuccess: (invite) => {
      setRelation("");
      queryClient.setQueryData<InviteDto[]>(queryKey, (list) => [invite, ...(list ?? [])]);
    },
  });
  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };

  return (
    <Card title="Veli davetleri">
      {can(viewer, "POST /api/invites") && (
        <form onSubmit={submit} className="mb-4 flex items-end gap-2">
          <div className="flex-1">
            <Field label="Yakınlık">{(id) => <Input id={id} required placeholder="ör. Anne" value={relation} onChange={(e) => setRelation(e.target.value)} />}</Field>
          </div>
          <Button type="submit" busy={create.isPending}>
            Davet oluştur
          </Button>
        </form>
      )}
      {create.isError && <ErrorNotice error={create.error} />}
      <QueryView query={invites}>
        {(list) =>
          list.length === 0 ? (
            <Empty>Davet yok.</Empty>
          ) : (
            <ul className="divide-y divide-stone-100 text-sm">
              {list.map((inv) => (
                <li key={inv.code} className="flex flex-wrap items-center justify-between gap-2 py-2">
                  <span>
                    <strong>{inv.relation}</strong> · kod <code>{inv.code}</code>
                    <span className="block text-xs text-stone-500">
                      {inv.usedAt ? `Kullanıldı ${formatDateTime(inv.usedAt, timeZone)}` : `Son geçerlilik ${formatDateTime(inv.expiresAt, timeZone)}`}
                    </span>
                  </span>
                  {!inv.usedAt && <CopyButton text={inv.link} />}
                </li>
              ))}
            </ul>
          )
        }
      </QueryView>
    </Card>
  );
}

function CopyButton({ text }: { text: string }) {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    await navigator.clipboard.writeText(text);
    setCopied(true);
  };
  return (
    <Button size="sm" variant="secondary" onClick={copy} title={text}>
      {copied ? "Kopyalandı" : "Bağlantıyı kopyala"}
    </Button>
  );
}

/** Personel, çocuğun bir velisiyle konuşmayı açar (varsa var olanı) ve mesajlara geçer. */
function MessageGuardianButton({ participantId, guardianId }: { participantId: string; guardianId: string }) {
  const router = useRouter();
  const open = useOpenThread((threadId) => router.push(`/mesajlar?k=${threadId}`));
  return (
    <Button size="sm" variant="secondary" busy={open.isPending} onClick={() => open.mutate({ participantId, guardianId })}>
      Mesaj
    </Button>
  );
}
