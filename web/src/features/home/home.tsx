"use client";

import Link from "next/link";
import { ChildTabs, useSelectedChild } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { isGuardian } from "@/lib/access";
import { visibleNavigation } from "@/lib/navigation";
import { formatWeekday } from "@/lib/format";
import { ChildToday } from "@/features/today/child-today";
import { Empty } from "@/components/ui/feedback";
import { Card, PageHeader } from "@/components/ui/layout";
import type { CSSProperties } from "react";

/** Kısayol kartlarının yumuşak pastel tonları (Şeker Bulut modül renkleri). */
const PASTELS = ["#4fcfae", "#ffc54d", "#a68bff", "#5dbbff", "#ff8a65"];
export function Home() {
  const { viewer } = useSession();
  return isGuardian(viewer) ? <GuardianHome /> : <StaffHome />;
}

function GuardianHome() {
  const { me } = useSession();
  const { children, child, setChildId } = useSelectedChild();
  return (
    <>
      <PageHeader title={`Merhaba ${me.user.displayName.split(" ")[0]}`} description="Çocuğunuzun günü" />
      <ChildTabs items={children} value={child?.id} onChange={setChildId} />
      {child ? <ChildToday key={child.id} participantId={child.id} /> : <Empty>Hesabınıza bağlı çocuk yok. Kurumunuzdan davet isteyin.</Empty>}
    </>
  );
}

function StaffHome() {
  const { me, viewer, today } = useSession();
  const shortcuts = visibleNavigation(viewer).filter((item) => item.href !== "/");
  return (
    <>
      <PageHeader title={`Merhaba ${me.user.displayName.split(" ")[0]}`} description={formatWeekday(today)} />
      {me.groups.length > 0 && (
        <section className="mb-6">
          <h2 className="mb-3 font-semibold">Sınıflar</h2>
          <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {me.groups.map((g) => (
              <li key={g.id}>
                <Card>
                  <div className="flex items-center gap-3">
                    <span className="size-3 rounded-full" style={{ background: g.color ?? "var(--brand)" }} aria-hidden />
                    <div>
                      <p className="font-medium">{g.name}</p>
                      <p className="text-sm text-stone-600">
                        {[g.ageRange, g.participantCount != null && `${g.participantCount} çocuk`, g.teacherNames?.join(", ")].filter(Boolean).join(" · ")}
                      </p>
                    </div>
                  </div>
                </Card>
              </li>
            ))}
          </ul>
        </section>
      )}
      <section>
        <h2 className="mb-3 font-semibold">Kısayollar</h2>
        <ul className="grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
          {shortcuts.map((item, index) => (
            <li key={item.href}>
              <Link
                href={item.href}
                style={{ "--tint": PASTELS[index % PASTELS.length] } as CSSProperties}
                className="block rounded-[22px] bg-[color-mix(in_srgb,var(--tint)_14%,#fff)] p-4 font-semibold text-stone-800 transition hover:bg-[color-mix(in_srgb,var(--tint)_24%,#fff)]"
              >
                {item.label}
              </Link>
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}
