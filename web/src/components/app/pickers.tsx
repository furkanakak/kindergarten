"use client";

import { useEffect, useRef, useState } from "react";
import type { GroupDto, ParticipantDto } from "@/api/schema";
import { addDays, formatDate, formatWeekday, fullName } from "@/lib/format";
import { Icon } from "@/components/ui/icon";
import { useSession } from "./session-context";

/**
 * Sınıf ve çocuk seçimi sekme içinde ekrandan ekrana korunur (öğretmen yoklamadan rapora geçince
 * sınıfı yeniden seçmesin). Bu bileşenler yalnızca tarayıcıda, oturum yüklendikten sonra çalışır.
 */
function useRememberedChoice(storageKey: string, options: readonly { id: string }[]): [string | undefined, (id: string) => void] {
  const [value, setValue] = useState<string | undefined>(() => {
    const saved = window.sessionStorage.getItem(storageKey);
    return options.find((o) => o.id === saved)?.id ?? options[0]?.id;
  });
  const choose = (id: string) => {
    window.sessionStorage.setItem(storageKey, id);
    setValue(id);
  };
  return [value, choose];
}

export function useSelectedGroup() {
  const { me } = useSession();
  const [groupId, setGroupId] = useRememberedChoice("kres.group", me.groups);
  const group = me.groups.find((g) => g.id === groupId);
  return { groups: me.groups, group, setGroupId };
}

export function useSelectedChild() {
  const { me } = useSession();
  const [childId, setChildId] = useRememberedChoice("kres.child", me.children);
  const child = me.children.find((c) => c.id === childId);
  return { children: me.children, child, setChildId };
}

/** Sınıf seçici (`.chips`): birden çok sınıf varsa çip, tek sınıfta yalnızca adı. Başlığın altına (`extra`) konur. */
export function GroupSelect({ groups, value, onChange }: { groups: GroupDto[]; value?: string; onChange: (id: string) => void }) {
  if (groups.length <= 1) return groups[0] ? <span className="badge info">{groups[0].name}</span> : null;
  return (
    <div className="chips" role="group" aria-label="Sınıf">
      {groups.map((g) => (
        <button key={g.id} type="button" className="chip" aria-pressed={g.id === value} onClick={() => onChange(g.id)}>
          {g.name}
        </button>
      ))}
    </div>
  );
}

/** Velinin birden çok çocuğu varsa çiplerle seçim. */
export function ChildTabs({ items, value, onChange }: { items: ParticipantDto[]; value?: string; onChange: (id: string) => void }) {
  if (items.length <= 1) return null;
  return (
    <div role="tablist" aria-label="Çocuk" className="chips">
      {items.map((c) => (
        <button key={c.id} role="tab" type="button" aria-selected={c.id === value} onClick={() => onChange(c.id)} className="chip">
          {fullName(c)}
        </button>
      ))}
    </div>
  );
}

/** Şeridin gün sayısı (prototip `.days`). */
const STRIP = 7;

/**
 * Gün seçici (`.days` / `.day`): seçili günün çevresindeki bir haftalık şerit, iki yanda önceki / sonraki gün ve
 * istenen güne atlamak için takvim. Gelecek günler isteğe bağlı kapatılır.
 */
export function DayPicker({ value, onChange, allowFuture = false }: { value: string; onChange: (date: string) => void; allowFuture?: boolean }) {
  const { today } = useSession();
  const input = useRef<HTMLInputElement>(null);
  const strip = useRef<HTMLDivElement>(null);
  // Seçili gün şeridin görünen yerinde kalsın (dar ekranda şerit yana kayar).
  useEffect(() => {
    const el = strip.current;
    const on = el?.querySelector<HTMLElement>(".day.on");
    if (el && on) el.scrollLeft = on.offsetLeft - el.offsetLeft - (el.clientWidth - on.offsetWidth) / 2;
  }, [value]);
  const canGoForward = allowFuture || value < today;
  // Şerit bugünle biter; seçili gün şeridin dışına düşerse onu ortalar.
  const centred = addDays(value, Math.floor(STRIP / 2));
  const end = !allowFuture && value >= addDays(today, 1 - STRIP) ? today : centred;
  const days = Array.from({ length: STRIP }, (_, i) => addDays(end, i - STRIP + 1));
  return (
    <div ref={strip} className="days" role="group" aria-label={`Gün: ${formatWeekday(value)}`}>
      <button type="button" className="day" aria-label="Önceki gün" onClick={() => onChange(addDays(value, -1))}>
        <Icon name="back" size={22} />
      </button>
      {days.map((d) => (
        <button key={d} type="button" className={`day${d === value ? " on" : ""}`} aria-pressed={d === value} aria-label={formatWeekday(d)} onClick={() => onChange(d)}>
          <small>{d === today ? "Bugün" : formatDate(d, { weekday: "short" })}</small>
          <b>{formatDate(d, { day: "numeric" })}</b>
        </button>
      ))}
      <button type="button" className="day" aria-label="Sonraki gün" disabled={!canGoForward} style={canGoForward ? undefined : { opacity: 0.4 }} onClick={() => onChange(addDays(value, 1))}>
        <Icon name="chev" size={22} />
      </button>
      <button type="button" className="day" aria-label="Takvimden seç" onClick={() => input.current?.showPicker?.()}>
        <Icon name="cal" size={24} />
      </button>
      <input
        ref={input}
        type="date"
        aria-label="Gün"
        className="sr-only"
        value={value}
        max={allowFuture ? undefined : today}
        onChange={(e) => e.target.value && onChange(e.target.value)}
      />
    </div>
  );
}
