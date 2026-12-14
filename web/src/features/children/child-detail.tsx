"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import type { InviteDto, InviteStatus } from "@/api/schema";
import { childFirstNames, inviteMessage, whatsappUrl } from "@/lib/invite-share";
import { enumLabels } from "@/api/labels.generated";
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

/**
 * Velileri davet etme (müdür). Bir çocuğa birden çok veli bağlanabilir: her veliye kendi numarasıyla ayrı davet
 * açılır, her biri kendi hesabıyla aynı uygulamayı kullanır. Link tek kullanımlık ve 14 gün geçerlidir; veli açınca
 * numarasına gelen kodla bağlanır. Link SMS ile gönderilebilir ya da kopyalanıp WhatsApp vb. ile paylaşılabilir.
 */
/**
 * Velileri ekle ve davetleri yönet. Davet kurumdaki veli numarası başınadır: aynı numara kardeşe eklenirse aynı davete
 * eklenir (tek link); veli kurumda zaten bağlıysa link gitmez, veli uygulamada onaylar.
 */
function Invites({ participantId }: { participantId: string }) {
  const { viewer, timeZone, me } = useSession();
  const queryClient = useQueryClient();
  const [relation, setRelation] = useState("");
  const [guardianName, setGuardianName] = useState("");
  const [phone, setPhone] = useState("");
  const [sendSms, setSendSms] = useState(true);
  /** Son işlemin SMS sonucu (oluşturma ya da yeniden gönderme); yalnızca SMS istendiyse gösterilir. */
  const [smsResult, setSmsResult] = useState<boolean | "inApp" | null>(null);
  const queryKey = ["invites", participantId];
  const invites = useQuery({
    queryKey,
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}/invites", { params: { path: { participantId } } })),
  });
  const refresh = () => queryClient.invalidateQueries({ queryKey });
  const create = useMutation({
    mutationFn: () =>
      unwrap(
        api.POST("/api/invites", {
          body: { participantId, relation: relation.trim(), phone: phone.trim(), guardianName: guardianName.trim() || undefined, sendSms },
        }),
      ),
    onSuccess: (invite) => {
      setRelation("");
      setGuardianName("");
      setPhone("");
      setSmsResult(invite.inApp ? "inApp" : sendSms ? (invite.smsSent ?? false) : null);
      void refresh();
    },
  });
  const resend = useMutation({
    mutationFn: (code: string) => unwrap(api.POST("/api/invites/{code}/resend", { params: { path: { code } }, body: { sendSms } })),
    onSuccess: (invite) => {
      setSmsResult(sendSms ? (invite.smsSent ?? false) : null);
      void refresh();
    },
  });
  const cancel = useMutation({
    mutationFn: (code: string) => unwrap(api.POST("/api/invites/{code}/cancel", { params: { path: { code } }, body: {} })),
    onSuccess: refresh,
  });
  const manage = can(viewer, "POST /api/invites");
  const submit = (event: FormEvent) => {
    event.preventDefault();
    create.mutate();
  };

  return (
    <Card title="Veli davetleri">
      {manage && (
        <form onSubmit={submit} className="mb-4 grid gap-2 sm:grid-cols-[1fr_1fr_1fr_auto] sm:items-end">
          <Field label="Yakınlık">{(id) => <Input id={id} required placeholder="ör. Anne" value={relation} onChange={(e) => setRelation(e.target.value)} />}</Field>
          <Field label="Velinin adı">{(id) => <Input id={id} placeholder="isteğe bağlı" value={guardianName} onChange={(e) => setGuardianName(e.target.value)} />}</Field>
          <Field label="Cep numarası">
            {(id) => <Input id={id} required type="tel" inputMode="tel" placeholder="05xx xxx xx xx" value={phone} onChange={(e) => setPhone(e.target.value)} />}
          </Field>
          <Button type="submit" busy={create.isPending}>
            Veli ekle
          </Button>
          <label className="flex items-center gap-2 text-sm sm:col-span-4">
            <input type="checkbox" checked={sendSms} onChange={(e) => setSendSms(e.target.checked)} />
            Linki SMS ile gönder
          </label>
        </form>
      )}
      {[create, resend, cancel].map((m, i) => m.isError && <ErrorNotice key={i} error={m.error} />)}
      {smsResult !== null && (
        <p className="mb-2 text-sm text-stone-600">
          {smsResult === "inApp"
            ? "Veli bu kurumda zaten bağlı: link gönderilmedi, veli uygulamadan onaylayacak."
            : smsResult
              ? "Link velinin numarasına SMS ile gönderildi."
              : "SMS gönderilemedi; linki kopyalayıp ya da WhatsApp ile paylaşın."}
        </p>
      )}
      <QueryView query={invites}>
        {(list) =>
          list.length === 0 ? (
            <Empty>Davet yok.</Empty>
          ) : (
            <ul className="divide-y divide-stone-100 text-sm">
              {list.map((inv) => (
                <InviteRow
                  key={inv.code}
                  invite={inv}
                  participantId={participantId}
                  timeZone={timeZone}
                  manage={manage}
                  message={inviteMessage(me.organization.name, childFirstNames(inv.children), inv.link)}
                  busy={resend.isPending || cancel.isPending}
                  onResend={() => resend.mutate(inv.code)}
                  onCancel={() => cancel.mutate(inv.code)}
                />
              ))}
            </ul>
          )
        }
      </QueryView>
    </Card>
  );
}


const inviteStatusTone = { OPEN: "brand", USED: "success", EXPIRED: "neutral", CANCELED: "neutral" } as const satisfies Record<InviteStatus, string>;

function InviteRow(props: {
  invite: InviteDto;
  participantId: string;
  timeZone: string;
  manage: boolean;
  message: string;
  busy: boolean;
  onResend: () => void;
  onCancel: () => void;
}) {
  const { invite: inv, participantId, timeZone, manage, message, busy, onResend, onCancel } = props;
  const relation = inv.children.find((c) => c.participantId === participantId)?.relation ?? "";
  const siblings = inv.children.filter((c) => c.participantId !== participantId);
  const status = inv.status ?? "OPEN";
  const open = status === "OPEN";
  const share = async () => {
    // Telefonda sistemin paylaş menüsü açılır; desteklemeyen tarayıcıda metin panoya kopyalanır.
    if (navigator.share) await navigator.share({ text: message }).catch(() => undefined);
    else await navigator.clipboard.writeText(message);
  };
  return (
    <li className="flex flex-wrap items-center justify-between gap-2 py-2">
      <span>
        <strong>{relation}</strong>
        {inv.guardianName && <> · {inv.guardianName}</>}
        {inv.phone && <span className="text-stone-600"> · {inv.phone}</span>}
        <span className="ml-2">
          <Badge tone={inviteStatusTone[status]}>{enumLabels.InviteStatus[status]}</Badge>
        </span>
        {siblings.length > 0 && (
          <span className="block text-xs text-stone-600">Aynı davet {childFirstNames(siblings)} için de geçerli.</span>
        )}
        {open && inv.inApp && <span className="block text-xs text-stone-600">Veli bu kurumda bağlı; uygulamadan onaylayacak.</span>}
        {open && !inv.inApp && !inv.requiresPhoneCode && (
          <span className="block text-xs text-amber-700">Bu link kod sorulmadan çocuğu bağlar; yalnızca velinin kendisine gönderin.</span>
        )}
        <span className="block text-xs text-stone-500">
          {inv.usedAt ? `Kabul ${formatDateTime(inv.usedAt, timeZone)}` : `Son geçerlilik ${formatDateTime(inv.expiresAt, timeZone)}`} · kod <code>{inv.code}</code>
        </span>
      </span>
      <span className="flex flex-wrap gap-2">
        {open && !inv.inApp && <CopyButton text={inv.link} />}
        {open && !inv.inApp && (
          <Button size="sm" variant="secondary" onClick={share}>
            Paylaş
          </Button>
        )}
        {open && !inv.inApp && (
          <a
            href={whatsappUrl(inv.phone, message)}
            target="_blank"
            rel="noopener noreferrer"
            className="inline-flex items-center rounded-lg border border-stone-300 bg-white px-3 py-1 text-sm hover:bg-stone-50"
          >
            WhatsApp
          </a>
        )}
        {manage && status !== "USED" && inv.phone && (
          <Button size="sm" variant="ghost" disabled={busy} onClick={onResend}>
            Yeniden gönder
          </Button>
        )}
        {manage && open && (
          <Button size="sm" variant="ghost" disabled={busy} onClick={onCancel}>
            İptal et
          </Button>
        )}
      </span>
    </li>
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
