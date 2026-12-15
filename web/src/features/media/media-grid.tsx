"use client";

import { useState } from "react";
import type { MediaDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { formatDateTime } from "@/lib/format";
import { VideoPlayer } from "@/lib/media/video-player";
import { Button } from "@/components/ui/button";
import { Icon } from "@/components/ui/icon";
import { RemoteImage } from "@/components/ui/remote-image";

/** Fotoğraf ve video ızgarası (prototipteki albüm: `.grid3` içinde kare `.thumb`); tıklanınca büyük görünüm (video oynatıcıyla). */
export function MediaGrid({ items }: { items: MediaDto[] }) {
  const [openIndex, setOpenIndex] = useState<number | null>(null);
  const open = openIndex === null ? null : items[openIndex];

  return (
    <>
      <ul className="grid3" style={{ gap: 6 }}>
        {items.map((item, index) => (
          <li key={item.id}>
            <button
              type="button"
              onClick={() => setOpenIndex(index)}
              className="thumb"
              aria-label={item.caption ?? (item.kind === "VIDEO" ? "Video" : "Fotoğraf")}
            >
              {item.kind === "VIDEO" ? (
                <>
                  {item.thumbnailUrl ? (
                    <RemoteImage src={item.thumbnailUrl} alt="" className="size-full object-cover" />
                  ) : (
                    <span className="grid size-full place-items-center" style={{ background: "color-mix(in srgb, var(--ink) 80%, transparent)" }} />
                  )}
                  <span className="mini">
                    <Icon name="tri" size={14} />
                  </span>
                </>
              ) : (
                <RemoteImage src={item.url} alt={item.caption ?? ""} className="size-full object-cover" />
              )}
            </button>
          </li>
        ))}
      </ul>
      {open && openIndex !== null && (
        <MediaViewer
          item={open}
          onClose={() => setOpenIndex(null)}
          onPrevious={openIndex > 0 ? () => setOpenIndex(openIndex - 1) : undefined}
          onNext={openIndex < items.length - 1 ? () => setOpenIndex(openIndex + 1) : undefined}
        />
      )}
    </>
  );
}

function MediaViewer({ item, onClose, onPrevious, onNext }: { item: MediaDto; onClose: () => void; onPrevious?: () => void; onNext?: () => void }) {
  const { timeZone } = useSession();
  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label={item.caption ?? "Medya"}
      className="fixed inset-0 z-50 flex flex-col p-4"
      style={{ background: "rgba(20, 12, 28, .92)", color: "#fff" }}
      onKeyDown={(e) => {
        if (e.key === "Escape") onClose();
        if (e.key === "ArrowLeft") onPrevious?.();
        if (e.key === "ArrowRight") onNext?.();
      }}
    >
      <div className="flex items-center justify-between gap-3">
        <div className="min-w-0">
          <p className="truncate" style={{ font: "800 16px var(--fh)" }}>
            {item.caption}
          </p>
          <small style={{ opacity: 0.75 }}>
            {item.uploadedByName} · {formatDateTime(item.createdAt, timeZone)}
            {(item.taggedNames?.length ?? 0) > 0 && ` · ${item.taggedNames?.join(", ")}`}
          </small>
        </div>
        <Button variant="neutral" size="sm" icon="x" onClick={onClose} autoFocus>
          Kapat
        </Button>
      </div>
      <div className="flex min-h-0 flex-1 items-center justify-center gap-2 py-4">
        <Button variant="ghost" icon="back" style={{ color: "#fff" }} disabled={!onPrevious} onClick={onPrevious} aria-label="Önceki" />
        <div className="flex max-h-full min-w-0 flex-1 items-center justify-center">
          {item.kind === "VIDEO" ? (
            <VideoPlayer key={item.id} src={item.url} contentType={item.contentType} title={item.caption ?? "Video"} className="max-h-[75vh] max-w-full rounded-[var(--rs)]" />
          ) : (
            <RemoteImage src={item.url} alt={item.caption ?? ""} className="max-h-[75vh] max-w-full rounded-[var(--rs)] object-contain" />
          )}
        </div>
        <Button variant="ghost" icon="chev" style={{ color: "#fff" }} disabled={!onNext} onClick={onNext} aria-label="Sonraki" />
      </div>
    </div>
  );
}
