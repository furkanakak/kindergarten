"use client";

import { useEffect, useRef, useState } from "react";
import type { GroupDto, ParticipantDto } from "@/api/schema";
import { addDays, formatDate, formatWeekday, fullName } from "@/lib/format";
import { Icon } from "@/components/ui/icon";
import { Field, Input } from "@/components/ui/form";
import { Sheet } from "@/components/ui/sheet";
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

/** Bu sayıdan çok sınıf varsa şeridin sonunda aramalı seçiciyi açan "Tüm sınıflar" çipi durur. */
export const GROUP_SEARCH_THRESHOLD = 5;

/** Aramada eşleşen sınıflar: ad büyük / küçük harfe bakmadan (Türkçe kurallarla) aranır; boş arama hepsini verir. */
export function filterGroups<T extends { name: string }>(groups: T[], query: string): T[] {
  const q = query.trim().toLocaleLowerCase("tr");
  return q ? groups.filter((g) => g.name.toLocaleLowerCase("tr").includes(q)) : groups;
}

/**
 * Sınıf seçici (`.chips`): birden çok sınıf varsa tek satırda yana kayan çipler (alt satıra kaymaz), seçili çip
 * görünür alana getirilir; tek sınıfta yalnızca adı. 8–10 sınıflı kurumlar için [GROUP_SEARCH_THRESHOLD]'dan çok sınıf
 * varsa sonda "Tüm sınıflar" çipi alttan aramalı bir liste açar. Başlığın altına (`extra`) konur.
 */
export function GroupSelect({ groups, value, onChange }: { groups: GroupDto[]; value?: string; onChange: (id: string) => void }) {
  const strip = useRef<HTMLDivElement>(null);
  const [searching, setSearching] = useState(false);
  const [query, setQuery] = useState("");
  useEffect(() => {
    const el = strip.current;
    const on = el?.querySelector<HTMLElement>('[aria-pressed="true"]');
    if (el && on) el.scrollLeft = on.offsetLeft - el.offsetLeft - (el.clientWidth - on.offsetWidth) / 2;
  }, [value]);
  if (groups.length <= 1) return groups[0] ? <span className="badge info">{groups[0].name}</span> : null;
  const shown = filterGroups(groups, query);
  const close = () => {
    setSearching(false);
    setQuery("");
  };
  return (
    <>
      <div ref={strip} className="chips" role="group" aria-label="Sınıf" style={{ flexWrap: "nowrap" }}>
        {groups.map((g) => (
          <button key={g.id} type="button" className="chip" style={{ flex: "none" }} aria-pressed={g.id === value} onClick={() => onChange(g.id)}>
            {g.name}
          </button>
        ))}
        {groups.length > GROUP_SEARCH_THRESHOLD && (
          <button type="button" className="chip" style={{ flex: "none" }} onClick={() => setSearching(true)}>
            <Icon name="search" size={18} /> Tüm sınıflar
          </button>
        )}
      </div>
      <Sheet open={searching} onClose={close} title="Tüm sınıflar">
        <div className="grid gap-3">
          <Field label="Sınıf ara">{(id) => <Input id={id} type="search" value={query} onChange={(e) => setQuery(e.target.value)} />}</Field>
          {shown.length === 0 && <p className="note">Bu adla bir sınıf yok.</p>}
          <ul className="list">
            {shown.map((g) => (
              <li key={g.id}>
                <button
                  type="button"
                  className="tile"
                  style={{ width: "100%", textAlign: "left" }}
                  aria-pressed={g.id === value}
                  onClick={() => {
                    onChange(g.id);
                    close();
                  }}
                >
                  <span className="tile-ic">
                    <Icon name="users" />
                  </span>
                  <span className="tile-tx">
                    <b>{g.name}</b>
                    {(g.ageRange || g.teacherNames?.length) && <small>{[g.ageRange, g.teacherNames?.join(", ")].filter(Boolean).join(" · ")}</small>}
                  </span>
                  {g.id === value && (
                    <span className="tile-end">
                      <Icon name="check" />
                    </span>
                  )}
                </button>
              </li>
            ))}
          </ul>
        </div>
      </Sheet>
    </>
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
