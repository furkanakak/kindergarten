"use client";

import type { DailyReportFields, MealAmount, Mood } from "@/api/schema";
import { mealAmountValues, moodValues } from "@/api/schema";
import { mealLabel, moodLabel } from "@/lib/labels";
import { Field, Input } from "@/components/ui/form";

/** Tek seçimli çip grubu (prototip `chips(…, data-one)`); seçili çipe yeniden dokununca seçim kalkar ("değiştirme"). */
function ChoiceChips<T extends string>({
  label,
  options,
  labels,
  value,
  onChange,
}: {
  label: string;
  options: readonly T[];
  labels: Record<T, string>;
  value?: T | null;
  onChange: (next: T | null) => void;
}) {
  return (
    <div className="grid gap-2">
      <div className="lbl">{label}</div>
      <div className="chips" role="group" aria-label={label} style={{ flexWrap: "wrap" }}>
        {options.map((o) => (
          <button key={o} type="button" className="chip" aria-pressed={value === o} onClick={() => onChange(value === o ? null : o)}>
            {labels[o]}
          </button>
        ))}
      </div>
    </div>
  );
}

/**
 * Günlük rapor alanları (prototip `log`): öğünler ve ruh hâli çip, uyku ve not alan. Boş bırakılan alan "değiştirme"
 * demektir: sunucu yalnızca dolu alanları mevcut raporun üzerine yazar.
 */
export function FieldsEditor({ value, onChange }: { value: DailyReportFields; onChange: (next: DailyReportFields) => void }) {
  const set = <K extends keyof DailyReportFields>(key: K, v: DailyReportFields[K]) => onChange({ ...value, [key]: v });
  const meal = (key: "breakfast" | "lunch" | "snack", label: string) => (
    <ChoiceChips<MealAmount> label={label} options={mealAmountValues} labels={mealLabel} value={value[key]} onChange={(v) => set(key, v)} />
  );

  return (
    <div className="grid gap-4">
      {meal("breakfast", "Kahvaltı")}
      {meal("lunch", "Öğle yemeği")}
      {meal("snack", "İkindi")}
      <ChoiceChips<Mood> label="Ruh hâli" options={moodValues} labels={moodLabel} value={value.mood} onChange={(v) => set("mood", v)} />
      <div className="grid2">
        <Field label="Uyku (dakika)">
          {(id) => (
            <Input
              id={id}
              type="number"
              min={0}
              max={300}
              value={value.napMinutes ?? ""}
              onChange={(e) => set("napMinutes", e.target.value === "" ? null : Number(e.target.value))}
            />
          )}
        </Field>
        <Field label="Not">{(id) => <Input id={id} value={value.note ?? ""} maxLength={500} onChange={(e) => set("note", e.target.value || null)} />}</Field>
      </div>
    </div>
  );
}

export function isEmptyFields(fields: DailyReportFields): boolean {
  return Object.values(fields).every((v) => v == null || v === "");
}
