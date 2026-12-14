"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { Empty, QueryView } from "@/components/ui/feedback";
import { moduleColor } from "@/components/ui/icon";
import { PageHeader } from "@/components/ui/layout";
import { PLATFORM_TIME_ZONE } from "./platform-shell";

/** Platform ekibinin yaptığı her değişiklik (kim, ne zaman, hangi kurum). Kayıtlar silinmez. */
export function AuditScreen() {
  const query = useQuery({ queryKey: ["platform-audit"], queryFn: () => unwrap(api.GET("/api/platform/audit", { params: { query: { limit: 300 } } })) });
  return (
    <>
      <PageHeader title="Değişiklik kaydı" description="Platform ekibinin yaptığı değişiklikler, yeniden eskiye (son 300)." color={moduleColor("clock")} />
      <QueryView query={query}>
        {(entries) =>
          entries.length === 0 ? (
            <Empty>Kayıt yok.</Empty>
          ) : (
            <ol className="card divide-y divide-[var(--line)] gap-0 py-1">
              {entries.map((e) => (
                <li key={e.id} className="flex flex-wrap items-baseline justify-between gap-2 py-2.5">
                  <span>
                    <b>{e.summary}</b>
                    {e.organizationId && (
                      <>
                        {" · "}
                        <Link href={`/platform/kurumlar/${e.organizationId}`} className="link">
                          {e.organizationName}
                        </Link>
                      </>
                    )}
                  </span>
                  <span className="note">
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
