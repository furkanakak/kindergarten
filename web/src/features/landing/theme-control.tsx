"use client";

import { useRef, useSyncExternalStore, type KeyboardEvent } from "react";
import { readChoice, setChoice, subscribeChoice, themeChoices, type ThemeChoice } from "@/lib/landing-theme";

const icons: Record<ThemeChoice, string> = {
  system: "M4 5h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM9 20h6M12 17v3",
  light: "M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8zM12 2v2M12 20v2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M2 12h2M20 12h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4",
  dark: "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z",
};

/**
 * Tema seçici: Sistem / Açık / Koyu. Erişilebilir tek seçimli grup (radiogroup): Tab ile gruba girilir, oklarla
 * seçenek değişir; seçili olan `aria-checked` taşır. Üst menüde ve mobil menüde iki kopya olabilir; ikisi eşit kalır.
 * Platform Yönetimi paneli de aynı tercihi kullanır; orada `base="sb-theme"` ile Şeker Bulut görünümünü alır.
 */
export function ThemeControl({ className = "", base = "lp-theme" }: { className?: string; base?: "lp-theme" | "sb-theme" }) {
  const choice = useSyncExternalStore(subscribeChoice, readChoice, () => "system" as ThemeChoice);
  const refs = useRef<(HTMLButtonElement | null)[]>([]);

  const onKeyDown = (e: KeyboardEvent<HTMLDivElement>) => {
    const step = e.key === "ArrowRight" || e.key === "ArrowDown" ? 1 : e.key === "ArrowLeft" || e.key === "ArrowUp" ? -1 : 0;
    if (!step) return;
    e.preventDefault();
    const index = themeChoices.findIndex((c) => c.value === choice);
    const next = (index + step + themeChoices.length) % themeChoices.length;
    setChoice(themeChoices[next].value);
    refs.current[next]?.focus();
  };

  return (
    <div role="radiogroup" aria-label="Tema" className={`${base} ${className}`} onKeyDown={onKeyDown}>
      {themeChoices.map((c, i) => {
        const checked = c.value === choice;
        return (
          <button
            key={c.value}
            ref={(el) => {
              refs.current[i] = el;
            }}
            type="button"
            role="radio"
            aria-checked={checked}
            tabIndex={checked ? 0 : -1}
            title={c.label}
            onClick={() => setChoice(c.value)}
          >
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d={icons[c.value]} />
            </svg>
            <span className={`${base}-label`}>{c.label}</span>
          </button>
        );
      })}
    </div>
  );
}
