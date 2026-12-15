import type { ButtonHTMLAttributes } from "react";
import { Icon, type IconName } from "./icon";

type Variant = "primary" | "secondary" | "danger" | "dangerOutline" | "ghost" | "neutral";

/**
 * Şeker Bulut düğmeleri (`.btn`): hap biçimli, Baloo 16/700, 50 yükseklik; dolu olanların altında koyu bir "kalınlık"
 * vardır ve basınca ona iner (seker-bulut.css). p: marka, s: açık marka, d: tehlike, g: yüzey, t: yalnız yazı.
 */
const variants: Record<Variant, string> = {
  primary: "p",
  secondary: "s",
  danger: "d",
  /** Geri alınabilir ama dikkat isteyen işlemin ilk adımı (ör. "Sistemden çıkar"); onay ayrıca istenir. */
  dangerOutline: "g text-[var(--danger-ink)]",
  neutral: "g",
  ghost: "t",
};

export interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
  size?: "sm" | "md";
  busy?: boolean;
  /** Yazının solundaki ikon. */
  icon?: IconName;
  /** Satırı doldurur (`.btn.w`). */
  fill?: boolean;
}

export function Button({ variant = "primary", size = "md", busy = false, icon, fill, disabled, className = "", children, ...rest }: ButtonProps) {
  const hasText = children !== undefined && children !== null && children !== false;
  const classes = ["btn", variants[variant], size === "sm" && "sm", icon && !hasText && "i", fill && "w", className].filter(Boolean).join(" ");
  return (
    <button type="button" {...rest} disabled={disabled || busy} aria-busy={busy || undefined} className={classes}>
      {busy ? <span className="spin" aria-hidden /> : icon && <Icon name={icon} />}
      {hasText && <span>{children}</span>}
    </button>
  );
}
