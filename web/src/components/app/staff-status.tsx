"use client";

import { useState, type CSSProperties, type FormEvent } from "react";
import type { StaffAccessEventDto, StaffStatusChangeDto } from "@/api/schema";
import { formatDateTime } from "@/lib/format";
import { staffAccessActionLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { ErrorNotice } from "@/components/ui/feedback";
import { Field, Textarea } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Sheet } from "@/components/ui/sheet";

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
      <div className="grid gap-2">
        <Button
          size="sm"
          variant="secondary"
          icon="back"
          busy={props.busy}
          onClick={() => {
            if (!window.confirm(`${props.name} hesabı geri açılsın mı? Kişi yeniden giriş yapabilir.`)) return;
            setConfirming(false);
            props.onReactivate();
          }}
        >
          Geri aç
        </Button>
        {props.error != null && <ErrorNotice error={props.error} />}
      </div>
    );
  }

  const submit = (event: FormEvent) => {
    event.preventDefault();
    props.onDeactivate(reason.trim() || null);
  };
  // Onay alt sayfada sorulur (prototip `.sh`): ne olacağı yazılı, gerekçe isteğe bağlı.
  return (
    <>
      <Button size="sm" variant="dangerOutline" icon="out" onClick={() => setConfirming(true)}>
        Sistemden çıkar
      </Button>
      <Sheet open={confirming} onClose={() => setConfirming(false)} title="Sistemden çıkar">
        <form onSubmit={submit} className="grid gap-3">
          <div className="card flat row" style={{ display: "flex", gap: 12, flexWrap: "nowrap", alignItems: "flex-start", background: "color-mix(in srgb, var(--danger) 9%, var(--surface))" }}>
            <Icon name="tri" color="var(--danger)" />
            <p>
              <strong>{props.name}</strong> sistemden çıkarılacak: açık oturumları hemen kapanır, bir daha giriş yapamaz. Hesap ve geçmiş kayıtları
              silinmez; gerekirse geri açılabilir.
            </p>
          </div>
          <Field label="Gerekçe (isteğe bağlı)">
            {(id) => <Textarea id={id} rows={2} maxLength={MAX_REASON} placeholder="Ör. işten ayrıldı" value={reason} onChange={(e) => setReason(e.target.value)} />}
          </Field>
          {props.error != null && <ErrorNotice error={props.error} />}
          <div className="btns">
            <Button type="submit" variant="danger" icon="out" busy={props.busy}>
              Sistemden çıkar
            </Button>
            <Button variant="ghost" onClick={() => setConfirming(false)}>
              Vazgeç
            </Button>
          </div>
        </form>
      </Sheet>
    </>
  );
}

/** Kişinin son çıkarma / geri açma bilgisi: kim, ne zaman, neden. */
export function StaffStatusNote({ change, timeZone }: { change: StaffStatusChangeDto; timeZone: string }) {
  return (
    <p className="note">
      {change.active ? "Geri açıldı" : "Sistemden çıkarıldı"}: {change.by} · {formatDateTime(change.at, timeZone)}
      {change.reason ? ` — ${change.reason}` : ""}
    </p>
  );
}

/** Yetki değişiklik kaydı: kim, kimin, neyini, ne zaman. */
export function StaffAccessLogList({ events, timeZone }: { events: StaffAccessEventDto[]; timeZone: string }) {
  if (events.length === 0) return <p className="muted">Henüz kayıt yok.</p>;
  return (
    <ul className="list">
      {events.map((e) => (
        <li key={e.id} className="tile" style={{ "--cx": moduleColor("lock") } as CSSProperties}>
          <span className="tile-ic">
            <Icon name="lock" />
          </span>
          <span className="tile-tx min-w-0">
            <b>
              {e.userName} · {staffAccessActionLabel[e.action]}
              {e.detail ? `: ${e.detail}` : ""}
            </b>
            <small>
              {e.by} · {formatDateTime(e.at, timeZone)}
              {e.reason ? ` — ${e.reason}` : ""}
            </small>
          </span>
        </li>
      ))}
    </ul>
  );
}
