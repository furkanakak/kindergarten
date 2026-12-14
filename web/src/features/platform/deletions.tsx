"use client";

import { useQuery } from "@tanstack/react-query";
import { Empty, QueryView } from "@/components/ui/feedback";
import { moduleColor } from "@/components/ui/icon";
import { Badge, PageHeader } from "@/components/ui/layout";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { deletionModeLabel } from "@/lib/labels";
import { PLATFORM_TIME_ZONE } from "./platform-shell";

/** KVKK silme kayıtları: hangi kurumun verisi, ne zaman, kimin kararıyla ve ne kadarı silindi. */
export function DeletionsScreen() {
  const query = useQuery({ queryKey: ["platform-deletions"], queryFn: () => unwrap(api.GET("/api/platform/deletions")) });
  return (
    <>
      <PageHeader
        title="Silme kayıtları"
        description="Kalıcı silinen kurumlar. KVKK gereği silmenin belgesi olarak saklanır; kişisel veri içermez."
        color={moduleColor("lock")}
      />
      <QueryView query={query}>
        {(rows) =>
          rows.length === 0 ? (
            <Empty>Silinen kurum yok.</Empty>
          ) : (
            <div className="card overflow-x-auto p-0">
              <table className="w-full text-left" style={{ fontSize: 14.5 }}>
                <thead className="lbl">
                  <tr>
                    <th className="px-4 py-2.5">Kurum</th>
                    <th className="px-4 py-2.5">Silindi</th>
                    <th className="px-4 py-2.5">Nasıl</th>
                    <th className="px-4 py-2.5">Kapatma</th>
                    <th className="px-4 py-2.5">Silinenler</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[var(--line)]">
                  {rows.map((d) => (
                    <tr key={d.id} className="align-top">
                      <td className="px-4 py-2.5" style={{ fontWeight: 800 }}>{d.organizationName}</td>
                      <td className="px-4 py-2.5 whitespace-nowrap">
                        {formatDateTime(d.deletedAt, PLATFORM_TIME_ZONE)}
                        <p className="note">{d.deletedBy}</p>
                      </td>
                      <td className="px-4 py-2.5">
                        <Badge tone={d.mode === "IMMEDIATE" ? "danger" : "neutral"}>{deletionModeLabel[d.mode]}</Badge>
                      </td>
                      <td className="px-4 py-2.5 muted">
                        {d.closedAt ? formatDateTime(d.closedAt, PLATFORM_TIME_ZONE) : "—"}
                        {d.closedReason && <p className="note">{d.closedReason}</p>}
                      </td>
                      <td className="px-4 py-2.5 muted">{d.summary}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )
        }
      </QueryView>
    </>
  );
}
