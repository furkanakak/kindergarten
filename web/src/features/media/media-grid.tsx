"use client";

import { useState } from "react";
import type { MediaDto } from "@/api/schema";
import { useSession } from "@/components/app/session-context";
import { formatDateTime } from "@/lib/format";
import { VideoPlayer } from "@/lib/media/video-player";
import { Button } from "@/components/ui/button";
import { RemoteImage } from "@/components/ui/remote-image";

/** Fotoğraf ve video ızgarası; tıklanınca büyük görünüm (video oynatıcıyla). */
export function MediaGrid({ items }: { items: MediaDto[] }) {
  const [openIndex, setOpenIndex] = useState<number | null>(null);
  const open = openIndex === null ? null : items[openIndex];

  return (
    <>
      <ul className="grid grid-cols-2 gap-2 sm:grid-cols-3 lg:grid-cols-4">
        {items.map((item, index) => (
          <li key={item.id}>
            <button
              type="button"
              onClick={() => setOpenIndex(index)}
              className="group relative block aspect-square w-full overflow-hidden rounded-lg bg-stone-200"
              aria-label={item.caption ?? (item.kind === "VIDEO" ? "Video" : "Fotoğraf")}
            >
              {item.kind === "VIDEO" ? (
                <span className="flex size-full items-center justify-center bg-stone-800 text-3xl text-white">▶</span>
              ) : (
                <RemoteImage src={item.url} alt={item.caption ?? ""} className="size-full object-cover transition group-hover:scale-105" />
              )}
              {item.caption && (
                <span className="absolute inset-x-0 bottom-0 truncate bg-black/50 px-2 py-1 text-left text-xs text-white">{item.caption}</span>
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
      className="fixed inset-0 z-50 flex flex-col bg-black/90 p-4 text-white"
      onKeyDown={(e) => {
        if (e.key === "Escape") onClose();
        if (e.key === "ArrowLeft") onPrevious?.();
        if (e.key === "ArrowRight") onNext?.();
      }}
    >
      <div className="flex items-center justify-between gap-3">
        <div className="min-w-0 text-sm">
          <p className="truncate font-medium">{item.caption}</p>
          <p className="text-white/70">
            {item.uploadedByName} · {formatDateTime(item.createdAt, timeZone)}
            {item.taggedNames.length > 0 && ` · ${item.taggedNames.join(", ")}`}
          </p>
        </div>
        <Button variant="secondary" size="sm" onClick={onClose} autoFocus>
          Kapat
        </Button>
      </div>
      <div className="flex min-h-0 flex-1 items-center justify-center gap-2 py-4">
        <Button variant="ghost" className="text-white hover:bg-white/10" disabled={!onPrevious} onClick={onPrevious} aria-label="Önceki">
          ‹
        </Button>
        <div className="flex max-h-full min-w-0 flex-1 items-center justify-center">
          {item.kind === "VIDEO" ? (
            <VideoPlayer key={item.id} src={item.url} contentType={item.contentType} title={item.caption ?? "Video"} className="max-h-[75vh] max-w-full" />
          ) : (
            <RemoteImage src={item.url} alt={item.caption ?? ""} className="max-h-[75vh] max-w-full object-contain" />
          )}
        </div>
        <Button variant="ghost" className="text-white hover:bg-white/10" disabled={!onNext} onClick={onNext} aria-label="Sonraki">
          ›
        </Button>
      </div>
    </div>
  );
}
