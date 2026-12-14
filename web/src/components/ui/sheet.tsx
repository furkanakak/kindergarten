"use client";

import { useEffect, useId, useRef, useState, type ReactNode } from "react";

/**
 * Şeker Bulut alt sayfası (`.sh`): bulanık arka plan, kenarlardan 10 içeride, 34 köşeli panel yaylanarak çıkar.
 * Tutamaçtan 110 pikselden fazla aşağı çekilince, arka plana dokununca ya da Esc ile kapanır.
 */
export function Sheet({ open, onClose, title, children }: { open: boolean; onClose: () => void; title?: ReactNode; children: ReactNode }) {
  const titleId = useId();
  const panel = useRef<HTMLDivElement>(null);
  const [drag, setDrag] = useState<{ start: number; dy: number } | null>(null);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && onClose();
    window.addEventListener("keydown", onKey);
    panel.current?.focus();
    return () => window.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  return (
    <div
      className={`sh${open ? " on" : ""}${drag ? " drag" : ""}`}
      style={drag ? ({ "--dy": `${Math.max(0, drag.dy)}px` } as React.CSSProperties) : undefined}
      aria-hidden={!open}
      inert={!open}
    >
      <div className="sh-bd" onClick={onClose} />
      <div ref={panel} className="sh-p" role="dialog" aria-modal="true" aria-labelledby={title ? titleId : undefined} tabIndex={-1}>
        <div
          className="sh-h"
          onPointerDown={(e) => {
            e.currentTarget.setPointerCapture(e.pointerId);
            setDrag({ start: e.clientY, dy: 0 });
          }}
          onPointerMove={(e) => drag && setDrag({ ...drag, dy: e.clientY - drag.start })}
          onPointerUp={() => {
            if (drag && drag.dy > 110) onClose();
            setDrag(null);
          }}
          onPointerCancel={() => setDrag(null)}
        >
          <i />
        </div>
        <div className="sh-c">
          {title && <h3 id={titleId}>{title}</h3>}
          {open && children}
        </div>
      </div>
    </div>
  );
}
