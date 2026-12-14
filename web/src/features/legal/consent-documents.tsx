"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { LegalDocumentDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { consentPurposeLabel, legalKindLabel } from "@/lib/labels";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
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
    <div className="space-y-4">
      <PageHeader
        title={mode === "gate" ? "Devam etmeden önce" : "Gizlilik ve onaylar"}
        description={
          mode === "gate"
            ? "Kişisel verilerin korunması (KVKK) kapsamında aşağıdaki metinleri okuyup kararınızı bildirmeniz gerekiyor."
            : "Verdiğiniz kararlar burada. Açık rızanızı istediğiniz zaman geri alabilir ya da yeniden verebilirsiniz."
        }
      />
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
    </div>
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
    <Card
      title={doc.title}
      actions={
        <div className="flex flex-wrap gap-1">
          <Badge>{legalKindLabel[doc.kind]}</Badge>
          {!isNotice && <Badge tone="brand">{consentPurposeLabel[doc.purpose]}</Badge>}
          <Badge>Sürüm {doc.version}</Badge>
        </div>
      }
    >
      <div className="max-h-72 space-y-3 overflow-y-auto rounded-lg bg-stone-50 p-3 text-sm leading-relaxed">
        {doc.body.split(/\n\s*\n/).map((paragraph, i) => (
          <p key={i} className="whitespace-pre-line">
            {paragraph}
          </p>
        ))}
      </div>
      <div className="mt-3 flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-stone-600" aria-live="polite">
          {decision
            ? `${decision.accepted ? (isNotice ? "Okudunuz" : "Onay verdiniz") : "Onay vermediniz"} · ${formatDateTime(decision.decidedAt, timeZone)}`
            : "Henüz karar vermediniz."}
        </p>
        <div className="flex gap-2">
          {isNotice ? (
            !decision?.accepted && (
              <Button busy={decide.isPending} onClick={() => decide.mutate(true)}>
                Okudum, anladım
              </Button>
            )
          ) : (
            <>
              <Button variant={decision?.accepted === false ? "primary" : "secondary"} busy={decide.isPending && decide.variables === false} disabled={decide.isPending} onClick={() => decide.mutate(false)}>
                Onaylamıyorum
              </Button>
              <Button variant={decision?.accepted === true ? "primary" : "secondary"} busy={decide.isPending && decide.variables === true} disabled={decide.isPending} onClick={() => decide.mutate(true)}>
                Onaylıyorum
              </Button>
            </>
          )}
        </div>
      </div>
      {decide.isError && (
        <div className="mt-3">
          <ErrorNotice error={decide.error} />
        </div>
      )}
    </Card>
  );
}

function GateFooter({ docs }: { docs: LegalDocumentDto[] }) {
  const queryClient = useQueryClient();
  const ready = allRequiredDecided(docs);
  return (
    <div className="flex flex-wrap items-center justify-end gap-3">
      {!ready && <p className="text-sm text-stone-600">Devam etmek için her metne kararınızı bildirin.</p>}
      <Button disabled={!ready} onClick={() => queryClient.invalidateQueries({ queryKey: ["me"] })}>
        Devam et
      </Button>
    </div>
  );
}
