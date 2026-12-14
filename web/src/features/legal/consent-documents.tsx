"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { LegalDocumentDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { consentPurposeLabel, legalKindLabel } from "@/lib/labels";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, PageHeader } from "@/components/ui/layout";
import { allRequiredDecided } from "./consent-rules";

export const legalDocumentsKey = ["legal-documents"] as const;

/**
 * KVKK metinleri ve kullanıcının kararları.
 * - Aydınlatma metni: yalnızca "Okudum, anladım"; onaylanmadan uygulama açılmaz.
 * - Açık rıza: onaylanabilir ya da reddedilebilir; ret de bir karardır, uygulama açılır.
 *
 * `gate`: ilk açılışta zorunlu ekran. `review`: kullanıcı kararlarını sonradan görür ve değiştirir.
 */
export function ConsentDocuments({ mode }: { mode: "gate" | "review" }) {
  const documents = useQuery({ queryKey: legalDocumentsKey, queryFn: () => unwrap(api.GET("/api/legal/documents")) });

  return (
    <>
      <PageHeader title={mode === "gate" ? "Devam etmeden önce" : "Gizlilik ve onaylar"} description="KVKK" color={moduleColor("lock")} />
      <div className="card tint">
        <div className="row" style={{ gap: 12, alignItems: "flex-start" }}>
          <Icon name="lock" size={36} />
          <p style={{ flex: 1 }}>
            {mode === "gate"
              ? "Kişisel verilerin korunması (KVKK) kapsamında aşağıdaki metinleri okuyup kararınızı bildirmeniz gerekiyor."
              : "Verdiğiniz kararlar burada. Açık rızanızı istediğiniz zaman geri alabilir ya da yeniden verebilirsiniz."}
          </p>
        </div>
      </div>
      <QueryView query={documents}>
        {(docs) => (
          <>
            {docs.map((doc) => (
              <LegalDocumentCard key={doc.id} doc={doc} />
            ))}
            {mode === "gate" && <GateFooter docs={docs} />}
          </>
        )}
      </QueryView>
    </>
  );
}

function LegalDocumentCard({ doc }: { doc: LegalDocumentDto }) {
  const { timeZone } = useSession();
  const queryClient = useQueryClient();
  const decide = useMutation({
    mutationFn: (accepted: boolean) => unwrap(api.POST("/api/legal/decisions", { body: { documentId: doc.id, accepted } })),
    onSuccess: (updated) => {
      queryClient.setQueryData<LegalDocumentDto[]>(legalDocumentsKey, (docs) => docs?.map((d) => (d.id === updated.id ? updated : d)));
      // Fotoğraf izni gibi rızaya bağlı bilgiler değişmiş olabilir.
      void queryClient.invalidateQueries({ predicate: (q) => q.queryKey[0] !== legalDocumentsKey[0] });
    },
  });
  const decision = doc.myDecision;
  const isNotice = doc.kind === "PRIVACY_NOTICE";

  return (
    <section className="card">
      <div className="row" style={{ gap: 12, alignItems: "flex-start" }}>
        <Icon name={isNotice ? "doc" : "okay"} size={40} />
        <span style={{ flex: 1, minWidth: 0 }}>
          <h2 className="sb-card-t" style={{ fontSize: 16.5 }}>
            {doc.title}
          </h2>
          <small className="muted" aria-live="polite">
            {decision
              ? `${decision.accepted ? (isNotice ? "Okudunuz" : "Onay verdiniz") : "Onay vermediniz"} · ${formatDateTime(decision.decidedAt, timeZone)}`
              : "Henüz karar vermediniz."}
          </small>
        </span>
        {decision ? (
          <Badge tone={decision.accepted ? "success" : "danger"}>{decision.accepted ? (isNotice ? "Okundu" : "Onaylandı") : "Onaylanmadı"}</Badge>
        ) : (
          <Badge tone="warning">Bekliyor</Badge>
        )}
      </div>
      <div className="role-r">
        <Badge>{legalKindLabel[doc.kind]}</Badge>
        {!isNotice && <Badge tone="brand">{consentPurposeLabel[doc.purpose]}</Badge>}
        <Badge>Sürüm {doc.version}</Badge>
      </div>
      <div className="grid max-h-72 gap-3 overflow-y-auto" style={{ background: "var(--surface2)", borderRadius: 16, padding: 14, fontSize: 14.5, lineHeight: 1.55 }}>
        {doc.body.split(/\n\s*\n/).map((paragraph, i) => (
          <p key={i} className="whitespace-pre-line">
            {paragraph}
          </p>
        ))}
      </div>
      <div className="btns">
        {isNotice ? (
          !decision?.accepted && (
            <Button icon="check" busy={decide.isPending} onClick={() => decide.mutate(true)}>
              Okudum, anladım
            </Button>
          )
        ) : (
          <>
            <Button
              icon="check"
              variant={decision?.accepted === true ? "primary" : "secondary"}
              busy={decide.isPending && decide.variables === true}
              disabled={decide.isPending}
              onClick={() => decide.mutate(true)}
            >
              Onaylıyorum
            </Button>
            <Button
              variant={decision?.accepted === false ? "primary" : "neutral"}
              busy={decide.isPending && decide.variables === false}
              disabled={decide.isPending}
              onClick={() => decide.mutate(false)}
            >
              Onaylamıyorum
            </Button>
          </>
        )}
      </div>
      {decide.isError && <ErrorNotice error={decide.error} />}
    </section>
  );
}

function GateFooter({ docs }: { docs: LegalDocumentDto[] }) {
  const queryClient = useQueryClient();
  const ready = allRequiredDecided(docs);
  return (
    <div className="grid gap-2">
      {!ready && (
        <p className="note" style={{ textAlign: "center" }}>
          Devam etmek için her metne kararınızı bildirin.
        </p>
      )}
      <Button fill icon="rarr" disabled={!ready} onClick={() => queryClient.invalidateQueries({ queryKey: ["me"] })}>
        Devam et
      </Button>
    </div>
  );
}
