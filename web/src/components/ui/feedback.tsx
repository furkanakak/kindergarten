"use client";

import type { UseQueryResult } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { errorMessage } from "@/lib/api/client";
import { Button } from "./button";
import { Icon } from "./icon";
import { ILLUSTRATIONS } from "./illustrations-data";

/** Prototipin çizimleri (200×160): boş, hata, tamam. İçerik sabittir (kaynağı illustrations-data.ts). */
export function Illustration({ kind }: { kind: keyof typeof ILLUSTRATIONS }) {
  return <svg className="ill" viewBox="0 0 200 160" aria-hidden="true" dangerouslySetInnerHTML={{ __html: ILLUSTRATIONS[kind] }} />;
}

/** Şeker Bulut yükleniyor (`.ld` / `.la`): marka, nane ve sarı renkte üç zıplayan top. */
export function Loading({ label = "Yükleniyor…" }: { label?: string }) {
  return (
    <div role="status" className="ld">
      <div className="ld-v" aria-hidden>
        <div className="la">
          <i />
          <i />
          <i />
        </div>
      </div>
      {label}
    </div>
  );
}

/** Hata (`.empty-in` + hata çizimi): sunucunun Türkçe mesajı ve isteğe bağlı yeniden deneme. */
export function ErrorNotice({ error, onRetry }: { error: unknown; onRetry?: () => void }) {
  return (
    <div role="alert" className="card flat sb-state">
      <div className="empty-in">
        <Illustration kind="error" />
        <p>{errorMessage(error)}</p>
        {onRetry && (
          <Button variant="secondary" size="sm" icon="back" onClick={onRetry}>
            Yeniden dene
          </Button>
        )}
      </div>
    </div>
  );
}

/** Başarı bildirimi: yeşil rozet tonunda satır. */
export function SuccessNotice({ children }: { children: ReactNode }) {
  return (
    <div role="status" className="sb-ok">
      <Icon name="okay" color="var(--ok)" />
      <span>{children}</span>
    </div>
  );
}

/** Boş durum (`.empty-in` + boş çizimi). */
export function Empty({ children }: { children: ReactNode }) {
  return (
    <div className="sb-state">
      <div className="empty-in">
        <Illustration kind="empty" />
        <p>{children}</p>
      </div>
    </div>
  );
}

/** Bir sorgunun yükleniyor / hata / veri durumlarını tek yerde çözer. */
export function QueryView<T>({ query, children }: { query: UseQueryResult<T>; children: (data: T) => ReactNode }) {
  if (query.isPending) return <Loading />;
  if (query.isError) return <ErrorNotice error={query.error} onRetry={() => query.refetch()} />;
  return <>{children(query.data)}</>;
}
