import type { ButtonHTMLAttributes } from "react";

type Variant = "primary" | "secondary" | "danger" | "dangerOutline" | "ghost";

/** Şeker Bulut düğmeleri: hap biçimli; dolu olanlar alttan gölgeli ve basınca iner (globals.css `.candy`). */
const variants: Record<Variant, string> = {
  primary: "candy bg-brand text-brand-contrast hover:brightness-105",
  secondary: "candy bg-white text-stone-800 [--ledge:var(--color-stone-200)] hover:bg-stone-50",
  danger: "candy bg-red-600 text-white [--ledge:#8f1d1d] hover:bg-red-700",
  /** Geri alınabilir ama dikkat isteyen işlemin ilk adımı (ör. "Sistemden çıkar"); onay ayrıca istenir. */
  dangerOutline: "border border-red-300 bg-white text-red-700 hover:bg-red-50",
  ghost: "text-stone-700 hover:bg-stone-100",
};

export interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
  size?: "sm" | "md";
  busy?: boolean;
}

export function Button({ variant = "primary", size = "md", busy = false, disabled, className = "", children, ...rest }: ButtonProps) {
  const sizing = size === "sm" ? "px-3 py-1 text-sm" : "px-5 py-2 text-sm";
  return (
    <button
      type="button"
      {...rest}
      disabled={disabled || busy}
      aria-busy={busy || undefined}
      className={`inline-flex items-center justify-center gap-2 rounded-full font-bold transition disabled:cursor-not-allowed disabled:opacity-50 ${sizing} ${variants[variant]} ${className}`}
    >
      {busy && <span className="size-3.5 animate-spin rounded-full border-2 border-current border-t-transparent" aria-hidden />}
      {children}
    </button>
  );
}
