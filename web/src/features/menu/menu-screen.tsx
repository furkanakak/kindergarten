"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState, type CSSProperties } from "react";
import type { MenuDayDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { addMonths, formatDate, formatMonth, formatWeekday, monthOf, weekdayIndex } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, PageHeader } from "@/components/ui/layout";
import { Sheet } from "@/components/ui/sheet";
import { MEALS, MealSections, type Meal } from "./meal-sections";
import { firstWeekdayFrom, menuDates, stepWeekday } from "./menu-days";

const WEEKDAYS = ["Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz"];

/** Gün çipi (`.day`): üstte kısa gün adı, altta ayın günü. */
function DayChip({ date, on, warn, onClick }: { date: string; on: boolean; warn?: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      className={`day${on ? " on" : ""}`}
      aria-pressed={on}
      aria-label={formatWeekday(date)}
      onClick={onClick}
      style={warn && !on ? { boxShadow: "inset 0 0 0 2.5px var(--c2)" } : undefined}
    >
      <small>{WEEKDAYS[weekdayIndex(date)]}</small>
      <b>{Number(date.slice(8))}</b>
    </button>
  );
}

/**
 * Yemek listesi (kendi sayfası; takvimde yok). Bugünle açılır; başlıkta ay değiştirici, altında ayın gün çipleri
 * (dokununca o güne geçer), önceki / sonraki gün düğmeleri ve seçili günün tek kartı. Kart yana kaydırılarak da gün
 * değiştirilir.
 */
export function MenuScreen() {
  const { viewer, today } = useSession();
  const [selected, setSelected] = useState(() => firstWeekdayFrom(today));
  const [editing, setEditing] = useState(false);
  const month = monthOf(selected);
  const query = useQuery({
    queryKey: ["menus", month],
    queryFn: () => unwrap(api.GET("/api/menus", { params: { query: { month } } })),
  });
  const canEdit = can(viewer, "PUT /api/menus");
  const goMonth = (delta: number) => setSelected(firstWeekdayFrom(`${addMonths(month, delta)}-01`));

  return (
    <>
      <PageHeader
        title="Yemek listesi"
        color={moduleColor("meal")}
        actions={canEdit && <BarButton icon="edit" label="Düzenle" onClick={() => setEditing(true)} />}
        extra={
          <div className="row" style={{ flexWrap: "nowrap" }}>
            <Button variant="ghost" size="sm" icon="back" aria-label="Önceki ay" onClick={() => goMonth(-1)} />
            <b className="min-w-32 text-center" style={{ fontFamily: "var(--fh)", fontSize: 18 }}>
              {formatMonth(month)}
            </b>
            <Button variant="ghost" size="sm" icon="chev" aria-label="Sonraki ay" onClick={() => goMonth(1)} />
          </div>
        }
      />
      <DayStrip dates={menuDates(month, (query.data ?? []).map((d) => d.date))} value={selected} onChange={setSelected} />
      <DayNav date={selected} onStep={(delta) => setSelected(stepWeekday(selected, delta))} />
      <QueryView query={query}>
        {(days) => <MenuDay date={selected} menu={days.find((d) => d.date === selected)} onSwipe={(delta) => setSelected(stepWeekday(selected, delta))} />}
      </QueryView>
      {canEdit && (
        <Sheet open={editing} onClose={() => setEditing(false)} title={`Yemek listesi · ${formatMonth(month)}`}>
          {query.data && <MenuEditor key={month} month={month} days={query.data} onDone={() => setEditing(false)} />}
        </Sheet>
      )}
    </>
  );
}

/** Gün çipleri (`.days`): tek satırda yana kayar; seçili gün görünür alana getirilir. */
function DayStrip({ dates, value, onChange }: { dates: string[]; value: string; onChange: (date: string) => void }) {
  const strip = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const el = strip.current;
    const on = el?.querySelector<HTMLElement>(".day.on");
    if (el && on) el.scrollLeft = on.offsetLeft - el.offsetLeft - (el.clientWidth - on.offsetWidth) / 2;
  }, [value]);
  return (
    <div ref={strip} className="days" role="group" aria-label="Günler">
      {dates.map((date) => (
        <DayChip key={date} date={date} on={date === value} onClick={() => onChange(date)} />
      ))}
    </div>
  );
}

/** "‹ Bugün · 14 Aralık Pazartesi ›": önceki / sonraki hafta içi gün. */
function DayNav({ date, onStep }: { date: string; onStep: (delta: 1 | -1) => void }) {
  const { today } = useSession();
  return (
    <div className="row between" style={{ flexWrap: "nowrap" }}>
      <Button variant="neutral" size="sm" icon="larr" aria-label="Önceki gün" onClick={() => onStep(-1)} />
      <span className="grid text-center">
        <small className="link" style={{ padding: 0, minHeight: 0 }}>
          {date === today ? "Bugün" : formatDate(date, { weekday: "long" })}
        </small>
        <b style={{ fontFamily: "var(--fh)", fontSize: 17 }}>{formatDate(date)}</b>
      </span>
      <Button variant="neutral" size="sm" icon="rarr" aria-label="Sonraki gün" onClick={() => onStep(1)} />
    </div>
  );
}

/**
 * Günün tek kartı (`.card.mealc`, bugün `.today`): içinde öğünler kendi bölmelerinde. Kart yana kaydırılınca
 * (dokunmatik ya da fare) önceki / sonraki güne geçilir.
 */
function MenuDay({ date, menu, onSwipe }: { date: string; menu?: MenuDayDto; onSwipe: (delta: 1 | -1) => void }) {
  const { today } = useSession();
  const start = useRef<{ x: number; y: number } | null>(null);
  return (
    <section
      className={`card mealc${date === today ? " today" : ""}`}
      aria-label={formatWeekday(date)}
      style={{ touchAction: "pan-y", userSelect: "none" }}
      onPointerDown={(e) => {
        start.current = { x: e.clientX, y: e.clientY };
      }}
      onPointerUp={(e) => {
        const s = start.current;
        start.current = null;
        if (!s) return;
        const dx = e.clientX - s.x;
        if (Math.abs(dx) > 60 && Math.abs(dx) > Math.abs(e.clientY - s.y)) onSwipe(dx < 0 ? 1 : -1);
      }}
      onPointerCancel={() => {
        start.current = null;
      }}
    >
      <div className="row between">
        <h3>{formatWeekday(date)}</h3>
        {date === today && <Badge tone="brand">Bugün</Badge>}
      </div>
      {menu ? (
        <MealSections menu={menu} />
      ) : (
        <div className="row" style={{ display: "flex", gap: 12, flexWrap: "nowrap" }}>
          <span className="tile-ic" style={{ "--cx": moduleColor("meal") } as CSSProperties}>
            <Icon name="meal" />
          </span>
          <p className="muted">Bu gün için yemek listesi girilmemiş.</p>
        </div>
      )}
    </section>
  );
}

type Draft = Record<string, Record<Meal, string>>;

/** Prototipteki "mealplan": gün çipleri ve seçili günün üç öğün alanı. Ayın tamamı tek seferde kaydedilir. */
function MenuEditor({ month, days, onDone }: { month: string; days: MenuDayDto[]; onDone: () => void }) {
  const { today } = useSession();
  const queryClient = useQueryClient();
  const existing = new Map(days.map((d) => [d.date, d]));
  const dates = menuDates(month, existing.keys());
  const [draft, setDraft] = useState<Draft>(() =>
    Object.fromEntries(dates.map((date) => [date, { breakfast: "", lunch: "", snack: "", ...pickMeals(existing.get(date)) }])),
  );
  const [day, setDay] = useState(() => dates.find((d) => d >= today) ?? dates[0]);
  const set = (date: string, meal: Meal, value: string) => setDraft((d) => ({ ...d, [date]: { ...d[date], [meal]: value } }));

  const filled = dates.filter((date) => MEALS.some(({ meal }) => draft[date][meal].trim()));
  const incomplete = filled.filter((date) => MEALS.some(({ meal }) => !draft[date][meal].trim()));

  const save = useMutation({
    mutationFn: () => unwrap(api.PUT("/api/menus", { body: { days: filled.map((date) => ({ date, ...draft[date] })) } })),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ["menus", month] });
      onDone();
    },
  });

  return (
    <div className="grid gap-3.5">
      <p className="note">Bir günü kaydetmek için üç öğünü de doldurun. Boş bırakılan günler kaydedilmez.</p>
      <div className="days" role="group" aria-label="Günler">
        {dates.map((date) => (
          <DayChip key={date} date={date} on={date === day} warn={incomplete.includes(date)} onClick={() => setDay(date)} />
        ))}
      </div>
      {day && (
        <div className="grid gap-3.5">
          <h3 style={{ fontSize: 18, fontWeight: 800 }}>{formatWeekday(day)}</h3>
          {MEALS.map(({ meal, label }) => (
            <Field key={`${day}-${meal}`} label={label}>
              {(id) => <Input id={id} aria-label={`${formatWeekday(day)} ${label}`} value={draft[day][meal]} onChange={(e) => set(day, meal, e.target.value)} />}
            </Field>
          ))}
        </div>
      )}
      {incomplete.length > 0 && <p className="note">Sarı işaretli günlerde eksik öğün var.</p>}
      {save.isError && <ErrorNotice error={save.error} />}
      {save.isSuccess && <SuccessNotice>Kaydedildi.</SuccessNotice>}
      <Button fill icon="check" busy={save.isPending} disabled={filled.length === 0 || incomplete.length > 0} onClick={() => save.mutate()}>
        Kaydet
      </Button>
      <Button variant="ghost" fill onClick={onDone}>
        Vazgeç
      </Button>
    </div>
  );
}

function pickMeals(day: MenuDayDto | undefined): Partial<Record<Meal, string>> {
  return day ? { breakfast: day.breakfast, lunch: day.lunch, snack: day.snack } : {};
}
