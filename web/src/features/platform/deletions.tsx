"use client";

import { useQuery } from "@tanstack/react-query";
import { Empty, QueryView } from "@/components/ui/feedback";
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
      />
      <QueryView query={query}>
        {(rows) =>
          rows.length === 0 ? (
            <Empty>Silinen kurum yok.</Empty>
          ) : (
            <div className="overflow-x-auto rounded-xl border border-stone-200 bg-white shadow-sm">
              <table className="w-full text-left text-sm">
                <thead className="bg-stone-50 text-xs text-stone-500 uppercase">
                  <tr>
                    <th className="px-3 py-2">Kurum</th>
                    <th className="px-3 py-2">Silindi</th>
                    <th className="px-3 py-2">Nasıl</th>
                    <th className="px-3 py-2">Kapatma</th>
                    <th className="px-3 py-2">Silinenler</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100">
                  {rows.map((d) => (
                    <tr key={d.id} className="align-top">
                      <td className="px-3 py-2 font-medium text-stone-900">{d.organizationName}</td>
                      <td className="px-3 py-2 whitespace-nowrap">
                        {formatDateTime(d.deletedAt, PLATFORM_TIME_ZONE)}
                        <p className="text-xs text-stone-500">{d.deletedBy}</p>
                      </td>
                      <td className="px-3 py-2">
                        <Badge tone={d.mode === "IMMEDIATE" ? "danger" : "neutral"}>{deletionModeLabel[d.mode]}</Badge>
                      </td>
                      <td className="px-3 py-2 text-stone-600">
                        {d.closedAt ? formatDateTime(d.closedAt, PLATFORM_TIME_ZONE) : "—"}
                        {d.closedReason && <p className="text-xs">{d.closedReason}</p>}
                      </td>
                      <td className="px-3 py-2 text-stone-600">{d.summary}</td>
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
