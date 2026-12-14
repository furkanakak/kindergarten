"use client";

import { useEffect, useId, useRef, type CSSProperties, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { Button } from "./button";
import { Icon, type IconName } from "./icon";

/**
 * Pencereyi uygulama kökünün (`#sb-app`, tasarım değişkenleri buradan iner) sonuna taşır. Böylece bir alt sayfanın
 * ya da kaydırılan bir panelin içinden açılsa da ekranın ortasında ve her şeyin üstünde durur.
 */
export function AppPortal({ children }: { children: ReactNode }) {
  if (typeof document === "undefined") return null;
  const target = document.getElementById("sb-app") ?? document.body;
  return createPortal(children, target);
}

/** Alt sayfanın arka planıyla aynı (`.sh-bd`): hafif karartma ve bulanıklık. */
const backdrop: CSSProperties = {
  position: "fixed",
  inset: 0,
  background: "rgba(20,16,40,.25)",
  WebkitBackdropFilter: "blur(12px) saturate(1.4)",
  backdropFilter: "blur(12px) saturate(1.4)",
};

const panel: CSSProperties = {
  position: "relative",
  width: "min(400px, calc(100vw - 40px))",
  background: "var(--surface)",
  borderRadius: 30,
  padding: "24px 22px 18px",
  boxShadow: "0 16px 40px -10px rgba(0,0,0,.25)",
  display: "grid",
  gap: 12,
  justifyItems: "center",
  textAlign: "center",
};

/**
 * Ortada açılan kısa onay penceresi: başlık, açıklama, isteğe bağlı ek alan (ör. gerekçe), onay ve vazgeç.
 * Arkaya dokununca ya da Esc ile kapanır. Seçenek listeleri ve uzun formlar için alt sayfa ([Sheet]) kullanılır.
 */
export function ConfirmDialog({
  open,
  title,
  message,
  confirmLabel,
  onConfirm,
  onClose,
  danger = false,
  icon,
  busy = false,
  cancelLabel = "Vazgeç",
  children,
}: {
  open: boolean;
  title: string;
  message?: ReactNode;
  confirmLabel: string;
  onConfirm: () => void;
  onClose: () => void;
  danger?: boolean;
  icon?: IconName;
  busy?: boolean;
  cancelLabel?: string;
  /** Açıklamanın altında gösterilecek ek içerik (ör. isteğe bağlı gerekçe alanı). */
  children?: ReactNode;
}) {
  const titleId = useId();
  const messageId = useId();
  const box = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && !busy && onClose();
    window.addEventListener("keydown", onKey);
    box.current?.focus();
    return () => window.removeEventListener("keydown", onKey);
  }, [open, busy, onClose]);

  if (!open) return null;
  const tone = danger ? "var(--danger)" : "var(--brand)";
  return (
    <AppPortal>
      <div style={{ position: "fixed", inset: 0, zIndex: 60, display: "grid", placeItems: "center" }}>
        <div style={backdrop} onClick={() => !busy && onClose()} data-testid="dialog-backdrop" />
        <div
          ref={box}
          role="alertdialog"
          aria-modal="true"
          aria-labelledby={titleId}
          aria-describedby={message ? messageId : undefined}
          tabIndex={-1}
          style={panel}
        >
          {icon && (
            <span
              aria-hidden
              style={{ width: 56, height: 56, borderRadius: 18, display: "grid", placeItems: "center", background: `color-mix(in srgb, ${tone} 16%, var(--surface))` }}
            >
              <Icon name={icon} size={30} color={tone} />
            </span>
          )}
          <h2 id={titleId} style={{ fontFamily: "var(--fh)", fontSize: 22, fontWeight: 800 }}>
            {title}
          </h2>
          {message && (
            <p id={messageId} className="muted">
              {message}
            </p>
          )}
          {children && <div style={{ width: "100%", textAlign: "left" }}>{children}</div>}
          <div className="grid w-full gap-1" style={{ marginTop: 6 }}>
            <Button variant={danger ? "danger" : "primary"} fill busy={busy} onClick={onConfirm}>
              {confirmLabel}
            </Button>
            <Button variant="ghost" fill disabled={busy} onClick={onClose}>
              {cancelLabel}
            </Button>
          </div>
        </div>
      </div>
    </AppPortal>
  );
}
