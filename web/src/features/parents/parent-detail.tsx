"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import type { CSSProperties } from "react";
import { api, unwrap } from "@/lib/api/client";
import { Empty, QueryView } from "@/components/ui/feedback";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, Card, Detail, PageHeader, Section } from "@/components/ui/layout";
import { Avatar } from "@/components/ui/remote-image";

/** Velinin sayfası (personel): telefonu ve personelin görebildiği çocukları; çocuğa dokununca çocuğun sayfası açılır. */
export function ParentDetail() {
  const { id } = useParams<{ id: string }>();
  const router = useRouter();
  const query = useQuery({
    queryKey: ["guardian", id],
    queryFn: () => unwrap(api.GET("/api/guardians/{userId}", { params: { path: { userId: id } } })),
  });
  const back = <BarButton icon="back" label="Veliler" onClick={() => router.push("/veliler")} />;
  if (!query.data)
    return (
      <>
        <PageHeader title="Veli" color={moduleColor("users")} actions={back} />
        <QueryView query={query}>{() => null}</QueryView>
      </>
    );
  const g = query.data;
  const children = g.children ?? [];
  return (
    <>
      <PageHeader
        title={g.displayName}
        description="Veli"
        color={moduleColor("users")}
        actions={back}
        extra={
          <div className="row" style={{ gap: 12 }}>
            <Avatar name={g.displayName} photoUrl={g.photoUrl} size="lg" />
            {g.active === false && <Badge tone="danger">Hesap kapalı</Badge>}
          </div>
        }
      />
      <div className="grid items-start gap-[18px] lg:grid-cols-2">
        <Card title="İletişim">
          <dl>
            <Detail label="Telefon">
              {g.phone ? (
                <a href={`tel:${g.phone.replace(/\s/g, "")}`} className="underline-offset-2 hover:underline">
                  {g.phone}
                </a>
              ) : (
                "—"
              )}
            </Detail>
          </dl>
        </Card>
        <Section title="Çocukları">
          {children.length === 0 ? (
            <Empty>Bağlı çocuk yok.</Empty>
          ) : (
            <ul className="list">
              {children.map((c) => (
                <li key={c.participantId}>
                  <Link href={`/cocuklar/${c.participantId}`} className="tile" style={{ "--cx": moduleColor("child") } as CSSProperties}>
                    <span className="tile-ic">
                      <Avatar name={`${c.firstName} ${c.lastName}`} photoUrl={c.photoUrl} />
                    </span>
                    <span className="tile-tx min-w-0 flex-1">
                      <b>
                        {c.firstName} {c.lastName}
                      </b>
                      <small>
                        {c.relation} · {c.groupName}
                      </small>
                    </span>
                    {c.active === false && <Badge>Ayrıldı</Badge>}
                    <span className="tile-end">
                      <Icon name="chev" />
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </Section>
      </div>
    </>
  );
}
