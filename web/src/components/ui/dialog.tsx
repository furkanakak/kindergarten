"use client";

import { useEffect, useId, useRef, type ReactNode } from "react";
import { Button } from "./button";
import { Icon, type IconName } from "./icon";
import { useLingering } from "./sheet";

/**
 * Ortada açılan kısa pencere (`.dlg`): onay ve uyarılar için. Seçenek listeleri ve formlar alttan açılan [Sheet] ile
 * gösterilir. Arkada alt sayfayla aynı bulanık perde (`.sh-bd`) vardır; perdeye dokununca ya da Esc ile kapanır.
 */
export function Dialog({
  open,
  onClose,
  title,
  icon,
  danger,
  children,
}: {
  open: boolean;
  onClose: () => void;
  title?: ReactNode;
  icon?: IconName;
  danger?: boolean;
  children?: ReactNode;
}) {
  const titleId = useId();
  const panel = useRef<HTMLDivElement>(null);
  // Kapanırken içerik, çıkış animasyonu bitene kadar son hâliyle kalır (pencere boşalıp titremez).
  const shown = useLingering(open, { title, children });

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && onClose();
    window.addEventListener("keydown", onKey);
    panel.current?.focus();
    return () => window.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  return (
    <div className={`sh dlg${open ? " on" : ""}`} aria-hidden={!open} inert={!open}>
      <div className="sh-bd" onClick={onClose} />
      <div ref={panel} className="dlg-p" role="alertdialog" aria-modal="true" aria-labelledby={shown?.title ? titleId : undefined} tabIndex={-1}>
        {icon && (
          <span className={`dlg-ic${danger ? " bad" : ""}`} aria-hidden>
            <Icon name={icon} size={30} />
          </span>
        )}
        {shown?.title && <h3 id={titleId}>{shown.title}</h3>}
        {shown?.children}
      </div>
    </div>
  );
}

/**
 * Kısa onay penceresi: başlık, açıklama, onay ve vazgeç düğmeleri. [danger] ise onay düğmesi kırmızıdır.
 * Onaylayınca [onConfirm] çağrılır; pencereyi kapatmak çağıranın işidir.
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
  busy,
  cancelLabel = "Vazgeç",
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
}) {
  return (
    <Dialog open={open} onClose={onClose} title={title} icon={icon} danger={danger}>
      {message && <p className="dlg-m">{message}</p>}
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
