"use client";

import { useQuery } from "@tanstack/react-query";
import { ChildTabs, useSelectedChild } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { isGuardian } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { dateIn, formatDate, formatKurus } from "@/lib/format";
import { feeStatusLabel } from "@/lib/labels";
import { Empty, QueryView } from "@/components/ui/feedback";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { FeeManagement } from "./fee-management";
import { feeTone } from "./fee-status";

/** Veli kendi çocuğunun aidatını görür; "aidat" izni olan personel yönetim ekranını görür. */
export function FeesScreen() {
  const { viewer } = useSession();
  return isGuardian(viewer) ? <GuardianFees /> : <FeeManagement />;
}

function GuardianFees() {
  const { timeZone } = useSession();
  const { children, child, setChildId } = useSelectedChild();
  const query = useQuery({
    queryKey: ["participant-fees", child?.id],
    enabled: !!child,
    queryFn: () => unwrap(api.GET("/api/participants/{participantId}/fees", { params: { path: { participantId: child!.id } } })),
  });

  return (
    <>
      <PageHeader title="Aidat" description="Ödemeler kurumda kaydedilir; ödemenizi yaptıysanız kayıt birkaç gün içinde güncellenir." />
      <ChildTabs items={children} value={child?.id} onChange={setChildId} />
      {child && (
        <QueryView query={query}>
          {(charges) =>
            charges.length === 0 ? (
              <Empty>Kayıtlı aidat yok.</Empty>
            ) : (
              <ul className="space-y-3">
                {charges.map((c) => (
                  <li key={c.id}>
                    <Card>
                      <div className="flex flex-wrap items-center justify-between gap-3">
                        <div>
                          <p className="font-medium">{c.periodName}</p>
                          <p className="text-sm text-stone-600">
                            Son ödeme {formatDate(c.dueDate)}
                            {c.paidAt && ` · ödendi ${formatDate(dateIn(c.paidAt, timeZone))}`}
                          </p>
                        </div>
                        <div className="flex items-center gap-3">
                          <span className="text-lg font-semibold">{formatKurus(c.amountKurus)}</span>
                          <Badge tone={feeTone[c.status]}>{feeStatusLabel[c.status]}</Badge>
                        </div>
                      </div>
                    </Card>
                  </li>
                ))}
              </ul>
            )
          }
        </QueryView>
      )}
    </>
  );
}
