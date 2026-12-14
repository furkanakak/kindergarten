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
import { Input } from "@/components/ui/form";
import { Card, PageHeader } from "@/components/ui/layout";

const MEALS = [
  ["breakfast", "Kahvaltı"],
  ["lunch", "Öğle"],
  ["snack", "İkindi"],
] as const;

type Meal = (typeof MEALS)[number][0];

/** Hafta içi günler (kreşler hafta sonu kapalı; hafta sonu menüsü girilmişse o da gösterilir). */
const isWeekday = (date: string) => weekdayIndex(date) < 5;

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
        actions={
          <>
            <Button variant="secondary" size="sm" aria-label="Önceki ay" onClick={() => setMonth(addMonths(month, -1))}>
              ‹
            </Button>
            <span className="min-w-32 text-center font-medium">{formatMonth(month)}</span>
            <Button variant="secondary" size="sm" aria-label="Sonraki ay" onClick={() => setMonth(addMonths(month, 1))}>
              ›
            </Button>
            {canEdit && !editing && (
              <Button variant="secondary" onClick={() => setEditing(true)}>
                Düzenle
              </Button>
            )}
          </>
        }
      />
      <QueryView query={query}>
        {(days) =>
          editing ? (
            <MenuEditor key={month} month={month} days={days} onDone={() => setEditing(false)} />
          ) : days.length === 0 ? (
            <Empty>Bu ay için yemek listesi girilmemiş.</Empty>
          ) : (
            <MenuList days={days} />
          )
        }
      </QueryView>
    </>
  );
}

function MenuList({ days }: { days: MenuDayDto[] }) {
  const { today } = useSession();
  return (
    <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
      {days.map((d) => (
        <li key={d.date}>
          <Card title={formatWeekday(d.date)} className={d.date === today ? "ring-2 ring-brand" : ""}>
            <dl className="space-y-1 text-sm">
              {MEALS.map(([meal, label]) => (
                <div key={meal}>
                  <dt className="text-xs text-stone-500">{label}</dt>
                  <dd>{d[meal]}</dd>
                </div>
              ))}
            </dl>
          </Card>
        </li>
      ))}
    </ul>
  );
}

type Draft = Record<string, Record<Meal, string>>;

function MenuEditor({ month, days, onDone }: { month: string; days: MenuDayDto[]; onDone: () => void }) {
  const queryClient = useQueryClient();
  const existing = new Map(days.map((d) => [d.date, d]));
  const dates = daysOfMonth(month).filter((d) => isWeekday(d) || existing.has(d));
  const [draft, setDraft] = useState<Draft>(() =>
    Object.fromEntries(dates.map((date) => [date, { breakfast: "", lunch: "", snack: "", ...pickMeals(existing.get(date)) }])),
  );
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
    <Card>
      <p className="mb-3 text-sm text-stone-600">Bir günü kaydetmek için üç öğünü de doldurun. Boş bırakılan günler kaydedilmez.</p>
      <div className="overflow-x-auto">
        <table className="w-full min-w-[640px] text-sm">
          <thead>
            <tr className="text-left text-stone-500">
              <th className="py-2 pr-2 font-medium">Gün</th>
              {MEALS.map(([meal, label]) => (
                <th key={meal} className="px-1 py-2 font-medium">
                  {label}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {dates.map((date) => (
              <tr key={date} className={incomplete.includes(date) ? "bg-amber-50" : ""}>
                <th scope="row" className="py-1 pr-2 text-left font-normal whitespace-nowrap">
                  {formatWeekday(date)}
                </th>
                {MEALS.map(([meal, label]) => (
                  <td key={meal} className="px-1 py-1">
                    <Input aria-label={`${formatWeekday(date)} ${label}`} value={draft[date][meal]} onChange={(e) => set(date, meal, e.target.value)} />
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="mt-4 space-y-3">
        {incomplete.length > 0 && <p className="text-sm text-amber-800">Sarı işaretli günlerde eksik öğün var.</p>}
        {save.isError && <ErrorNotice error={save.error} />}
        {save.isSuccess && <SuccessNotice>Kaydedildi.</SuccessNotice>}
        <div className="flex gap-2">
          <Button busy={save.isPending} disabled={filled.length === 0 || incomplete.length > 0} onClick={() => save.mutate()}>
            Kaydet
          </Button>
          <Button variant="ghost" onClick={onDone}>
            Vazgeç
          </Button>
        </div>
      </div>
    </Card>
  );
}

function pickMeals(day: MenuDayDto | undefined): Partial<Record<Meal, string>> {
  return day ? { breakfast: day.breakfast, lunch: day.lunch, snack: day.snack } : {};
}
