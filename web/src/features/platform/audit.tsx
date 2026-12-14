"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { Empty, QueryView } from "@/components/ui/feedback";
import { PageHeader } from "@/components/ui/layout";
import { PLATFORM_TIME_ZONE } from "./platform-shell";

/** Platform ekibinin yaptığı her değişiklik (kim, ne zaman, hangi kurum). Kayıtlar silinmez. */
export function AuditScreen() {
  const query = useQuery({ queryKey: ["platform-audit"], queryFn: () => unwrap(api.GET("/api/platform/audit", { params: { query: { limit: 300 } } })) });
  return (
    <>
      <PageHeader title="Değişiklik kaydı" description="Platform ekibinin yaptığı değişiklikler, yeniden eskiye (son 300)." />
      <QueryView query={query}>
        {(entries) =>
          entries.length === 0 ? (
            <Empty>Kayıt yok.</Empty>
          ) : (
            <ol className="divide-y divide-stone-100 rounded-xl border border-stone-200 bg-white text-sm shadow-sm">
              {entries.map((e) => (
                <li key={e.id} className="flex flex-wrap items-baseline justify-between gap-2 px-3 py-2">
                  <span>
                    <span className="font-medium">{e.summary}</span>
                    {e.organizationId && (
                      <>
                        {" · "}
                        <Link href={`/platform/kurumlar/${e.organizationId}`} className="underline">
                          {e.organizationName}
                        </Link>
                      </>
                    )}
                  </span>
                  <span className="text-xs text-stone-500">
                    {e.actorName} · {formatDateTime(e.at, PLATFORM_TIME_ZONE)} · <code>{e.action}</code>
                  </span>
                </li>
              ))}
            </ol>
          )
        }
      </QueryView>
    </>
  );
}
