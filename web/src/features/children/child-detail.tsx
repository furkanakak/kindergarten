"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { useOwnAddAction } from "@/components/app/add-action";
import type { InviteDto, InviteStatus } from "@/api/schema";
import { childFirstNames, inviteMessage, whatsappUrl } from "@/lib/invite-share";
import { enumLabels } from "@/api/labels.generated";
import { PhoneField, phoneToSend, useEmptyPhone, type PhoneValue } from "@/components/app/phone-field";
import { useSession } from "@/components/app/session-context";
import { VaccinationList } from "@/features/vaccination/vaccinations";
import { MedicationForm } from "@/features/medication/medication-form";
import { useOpenThread } from "@/features/messages/messages-screen";
import { MedicationList } from "@/features/medication/medication-screen";
import { ReportFields } from "@/features/today/child-today";
import { can, canOpenGuardians } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { addDays, formatDate, formatDateTime, fullName } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Checkbox, Field, Input } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, Card, Detail, PageHeader, Section } from "@/components/ui/layout";
import { Sheet } from "@/components/ui/sheet";
import { Avatar } from "@/components/ui/remote-image";

const REPORT_HISTORY_DAYS = 14;

/** Çocuk ayrıntısı (prototip `kid`): başlıkta fotoğraf ve izin rozeti; bilgiler, veliler, davetler, raporlar, sağlık. */
export function ChildDetail() {
  const { id } = useParams<{ id: string }>();
  const { viewer } = useSession();
  const router = useRouter();
  const [addingMedication, setAddingMedication] = useState(false);
  // Ekranın kendi ekleme düğmesi var: kabuğun hızlı işlem düğmesi gizlenir (bir ekranda iki "+" olmaz).
  useOwnAddAction(can(viewer, "POST /api/participants/{participantId}/medications"));
  const query = useQuery({
    queryKey: ["participant", id],
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}", { params: { path: { participantId: id } } })),
  });
  const back = <BarButton icon="back" label="Çocuklar" onClick={() => router.push("/cocuklar")} />;

  if (!query.data)
    return (
      <>
        <PageHeader title="Çocuk" color={moduleColor("child")} actions={back} />
        <QueryView query={query}>{() => null}</QueryView>
      </>
    );
  const { participant: p, groupName, guardians } = query.data;
  const canAddMedication = can(viewer, "POST /api/participants/{participantId}/medications");
  const canOpenParents = canOpenGuardians(viewer);
  return (
    <>
      <PageHeader
        title={fullName(p)}
        description={groupName}
        color={moduleColor("child")}
        actions={back}
        extra={
          <div className="row" style={{ gap: 12 }}>
            <Avatar name={fullName(p)} photoUrl={p.photoUrl} size="lg" />
            {p.mediaConsent ? <Badge tone="success">Fotoğraf izni var</Badge> : <Badge tone="danger">Fotoğraf izni yok</Badge>}
          </div>
        }
      />
      <div className="grid items-start gap-[18px] lg:grid-cols-2">
        <Card title="Bilgiler">
          <dl>
            {p.birthDate && <Detail label="Doğum tarihi">{formatDate(p.birthDate)}</Detail>}
            <Detail label="Alerjiler">{p.allergies ?? "—"}</Detail>
            {p.notes && <Detail label="Notlar">{p.notes}</Detail>}
          </dl>
        </Card>
        <Section title="Veliler">
          {guardians.length === 0 ? (
            <Empty>Henüz bağlı veli yok. Aşağıdan davet bağlantısı oluşturun.</Empty>
          ) : (
            <ul className="list">
              {guardians.map((g) => (
                <li key={g.userId} className="card row" style={{ display: "flex", gap: 12, flexWrap: "nowrap" }}>
                  <Avatar name={g.displayName} />
                  <span className="min-w-0 flex-1">
                    {canOpenParents ? (
                      <Link href={`/veliler/${g.userId}`} style={{ fontFamily: "var(--fh)", fontWeight: 700 }} className="underline-offset-2 hover:underline">
                        {g.displayName}
                      </Link>
                    ) : (
                      <b style={{ fontFamily: "var(--fh)" }}>{g.displayName}</b>
                    )}
                    <br />
                    <small className="muted">
                      {g.relation}
                      {g.phone && ` · ${g.phone}`}
                    </small>
                  </span>
                  {g.phone && (
                    <a href={`tel:${g.phone.replace(/\s/g, "")}`} className="btn s sm i" aria-label={`${g.displayName} ara`} title={g.phone}>
                      <Icon name="phone" />
                    </a>
                  )}
                  {can(viewer, "POST /api/threads") && <MessageGuardianButton participantId={p.id} guardianId={g.userId} />}
                </li>
              ))}
            </ul>
          )}
        </Section>
        {can(viewer, "GET /api/participants/{participantId}/invites") && <Invites participantId={p.id} />}
        {can(viewer, "GET /api/participants/{participantId}/daily-reports") && <ReportHistory participantId={p.id} />}
        {can(viewer, "GET /api/participants/{participantId}/medications") && (
          <Section
            title="İlaç talimatları"
            action={
              canAddMedication && (
                <Button size="sm" variant="secondary" icon="plus" onClick={() => setAddingMedication(true)}>
                  Talimat ekle
                </Button>
              )
            }
          >
            <MedicationList participantId={p.id} />
          </Section>
        )}
        {can(viewer, "GET /api/participants/{participantId}/vaccinations") && (
          <Card title="Aşı kartı">
            <VaccinationList participantId={p.id} />
          </Card>
        )}
      </div>
      {canAddMedication && (
        <Sheet open={addingMedication} onClose={() => setAddingMedication(false)} title="Talimat ekle">
          <MedicationForm participantId={p.id} onDone={() => setAddingMedication(false)} />
        </Sheet>
      )}
    </>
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
            <ul className="max-h-96 overflow-y-auto">
              {filled.map((r) => (
                <li key={r.date} style={{ padding: "8px 0", borderTop: "1.5px solid var(--line)" }}>
                  <b style={{ fontFamily: "var(--fh)" }}>{formatDate(r.date, { weekday: "long", day: "numeric", month: "long" })}</b>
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
  const emptyPhone = useEmptyPhone();
  const [phone, setPhone] = useState<PhoneValue>(emptyPhone);
  const [tried, setTried] = useState(false);
  const [sendSms, setSendSms] = useState(true);
  const [adding, setAdding] = useState(false);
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
          body: { participantId, relation: relation.trim(), phone: phoneToSend(phone) ?? "", guardianName: guardianName.trim() || undefined, sendSms },
        }),
      ),
    onSuccess: (invite) => {
      setRelation("");
      setGuardianName("");
      setPhone(emptyPhone());
      setTried(false);
      setSmsResult(invite.inApp ? "inApp" : sendSms ? (invite.smsSent ?? false) : null);
      setAdding(false);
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
    setTried(true);
    if (!phoneToSend(phone)) return; // Hata alanın altında yazar.
    create.mutate();
  };

  const smsToggle = <Checkbox label="Linki SMS ile gönder" checked={sendSms} onChange={(e) => setSendSms(e.target.checked)} />;

  return (
    <Section
      title="Veli davetleri"
      action={
        manage && (
          <Button size="sm" variant="secondary" icon="plus" onClick={() => setAdding(true)}>
            Veli ekle
          </Button>
        )
      }
    >
      {manage && smsToggle}
      {[create, resend, cancel].map((m, i) => m.isError && <ErrorNotice key={i} error={m.error} />)}
      {smsResult !== null && (
        <p className="note">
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
            <ul className="list">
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
      {manage && (
        <Sheet open={adding} onClose={() => setAdding(false)} title="Veli ekle">
          <form onSubmit={submit} className="grid gap-3">
            <div className="grid2">
              <Field label="Yakınlık">{(id) => <Input id={id} required placeholder="ör. Anne" value={relation} onChange={(e) => setRelation(e.target.value)} />}</Field>
              <Field label="Velinin adı">{(id) => <Input id={id} placeholder="isteğe bağlı" value={guardianName} onChange={(e) => setGuardianName(e.target.value)} />}</Field>
            </div>
            <PhoneField label="Cep numarası" required value={phone} forceError={tried} onChange={setPhone} />
            {smsToggle}
            {create.isError && <ErrorNotice error={create.error} />}
            <Button type="submit" fill icon="send" busy={create.isPending}>
              Veli ekle
            </Button>
          </form>
        </Sheet>
      )}
    </Section>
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
    <li className="card">
      <div className="row between" style={{ flexWrap: "nowrap", alignItems: "flex-start" }}>
        <span className="min-w-0">
          <b style={{ fontFamily: "var(--fh)" }}>{relation}</b>
          {inv.guardianName && <> · {inv.guardianName}</>}
          {inv.phone && <span className="muted"> · {inv.phone}</span>}
        </span>
        <Badge tone={inviteStatusTone[status]}>{enumLabels.InviteStatus[status]}</Badge>
      </div>
      {siblings.length > 0 && <p className="note">Aynı davet {childFirstNames(siblings)} için de geçerli.</p>}
      {open && inv.inApp && <p className="note">Veli bu kurumda bağlı; uygulamadan onaylayacak.</p>}
      {open && !inv.inApp && !inv.requiresPhoneCode && (
        <p className="note" style={{ color: "color-mix(in srgb, var(--c2) 35%, var(--ink))", fontWeight: 700 }}>
          Bu link kod sorulmadan çocuğu bağlar; yalnızca velinin kendisine gönderin.
        </p>
      )}
      <p className="note">
        {inv.usedAt ? `Kabul ${formatDateTime(inv.usedAt, timeZone)}` : `Son geçerlilik ${formatDateTime(inv.expiresAt, timeZone)}`} · kod <code>{inv.code}</code>
      </p>
      <div className="btns" style={{ gap: 8 }}>
        {open && !inv.inApp && <CopyButton text={inv.link} />}
        {open && !inv.inApp && (
          <Button size="sm" variant="secondary" icon="send" onClick={share}>
            Paylaş
          </Button>
        )}
        {open && !inv.inApp && (
          <a href={whatsappUrl(inv.phone, message)} target="_blank" rel="noopener noreferrer" className="btn g sm">
            <Icon name="msg" />
            <span>WhatsApp</span>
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
      </div>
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
    <Button size="sm" variant="secondary" icon="msg" busy={open.isPending} onClick={() => open.mutate({ participantId, guardianId })}>
      Mesaj
    </Button>
  );
}
