"use client";

import { useEffect, useId, useRef, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { Button } from "./button";
import { Icon, type IconName } from "./icon";
import { useLingering } from "./sheet";

/**
 * Pencereyi uygulama kökünün (`#sb-app`, tasarım değişkenleri buradan iner) sonuna taşır. Böylece bir alt sayfanın
 * ya da kaydırılan bir panelin içinden açılsa da ekranın ortasında ve her şeyin üstünde durur.
 */
export function AppPortal({ children }: { children: ReactNode }) {
  if (typeof document === "undefined") return null;
  const target = document.getElementById("sb-app") ?? document.body;
  return createPortal(children, target);
}

/**
 * Ortada açılan kısa pencere (`.dlg`): onay ve uyarılar için. Seçenek listeleri ve formlar alttan açılan [Sheet] ile
 * gösterilir. Arkada alt sayfayla aynı bulanık perde (`.sh-bd`) vardır; perdeye dokununca ya da Esc ile kapanır
 * ([locked] iken kapanmaz, ör. istek sürerken).
 */
export function Dialog({
  open,
  onClose,
  title,
  icon,
  danger,
  locked = false,
  describedBy,
  children,
}: {
  open: boolean;
  onClose: () => void;
  title?: ReactNode;
  icon?: IconName;
  danger?: boolean;
  locked?: boolean;
  describedBy?: string;
  children?: ReactNode;
}) {
  const titleId = useId();
  const panel = useRef<HTMLDivElement>(null);
  // Kapanırken içerik, çıkış animasyonu bitene kadar son hâliyle kalır (pencere boşalıp titremez).
  const shown = useLingering(open, { title, children });

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && !locked && onClose();
    window.addEventListener("keydown", onKey);
    panel.current?.focus();
    return () => window.removeEventListener("keydown", onKey);
  }, [open, locked, onClose]);

  return (
    <AppPortal>
      <div className={`sh dlg${open ? " on" : ""}`} aria-hidden={!open} inert={!open}>
        <div className="sh-bd" data-testid="dialog-backdrop" onClick={() => !locked && onClose()} />
        <div
          ref={panel}
          className="dlg-p"
          role="alertdialog"
          aria-modal="true"
          aria-labelledby={shown?.title ? titleId : undefined}
          aria-describedby={describedBy}
          tabIndex={-1}
        >
          {icon && (
            <span className={`dlg-ic${danger ? " bad" : ""}`} aria-hidden>
              <Icon name={icon} size={30} />
            </span>
          )}
          {shown?.title && <h3 id={titleId}>{shown.title}</h3>}
          {shown?.children}
        </div>
      </div>
    </AppPortal>
  );
}

/**
 * Kısa onay penceresi: başlık, açıklama, isteğe bağlı ek alan (ör. gerekçe), onay ve vazgeç düğmeleri. [danger] ise
 * onay düğmesi kırmızıdır. Onaylayınca [onConfirm] çağrılır; pencereyi kapatmak çağıranın işidir.
 */
export function ConfirmDialog({
  open,
  title,
  message,
  confirmLabel,
  onConfirm,
  onClose,
  danger,
  icon,
  busy = false,
  cancelLabel = "Vazgeç",
  children,
}: {
  open: boolean;
  title: ReactNode;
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
  const messageId = useId();
  return (
    <Dialog open={open} onClose={onClose} title={title} icon={icon} danger={danger} locked={busy} describedBy={message ? messageId : undefined}>
      {message && (
        <p id={messageId} className="dlg-m">
          {message}
        </p>
      )}
      {children && <div className="dlg-x">{children}</div>}
      <div className="dlg-b">
        <Button variant={danger ? "danger" : "primary"} fill busy={busy} onClick={onConfirm}>
          {confirmLabel}
        </Button>
        <Button variant="ghost" fill disabled={busy} onClick={onClose}>
          {cancelLabel}
        </Button>
      </div>
    </Dialog>
  );
}
