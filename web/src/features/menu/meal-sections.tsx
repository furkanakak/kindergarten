import type { CSSProperties, ReactNode } from "react";
import type { MenuDayDto } from "@/api/schema";
import { Icon, moduleColor, type IconName } from "@/components/ui/icon";

export type Meal = "breakfast" | "lunch" | "snack";

/** Öğünler: anahtar, ad ve küçük ikon (rengi ikonun modül rengi). */
export const MEALS: readonly { meal: Meal; label: string; icon: IconName }[] = [
  { meal: "breakfast", label: "Kahvaltı", icon: "star" },
  { meal: "lunch", label: "Öğle", icon: "meal" },
  { meal: "snack", label: "İkindi", icon: "tmpl" },
];

/**
 * Günün öğünleri (tek kartın içi): her öğün kendi yumuşak köşeli bölmesinde, öğün renginin çok açık tonunda; solda
 * küçük öğün ikonu, üstte küçük kalın soluk öğün adı, altında mürekkep renginde yemekler. `end` bir öğünün sağına ek
 * koyar (ana sayfada yenen miktar). Ana sayfadaki menü kartı ve yemek listesi aynı görünümü kullanır.
 */
export function MealSections({ menu, end }: { menu?: Partial<Pick<MenuDayDto, Meal>> | null; end?: (meal: Meal) => ReactNode }) {
  const rows = MEALS.map((m) => ({ ...m, food: menu?.[m.meal] ?? "", extra: end?.(m.meal) })).filter((m) => m.food || m.extra);
  return (
    <ul className="grid gap-2" aria-label="Öğünler">
      {rows.map(({ meal, label, icon, food, extra }) => (
        <li
          key={meal}
          style={
            {
              display: "flex",
              alignItems: "center",
              gap: 12,
              padding: "10px 12px",
              borderRadius: 18,
              background: `color-mix(in srgb, ${moduleColor(icon)} 9%, var(--surface))`,
            } as CSSProperties
          }
        >
          <span style={{ width: 38, height: 38, flex: "none", display: "grid", placeItems: "center", borderRadius: 13, background: "var(--surface)" }}>
            <Icon name={icon} size={22} />
          </span>
          <span className="grid min-w-0 flex-1" style={{ gap: 1 }}>
            <small style={{ fontWeight: 800, color: "var(--muted)", fontSize: 12 }}>{label}</small>
            {food && <span style={{ fontWeight: 700, color: "var(--ink)" }}>{food}</span>}
          </span>
          {extra}
        </li>
      ))}
    </ul>
  );
}
