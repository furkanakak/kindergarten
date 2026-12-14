"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import type { MenuDayDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { can } from "@/lib/access";
import { api, unwrap } from "@/lib/api/client";
import { addMonths, daysOfMonth, formatMonth, formatWeekday, monthOf, weekdayIndex } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, BarButton, PageHeader } from "@/components/ui/layout";
import { Sheet } from "@/components/ui/sheet";

const MEALS = [
  ["breakfast", "Kahvaltı"],
  ["lunch", "Öğle"],
  ["snack", "İkindi"],
] as const;

type Meal = (typeof MEALS)[number][0];

const WEEKDAYS = ["Pzt", "Sal", "Çar", "Per", "Cum", "Cmt", "Paz"];

/** Hafta içi günler (kreşler hafta sonu kapalı; hafta sonu menüsü girilmişse o da gösterilir). */
const isWeekday = (date: string) => weekdayIndex(date) < 5;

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

export function MenuScreen() {
  const { viewer, today } = useSession();
  const [month, setMonth] = useState(monthOf(today));
  const [editing, setEditing] = useState(false);
  const query = useQuery({
    queryKey: ["menus", month],
    queryFn: () => unwrap(api.GET("/api/menus", { params: { query: { month } } })),
  });
  const canEdit = can(viewer, "PUT /api/menus");

  return (
    <>
      <PageHeader
        title="Yemek listesi"
        color={moduleColor("meal")}
        actions={canEdit && <BarButton icon="edit" label="Düzenle" onClick={() => setEditing(true)} />}
        extra={
          <div className="row" style={{ flexWrap: "nowrap" }}>
            <Button variant="ghost" size="sm" icon="back" aria-label="Önceki ay" onClick={() => setMonth(addMonths(month, -1))} />
            <b className="min-w-32 text-center" style={{ fontFamily: "var(--fh)", fontSize: 18 }}>
              {formatMonth(month)}
            </b>
            <Button variant="ghost" size="sm" icon="chev" aria-label="Sonraki ay" onClick={() => setMonth(addMonths(month, 1))} />
          </div>
        }
      />
      <QueryView query={query}>{(days) => (days.length === 0 ? <Empty>Bu ay için yemek listesi girilmemiş.</Empty> : <MenuList key={month} days={days} />)}</QueryView>
      {canEdit && (
        <Sheet open={editing} onClose={() => setEditing(false)} title={`Yemek listesi · ${formatMonth(month)}`}>
          {query.data && <MenuEditor key={month} month={month} days={query.data} onDone={() => setEditing(false)} />}
        </Sheet>
      )}
    </>
  );
}

/** Günlük kartlar (`.card.mealc`, bugün `.today`); üstteki gün çipine dokununca o güne kayar. */
function MenuList({ days }: { days: MenuDayDto[] }) {
  const { today } = useSession();
  const [picked, setPicked] = useState(days.some((d) => d.date === today) ? today : days[0].date);
  const go = (date: string) => {
    setPicked(date);
    document.getElementById(`menu-${date}`)?.scrollIntoView({ behavior: "smooth", block: "center" });
  };
  return (
    <>
      <div className="days" role="group" aria-label="Günler">
        {days.map((d) => (
          <DayChip key={d.date} date={d.date} on={d.date === picked} onClick={() => go(d.date)} />
        ))}
      </div>
      <ul className="list">
        {days.map((d) => (
          <li key={d.date} id={`menu-${d.date}`}>
            <section className={`card mealc${d.date === today ? " today" : ""}`}>
              <div className="row between">
                <h3>{formatWeekday(d.date)}</h3>
                {d.date === today && <Badge tone="brand">Bugün</Badge>}
              </div>
              <dl className="grid">
                {MEALS.map(([meal, label]) => (
                  <div key={meal} className="ml">
                    <dt>
                      <small>{label}</small>
                    </dt>
                    <dd>{d[meal]}</dd>
                  </div>
                ))}
              </dl>
            </section>
          </li>
        ))}
      </ul>
    </>
  );
}

type Draft = Record<string, Record<Meal, string>>;

/** Prototipteki "mealplan": gün çipleri ve seçili günün üç öğün alanı. Ayın tamamı tek seferde kaydedilir. */
function MenuEditor({ month, days, onDone }: { month: string; days: MenuDayDto[]; onDone: () => void }) {
  const { today } = useSession();
  const queryClient = useQueryClient();
  const existing = new Map(days.map((d) => [d.date, d]));
  const dates = daysOfMonth(month).filter((d) => isWeekday(d) || existing.has(d));
  const [draft, setDraft] = useState<Draft>(() =>
    Object.fromEntries(dates.map((date) => [date, { breakfast: "", lunch: "", snack: "", ...pickMeals(existing.get(date)) }])),
  );
  const [day, setDay] = useState(() => dates.find((d) => d >= today) ?? dates[0]);
  const set = (date: string, meal: Meal, value: string) => setDraft((d) => ({ ...d, [date]: { ...d[date], [meal]: value } }));

  const filled = dates.filter((date) => MEALS.some(([meal]) => draft[date][meal].trim()));
  const incomplete = filled.filter((date) => MEALS.some(([meal]) => !draft[date][meal].trim()));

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
          {MEALS.map(([meal, label]) => (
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
