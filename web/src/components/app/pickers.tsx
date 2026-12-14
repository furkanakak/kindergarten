"use client";

import { useState } from "react";
import type { GroupDto, ParticipantDto } from "@/api/schema";
import { addDays, formatWeekday, fullName } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Input, Select } from "@/components/ui/form";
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

export function GroupSelect({ groups, value, onChange }: { groups: GroupDto[]; value?: string; onChange: (id: string) => void }) {
  if (groups.length <= 1) return groups[0] ? <span className="text-sm font-medium">{groups[0].name}</span> : null;
  return (
    <Select aria-label="Sınıf" value={value} onChange={(e) => onChange(e.target.value)} inline>
      {groups.map((g) => (
        <option key={g.id} value={g.id}>
          {g.name}
        </option>
      ))}
    </Select>
  );
}

/** Velinin birden çok çocuğu varsa sekmelerle seçim. */
export function ChildTabs({ items, value, onChange }: { items: ParticipantDto[]; value?: string; onChange: (id: string) => void }) {
  if (items.length <= 1) return null;
  return (
    <div role="tablist" aria-label="Çocuk" className="mb-4 flex gap-2">
      {items.map((c) => (
        <button
          key={c.id}
          role="tab"
          type="button"
          aria-selected={c.id === value}
          onClick={() => onChange(c.id)}
          className={`rounded-full px-4 py-1.5 text-sm ${c.id === value ? "bg-brand text-brand-contrast" : "bg-white text-stone-700 ring-1 ring-stone-300"}`}
        >
          {fullName(c)}
        </button>
      ))}
    </div>
  );
}

/** Gün seçici: önceki / sonraki gün ve takvim. Gelecek günler isteğe bağlı kapatılır. */
export function DayPicker({ value, onChange, allowFuture = false }: { value: string; onChange: (date: string) => void; allowFuture?: boolean }) {
  const { today } = useSession();
  const canGoForward = allowFuture || value < today;
  return (
    <div className="flex items-center gap-2">
      <Button variant="secondary" size="sm" aria-label="Önceki gün" onClick={() => onChange(addDays(value, -1))}>
        ‹
      </Button>
      <Input
        type="date"
        aria-label="Gün"
        value={value}
        max={allowFuture ? undefined : today}
        onChange={(e) => e.target.value && onChange(e.target.value)}
        inline
      />
      <Button variant="secondary" size="sm" aria-label="Sonraki gün" disabled={!canGoForward} onClick={() => onChange(addDays(value, 1))}>
        ›
      </Button>
      {value !== today && (
        <Button variant="ghost" size="sm" onClick={() => onChange(today)}>
          Bugün
        </Button>
      )}
      <span className="hidden text-sm text-stone-500 lg:inline">{formatWeekday(value)}</span>
    </div>
  );
}
