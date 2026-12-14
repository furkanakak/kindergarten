"use client";

import { useQuery } from "@tanstack/react-query";
import Link from "next/link";
import { useRouter } from "next/navigation";
import type { CSSProperties, ReactNode } from "react";
import type { EventDto, GroupDto } from "@/api/schema";
import { ChildTabs, GroupSelect, useSelectedChild, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { can, isGuardian } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { visibleNavigation } from "@/lib/navigation";
import { addDays, dateIn, formatDate, formatTime, formatWeekday } from "@/lib/format";
import { ChildToday } from "@/features/today/child-today";
import { Empty } from "@/components/ui/feedback";
import { Icon, moduleColor, type IconName } from "@/components/ui/icon";
import { BarButton, PageHeader, Section, Stat } from "@/components/ui/layout";
import { RemoteImage } from "@/components/ui/remote-image";

export function Home() {
  const { viewer } = useSession();
  return isGuardian(viewer) ? <GuardianHome /> : <StaffHome />;
}

type Shortcut = { href: string; icon: IconName; label: string };

/** Prototipin ana sayfa kısayolları (revise.js › home / ohome); kullanıcıya açık olanlardan ilk sekizi. */
const GUARDIAN_SHORTCUTS: Shortcut[] = [
  { href: "/yemek-listesi", icon: "meal", label: "Yemek listesi" },
  { href: "/ilaclar", icon: "med", label: "İlaç" },
  { href: "/asilar", icon: "vac", label: "Aşı kartı" },
  { href: "/aidat", icon: "fee", label: "Aidat" },
  { href: "/mesajlar", icon: "msg", label: "Mesaj" },
  { href: "/galeri", icon: "gal", label: "Galeri" },
  { href: "/etkinlikler", icon: "cal", label: "Takvim" },
  { href: "/anketler", icon: "poll", label: "Anket" },
  { href: "/duyurular", icon: "ann", label: "Duyurular" },
  { href: "/kvkk", icon: "lock", label: "Onaylar" },
];
const STAFF_SHORTCUTS: Shortcut[] = [
  { href: "/yoklama", icon: "att", label: "Yoklama" },
  { href: "/galeri", icon: "cam", label: "Gönderi" },
  { href: "/yemek-listesi", icon: "meal", label: "Yemek listesi" },
  { href: "/gunluk-rapor", icon: "child", label: "Günlük kayıt" },
  { href: "/etkinlikler", icon: "event", label: "Etkinlik" },
  { href: "/mesajlar", icon: "send", label: "Mesaj" },
  { href: "/aidat", icon: "fee", label: "Aidat" },
  { href: "/ilaclar", icon: "med", label: "İlaç" },
  { href: "/teslim", icon: "bus", label: "Teslim" },
  { href: "/cocuklar", icon: "users", label: "Çocuklar" },
  { href: "/duyurular", icon: "ann", label: "Duyuru" },
  { href: "/personel", icon: "users", label: "Personel" },
  { href: "/ayarlar", icon: "gear", label: "Ayarlar" },
];

/** Kısayol ızgarası (`.grid4` / `.qa`): renkli kare ikon ve altında kısa ad. */
function Shortcuts({ items }: { items: Shortcut[] }) {
  const { viewer } = useSession();
  const visible = new Set(visibleNavigation(viewer).map((n) => n.href));
  const shown = items.filter((s) => visible.has(s.href)).slice(0, 8);
  if (shown.length === 0) return null;
  return (
    <nav aria-label="Kısayollar" className="grid4">
      {shown.map((s) => (
        <Link key={s.href} href={s.href} className="qa text-center" style={{ "--cx": moduleColor(s.icon), color: "inherit", textDecoration: "none" } as CSSProperties}>
          <span>
            <Icon name={s.icon} />
          </span>
          {s.label}
        </Link>
      ))}
    </nav>
  );
}

function BellButton() {
  const router = useRouter();
  return <BarButton icon="bell" label="Bildirimler" onClick={() => router.push("/bildirimler")} />;
}

function GuardianHome() {
  const { me } = useSession();
  const { children, child, setChildId } = useSelectedChild();
  const greeting = `Merhaba ${me.user.displayName.split(" ")[0]}`;
  if (!child) {
    return (
      <>
        <PageHeader title={greeting} description="Çocuğunuzun günü" actions={<BellButton />} />
        <Empty>Hesabınıza bağlı çocuk yok. Kurumunuzdan davet isteyin.</Empty>
      </>
    );
  }
  return (
    <ChildToday
      key={child.id}
      child={child}
      greeting={greeting}
      actions={<BellButton />}
      picker={<ChildTabs items={children} value={child.id} onChange={setChildId} />}
      shortcuts={<Shortcuts items={GUARDIAN_SHORTCUTS} />}
      after={<UpcomingEvents />}
    />
  );
}

/** Yaklaşan etkinlikler (prototip `upcoming`): yana kayan kapaklı kartlar, tarih rozeti. */
function UpcomingEvents() {
  const { viewer, today, timeZone } = useSession();
  const allowed = can(viewer, "GET /api/events");
  const query = useQuery({
    queryKey: ["events", "upcoming", today],
    enabled: allowed,
    queryFn: () => unwrap(api.GET("/api/events", { params: { query: { from: today, to: addDays(today, 60) } } })),
  });
  if (!allowed || !query.data) return null;
  const now = new Date().toISOString();
  const events = query.data.filter((e) => (e.endsAt ?? e.startsAt) >= now).sort((a, b) => a.startsAt.localeCompare(b.startsAt)).slice(0, 4);
  if (events.length === 0) return null;
  return (
    <Section
      title="Yaklaşan etkinlikler"
      action={
        <Link href="/etkinlikler" className="link">
          Takvim
        </Link>
      }
    >
      <div className="evs">
        {events.map((e) => (
          <EventCard key={e.id} event={e} timeZone={timeZone} />
        ))}
      </div>
    </Section>
  );
}

function EventCard({ event: e, timeZone }: { event: EventDto; timeZone: string }) {
  const day = dateIn(e.startsAt, timeZone);
  return (
    <Link href="/etkinlikler" className="evc" style={{ textDecoration: "none" }}>
      <div className="media">
        {e.coverUrl ? (
          <RemoteImage src={e.coverUrl} alt="" className="size-full object-cover" />
        ) : (
          <span className="grid size-full place-items-center" style={{ background: `color-mix(in srgb, ${moduleColor("event")} 22%, var(--surface))` }}>
            <Icon name="event" size={56} />
          </span>
        )}
      </div>
      <span className="evc-d">
        <b>{formatDate(day, { day: "numeric" })}</b>
        <small>{formatDate(day, { month: "short" })}</small>
      </span>
      <span className="evc-t">
        <b>{e.title}</b>
        <small>
          {formatDate(day, { weekday: "long" })} {formatTime(e.startsAt, timeZone)}
          {e.location && ` · ${e.location}`}
        </small>
      </span>
    </Link>
  );
}

function StaffHome() {
  const { me, today } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  const greeting = `Merhaba ${me.user.displayName.split(" ")[0]}`;
  const info = group && [group.ageRange, group.participantCount != null && `${group.participantCount} öğrenci`].filter(Boolean).join(" · ");
  return (
    <>
      <PageHeader
        title={group ? `${group.name} bugün` : greeting}
        description={group ? greeting : formatWeekday(today)}
        actions={<BellButton />}
        extra={
          group && (
            <div className="grid gap-3">
              {groups.length > 1 && <GroupSelect groups={groups} value={group.id} onChange={setGroupId} />}
              <p style={{ fontWeight: 700 }}>
                {formatWeekday(today)}
                {info && ` · ${info}`}
              </p>
              {group.teacherNames && group.teacherNames.length > 0 && <small className="muted">{group.teacherNames.join(", ")}</small>}
            </div>
          )
        }
      />
      {group ? <GroupToday key={group.id} group={group} shortcuts={<Shortcuts items={STAFF_SHORTCUTS} />} /> : <Shortcuts items={STAFF_SHORTCUTS} />}
    </>
  );
}

/** Personelin gün özeti (prototip `ohome`): yoklama ve ilaç sayıları, kısayollar, yapılacaklar. */
function GroupToday({ group, shortcuts }: { group: GroupDto; shortcuts: ReactNode }) {
  const { viewer, today } = useSession();
  const groupId = group.id;
  const canAttendance = can(viewer, "GET /api/groups/{groupId}/attendance");
  const canDoses = can(viewer, "GET /api/groups/{groupId}/medication-doses");
  const attendance = useQuery({
    queryKey: ["attendance", groupId, today],
    enabled: canAttendance,
    queryFn: () => unwrap(api.GET("/api/groups/{groupId}/attendance", { params: { path: { groupId }, query: { date: today } } })),
  });
  const doses = useQuery({
    queryKey: ["doses", groupId, today],
    enabled: canDoses,
    queryFn: () => unwrap(api.GET("/api/groups/{groupId}/medication-doses", { params: { path: { groupId }, query: { date: today } } })),
  });

  const entries = attendance.data ?? [];
  const count = (...statuses: string[]) => entries.filter((e) => statuses.includes(e.status)).length;
  const unknown = count("UNKNOWN");
  const pendingDoses = (doses.data ?? []).filter((d) => !d.givenAt);

  return (
    <>
      {(attendance.data || doses.data) && (
        <div className="grid2">
          {attendance.data && <Stat value={`${count("PRESENT")}/${entries.length}`} label="Geldi" color={moduleColor("att")} />}
          {attendance.data && <Stat value={count("ABSENT", "REPORTED_ABSENT")} label="Gelmedi / izinli" color={moduleColor("cal")} />}
          {attendance.data && <Stat value={unknown} label="Yoklaması girilmedi" color={moduleColor("fee")} />}
          {doses.data && <Stat value={pendingDoses.length} label="Verilecek ilaç" color={moduleColor("med")} />}
        </div>
      )}
      {shortcuts}
      {unknown > 0 && <AttendanceTodo count={unknown} />}
      {pendingDoses.length > 0 && (
        <Section title="Yapılacaklar">
          <ul className="list">
            {pendingDoses.slice(0, 3).map((d) => (
              <li key={d.medication.id}>
                <LinkTile
                  href="/ilaclar"
                  icon="med"
                  title={`${d.medication.timeOfDay} · ${d.medication.participantName}`}
                  sub={`${d.medication.name}, ${d.medication.dosage}`}
                />
              </li>
            ))}
          </ul>
        </Section>
      )}
    </>
  );
}

/**
 * "İşaretlenmedi" kartı (ortak kart standardı, renkli zemin yok): yoklaması girilmemiş öğrenci sayısı ve yoklama
 * ekranına giden düğme.
 */
function AttendanceTodo({ count }: { count: number }) {
  return (
    <section className="card" aria-label="Yoklama">
      <div className="row" style={{ display: "flex", gap: 12, flexWrap: "nowrap" }}>
        <span className="tile-ic" style={{ "--cx": moduleColor("att") } as CSSProperties}>
          <Icon name="clock" />
        </span>
        <span className="grid flex-1">
          <b style={{ fontFamily: "var(--fh)" }}>Yoklama henüz alınmadı</b>
          <small className="muted">{count} öğrencinin yoklaması henüz girilmedi.</small>
        </span>
      </div>
      <Link href="/yoklama" className="btn s sm" style={{ justifySelf: "start", textDecoration: "none" }}>
        <Icon name="att" size={22} /> Yoklamaya git
      </Link>
    </section>
  );
}

/** Bağlantı olan liste satırı (`a.tile`). */
function LinkTile({ href, icon, title, sub }: { href: string; icon: IconName; title: string; sub?: string }) {
  return (
    <Link href={href} className="tile" style={{ "--cx": moduleColor(icon) } as CSSProperties}>
      <span className="tile-ic">
        <Icon name={icon} />
      </span>
      <span className="tile-tx">
        <b>{title}</b>
        {sub && <small>{sub}</small>}
      </span>
      <span className="tile-end">
        <Icon name="chev" />
      </span>
    </Link>
  );
}
