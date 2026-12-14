"use client";

import { useState, type FormEvent } from "react";
import type { StaffAccessEventDto, StaffStatusChangeDto } from "@/api/schema";
import { formatDateTime } from "@/lib/format";
import { staffAccessActionLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { ErrorNotice } from "@/components/ui/feedback";
import { Field, Textarea } from "@/components/ui/form";

/** Sunucudaki sınır (StaffStatusRequest.MAX_REASON_LENGTH). */
const MAX_REASON = 300;

/**
 * "Sistemden çıkar" ve "Geri aç". Kurum Paneli ve Platform Yönetimi aynı bileşeni kullanır; çağrıyı dışarıdan alır.
 * Çıkarmadan önce ne olacağı yazılır ve isteğe bağlı gerekçe sorulur. Hesap silinmez, pasife alınır.
 */
export function StaffStatusControl(props: {
  name: string;
  active: boolean;
  busy: boolean;
  error: unknown;
  onDeactivate: (reason: string | null) => void;
  onReactivate: () => void;
}) {
  const [confirming, setConfirming] = useState(false);
  const [reason, setReason] = useState("");

  if (!props.active) {
    return (
      <div className="space-y-2">
        <Button
          size="sm"
          variant="secondary"
          busy={props.busy}
          onClick={() => {
            if (window.confirm(`${props.name} hesabı geri açılsın mı? Kişi yeniden giriş yapabilir.`)) props.onReactivate();
          }}
        >
          Geri aç
        </Button>
        {props.error != null && <ErrorNotice error={props.error} />}
      </div>
    );
  }

  if (!confirming) {
    return (
      <Button size="sm" variant="dangerOutline" onClick={() => setConfirming(true)}>
        Sistemden çıkar
      </Button>
    );
  }

  const submit = (event: FormEvent) => {
    event.preventDefault();
    props.onDeactivate(reason.trim() || null);
  };
  return (
    <form onSubmit={submit} className="w-full space-y-2 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-900">
      <p>
        <strong>{props.name}</strong> sistemden çıkarılacak: açık oturumları hemen kapanır, bir daha giriş yapamaz. Hesap ve
        geçmiş kayıtları silinmez; gerekirse geri açılabilir.
      </p>
      <Field label="Gerekçe (isteğe bağlı)">
        {(id) => <Textarea id={id} rows={2} maxLength={MAX_REASON} placeholder="Ör. işten ayrıldı" value={reason} onChange={(e) => setReason(e.target.value)} />}
      </Field>
      {props.error != null && <ErrorNotice error={props.error} />}
      <div className="flex gap-2">
        <Button type="submit" size="sm" variant="danger" busy={props.busy}>
          Sistemden çıkar
        </Button>
        <Button size="sm" variant="ghost" onClick={() => setConfirming(false)}>
          Vazgeç
        </Button>
      </div>
    </form>
  );
}

/** Kişinin son çıkarma / geri açma bilgisi: kim, ne zaman, neden. */
export function StaffStatusNote({ change, timeZone }: { change: StaffStatusChangeDto; timeZone: string }) {
  return (
    <p className="text-xs text-stone-500">
      {change.active ? "Geri açıldı" : "Sistemden çıkarıldı"}: {change.by} · {formatDateTime(change.at, timeZone)}
      {change.reason ? ` — ${change.reason}` : ""}
    </p>
  );
}

/** Yetki değişiklik kaydı: kim, kimin, neyini, ne zaman. */
export function StaffAccessLogList({ events, timeZone }: { events: StaffAccessEventDto[]; timeZone: string }) {
  if (events.length === 0) return <p className="text-sm text-stone-500">Henüz kayıt yok.</p>;
  return (
    <ul className="divide-y divide-stone-100 text-sm">
      {events.map((e) => (
        <li key={e.id} className="py-2">
          <p>
            <strong>{e.userName}</strong> · {staffAccessActionLabel[e.action]}
            {e.detail ? `: ${e.detail}` : ""}
          </p>
          <p className="text-xs text-stone-500">
            {e.by} · {formatDateTime(e.at, timeZone)}
            {e.reason ? ` — ${e.reason}` : ""}
          </p>
        </li>
      ))}
    </ul>
  );
}
