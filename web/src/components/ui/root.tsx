import type { CSSProperties, ReactNode } from "react";

/** Şeker Bulut kökü: tasarımın renk ve ölçü değişkenleri (`#sb-app.t-a`, bkz. seker-bulut.css) bu öğeden iner. */
export function SekerBulutRoot({ style, className = "", children }: { style?: CSSProperties; className?: string; children: ReactNode }) {
  return (
    <div style={style} className="brand-scope">
      <div id="sb-app" className={`t-a ${className}`}>
        {children}
      </div>
    </div>
  );
}
