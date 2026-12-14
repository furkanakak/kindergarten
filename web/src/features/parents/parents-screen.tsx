"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useState, type CSSProperties } from "react";
import type { GuardianSummaryDto } from "@/api/schema";
import { api, unwrap } from "@/lib/api/client";
import { Empty, QueryView } from "@/components/ui/feedback";
import { bareControl } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, PageHeader } from "@/components/ui/layout";
import { Avatar } from "@/components/ui/remote-image";

export const guardiansKey = ["guardians"] as const;

/** Türkçe harfleri sadeleştirir: "ayse" ile "Ayşe" bulunur. */
const fold = (text: string) =>
  text
    .toLocaleLowerCase("tr-TR")
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .replace(/ı/g, "i");

/** Veli araması: velinin adı, telefonu ya da çocuklarından birinin adı; her kelime geçmeli. */
export function filterGuardians(list: GuardianSummaryDto[], query: string): GuardianSummaryDto[] {
  const words = fold(query).split(/\s+/).filter(Boolean);
  if (words.length === 0) return list;
  return list.filter((g) => {
    const text = fold([g.displayName, g.phone?.replace(/\D/g, "") ?? "", ...(g.children ?? []).map((c) => `${c.firstName} ${c.lastName}`)].join(" "));
    return words.every((w) => text.includes(w));
  });
}

/**
 * Veliler (personel): kapsamdaki çocukların velileri ve çocukları; veli ya da çocuk adıyla aranır. Dokununca velinin
 * sayfası açılır. Kim neyi görür sunucudadır (servis yalnız rotasındakileri görür).
 */
export function ParentsScreen() {
  const [query, setQuery] = useState("");
  const guardians = useQuery({ queryKey: guardiansKey, queryFn: () => unwrap(api.GET("/api/guardians")) });
  return (
    <>
      <PageHeader
        title="Veliler"
        description={guardians.data && `${guardians.data.length} veli`}
        color={moduleColor("users")}
        extra={
          <input
            type="search"
            aria-label="Veli ya da çocuk adıyla ara"
            placeholder="Veli ya da çocuk adıyla ara"
            className={`${bareControl} w-full`}
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
        }
      />
      <QueryView query={guardians}>
        {(list) => {
          const shown = filterGuardians(list, query);
          if (list.length === 0) return <Empty>Henüz veli yok.</Empty>;
          if (shown.length === 0) return <Empty>Sonuç yok.</Empty>;
          return (
            <ul className="list lg:grid-cols-2">
              {shown.map((g) => (
                <li key={g.userId}>
                  <Link href={`/veliler/${g.userId}`} className="tile" style={{ "--cx": moduleColor("users") } as CSSProperties}>
                    <span className="tile-ic">
                      <Avatar name={g.displayName} photoUrl={g.photoUrl} />
                    </span>
                    <span className="tile-tx min-w-0 flex-1">
                      <b className="truncate">{g.displayName}</b>
                      <small>{(g.children ?? []).map((c) => `${c.firstName} ${c.lastName} (${c.relation})`).join(" · ")}</small>
                    </span>
                    {g.active === false && <Badge tone="danger">Hesap kapalı</Badge>}
                    <span className="tile-end">
                      <Icon name="chev" />
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          );
        }}
      </QueryView>
    </>
  );
}
