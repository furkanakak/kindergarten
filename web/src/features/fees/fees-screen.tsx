"use client";

import { useQuery } from "@tanstack/react-query";
import { ChildTabs, useSelectedChild } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { isGuardian } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { dateIn, formatDate, formatKurus, fullName } from "@/lib/format";
import { feeStatusLabel } from "@/lib/labels";
import { Empty, QueryView } from "@/components/ui/feedback";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, PageHeader, Section, Tile } from "@/components/ui/layout";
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
  // Başlıkta en yakın vadeli ödenmemiş borç (prototipteki "6.500 ₺ · Aralık · Bekliyor").
  const open = query.data?.filter((c) => c.status !== "PAID").sort((a, b) => a.dueDate.localeCompare(b.dueDate))[0];

  return (
    <>
      <PageHeader
        title="Aidat"
        description={child ? fullName(child) : undefined}
        color={moduleColor("fee")}
        extra={
          (open || children.length > 1) && (
            <>
              {open && (
                <div className="row" style={{ gap: 10 }}>
                  <b style={{ font: "800 30px var(--fh)" }}>{formatKurus(open.amountKurus)}</b>
                  <Badge tone={feeTone[open.status]}>
                    {open.periodName} · {feeStatusLabel[open.status]}
                  </Badge>
                </div>
              )}
              <ChildTabs items={children} value={child?.id} onChange={setChildId} />
            </>
          )
        }
      />
      <div className="card tint">
        <div className="row" style={{ gap: 12 }}>
          <Icon name="fee" size={36} />
          <p style={{ flex: 1 }}>Ödemeler kurumda kaydedilir; ödemenizi yaptıysanız kayıt birkaç gün içinde güncellenir.</p>
        </div>
      </div>
      {child && (
        <QueryView query={query}>
          {(charges) =>
            charges.length === 0 ? (
              <Empty>Kayıtlı aidat yok.</Empty>
            ) : (
              <Section title="Geçmiş">
                <ul className="list">
                  {charges.map((c) => (
                    <li key={c.id}>
                      <Tile
                        icon={c.status === "PAID" ? "okay" : "clock"}
                        color={c.status === "PAID" ? "var(--ok)" : c.status === "OVERDUE" ? "var(--danger)" : "var(--c2)"}
                        title={c.periodName}
                        sub={
                          <>
                            Son ödeme {formatDate(c.dueDate)}
                            {c.paidAt && ` · ödendi ${formatDate(dateIn(c.paidAt, timeZone))}`}
                          </>
                        }
                        end={
                          <span style={{ display: "grid", justifyItems: "end", gap: 4, color: "var(--ink)" }}>
                            <b>{formatKurus(c.amountKurus)}</b>
                            <Badge tone={feeTone[c.status]}>{feeStatusLabel[c.status]}</Badge>
                          </span>
                        }
                      />
                    </li>
                  ))}
                </ul>
              </Section>
            )
          }
        </QueryView>
      )}
    </>
  );
}
