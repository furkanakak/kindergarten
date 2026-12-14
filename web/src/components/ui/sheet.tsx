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
  // Kapanırken içerik, sayfa aşağı kayıp gidene kadar yerinde kalır; yoksa sayfa önce boşalır, sonra kayar (titreme).
  const shown = useLingering(open, { title, children });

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
      <div ref={panel} className="sh-p" role="dialog" aria-modal="true" aria-labelledby={shown?.title ? titleId : undefined} tabIndex={-1}>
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
          {shown?.title && <h3 id={titleId}>{shown.title}</h3>}
          {shown?.children}
        </div>
      </div>
    </div>
  );
}

/**
 * Açıkken [value]'yu, kapanınca da çıkış animasyonu ([ms]) bitene kadar açılıştaki değeri döner; sonra null. Alt sayfa
 * ve ortadaki pencere bununla kapanırken boşalmaz. Açılışta içerik yeniden kurulur (form her açılışta temiz başlar).
 */
export function useLingering<T>(open: boolean, value: T, ms = 550): T | null {
  const [state, setState] = useState<{ open: boolean; kept: T | null; gone: boolean }>({ open, kept: open ? value : null, gone: !open });
  // Önceki çizimden bilgi saklama kalıbı: açılıp kapanma anında durum çizim sırasında güncellenir.
  if (state.open !== open) setState({ open, kept: open ? value : state.kept, gone: false });
  useEffect(() => {
    if (open || state.gone) return;
    const timer = setTimeout(() => setState((s) => (s.open ? s : { open: false, kept: null, gone: true })), ms);
    return () => clearTimeout(timer);
  }, [open, state.gone, ms]);
  return open ? value : state.kept;
}
