"use client";

import type { DailyReportFields, MealAmount, Mood } from "@/api/schema";
import { mealAmountValues, moodValues } from "@/api/schema";
import { mealLabel, moodLabel } from "@/lib/labels";
import { Field, Input, Select } from "@/components/ui/form";

/**
 * Günlük rapor alanları. Boş bırakılan alan "değiştirme" demektir: sunucu yalnızca dolu alanları
 * mevcut raporun üzerine yazar.
 */
export function FieldsEditor({ value, onChange }: { value: DailyReportFields; onChange: (next: DailyReportFields) => void }) {
  const set = <K extends keyof DailyReportFields>(key: K, v: DailyReportFields[K]) => onChange({ ...value, [key]: v });
  const meal = (key: "breakfast" | "lunch" | "snack", label: string) => (
    <Field label={label}>
      {(id) => (
        <Select id={id} value={value[key] ?? ""} onChange={(e) => set(key, (e.target.value || null) as MealAmount | null)}>
          <option value="">—</option>
          {mealAmountValues.map((m) => (
            <option key={m} value={m}>
              {mealLabel[m]}
            </option>
          ))}
        </Select>
      )}
    </Field>
  );

  return (
    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
      {meal("breakfast", "Kahvaltı")}
      {meal("lunch", "Öğle yemeği")}
      {meal("snack", "İkindi")}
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
      <Field label="Ruh hâli">
        {(id) => (
          <Select id={id} value={value.mood ?? ""} onChange={(e) => set("mood", (e.target.value || null) as Mood | null)}>
            <option value="">—</option>
            {moodValues.map((m) => (
              <option key={m} value={m}>
                {moodLabel[m]}
              </option>
            ))}
          </Select>
        )}
      </Field>
      <Field label="Not">{(id) => <Input id={id} value={value.note ?? ""} maxLength={500} onChange={(e) => set("note", e.target.value || null)} />}</Field>
    </div>
  );
}

export function isEmptyFields(fields: DailyReportFields): boolean {
  return Object.values(fields).every((v) => v == null || v === "");
}
