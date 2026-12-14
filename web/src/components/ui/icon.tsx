import type { CSSProperties } from "react";
import { ICONS, MODULE_COLORS, type IconName } from "./icons-data";

export type { IconName };

/** İkonun modül rengi (`RC`); listede olmayanlar kurum renginde. */
export function moduleColor(name: IconName): string {
  return MODULE_COLORS[name] ?? "var(--brand)";
}

/**
 * Şeker Bulut ikonu. İki tonlu ikonlar: dolgu yolları modül renginin %32'siyle boyanır, bütün yollar modül renginin
 * %60'ı ile yazı renginin karışımıyla 2 kalınlıkta çizilir. Çizgi ikonları (geri, artı, ok…) yazının renginde, 2.4 kalınlıkta.
 * Ekran okuyucudan gizlidir; anlamı düğmenin `aria-label`'ı ya da yanındaki yazı taşır.
 */
export function Icon({ name, size = 24, color, className, style }: { name: IconName; size?: number; color?: string; className?: string; style?: CSSProperties }) {
  const icon = ICONS[name];
  if ("u" in icon) {
    return (
      <svg
        viewBox="0 0 24 24"
        width={size}
        height={size}
        aria-hidden="true"
        className={className}
        style={{ fill: "solid" in icon ? "currentColor" : "none", stroke: "currentColor", strokeWidth: 2.4, strokeLinecap: "round", strokeLinejoin: "round", flexShrink: 0, ...style }}
      >
        <path d={icon.u} />
      </svg>
    );
  }
  const col = color ?? moduleColor(name);
  const edge = `color-mix(in srgb, ${col} 60%, var(--ink))`;
  return (
    <svg viewBox="0 0 24 24" width={size} height={size} aria-hidden="true" className={className} style={{ flexShrink: 0, ...style }}>
      {icon.f.map((d, i) => (
        <path key={`f${i}`} d={d} style={{ fill: col, fillOpacity: 0.32 }} />
      ))}
      {[...icon.f, ...icon.o, ...icon.l].map((d, i) => (
        <path key={`s${i}`} d={d} style={{ fill: "none", stroke: edge, strokeWidth: 2, strokeLinecap: "round", strokeLinejoin: "round" }} />
      ))}
    </svg>
  );
}
