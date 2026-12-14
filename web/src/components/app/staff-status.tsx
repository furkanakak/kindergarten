"use client";

import { useState, type CSSProperties } from "react";
import type { StaffAccessEventDto, StaffStatusChangeDto } from "@/api/schema";
import { formatDateTime } from "@/lib/format";
import { staffAccessActionLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { ErrorNotice } from "@/components/ui/feedback";
import { Field, Textarea } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { ConfirmDialog } from "@/components/ui/dialog";

/** Sunucudaki sınır (StaffStatusRequest.MAX_REASON_LENGTH). */
const MAX_REASON = 300;

/**
 * "Sistemden çıkar" ve "Geri aç". Kurum Paneli ve Platform Yönetimi aynı bileşeni kullanır; çağrıyı dışarıdan alır.
 * Onay ortada kısa bir pencerede sorulur: ne olacağı tek cümle, gerekçe isteğe bağlı. Hesap silinmez, pasife alınır.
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
  // İstek bitince (hata yoksa) pencere kapanır.
  const [wasBusy, setWasBusy] = useState(false);
  if (props.busy !== wasBusy) {
    setWasBusy(props.busy);
    if (wasBusy && !props.busy && props.error == null) {
      setConfirming(false);
      setReason("");
    }
  }

  return (
    <div className="grid gap-2">
      {props.active ? (
        <Button variant="dangerOutline" icon="out" onClick={() => setConfirming(true)}>
          Sistemden çıkar
        </Button>
      ) : (
        <Button variant="secondary" icon="back" onClick={() => setConfirming(true)}>
          Geri aç
        </Button>
      )}
      {!confirming && props.error != null && <ErrorNotice error={props.error} />}
      {props.active ? (
        <ConfirmDialog
          open={confirming}
          danger
          icon="out"
          title="Sistemden çıkarılsın mı?"
          message={`${props.name} oturumdan düşer ve giriş yapamaz. Kayıtlar silinmez; geri açılabilir.`}
          confirmLabel="Sistemden çıkar"
          busy={props.busy}
          onConfirm={() => props.onDeactivate(reason.trim() || null)}
          onClose={() => setConfirming(false)}
        >
          <div className="grid gap-2">
            <Field label="Gerekçe (isteğe bağlı)">
              {(id) => <Textarea id={id} rows={2} maxLength={MAX_REASON} placeholder="Ör. işten ayrıldı" value={reason} onChange={(e) => setReason(e.target.value)} />}
            </Field>
            {props.error != null && <ErrorNotice error={props.error} />}
          </div>
        </ConfirmDialog>
      ) : (
        <ConfirmDialog
          open={confirming}
          icon="lock"
          title="Hesap geri açılsın mı?"
          message={`${props.name} yeniden giriş yapabilir.`}
          confirmLabel="Geri aç"
          busy={props.busy}
          onConfirm={props.onReactivate}
          onClose={() => setConfirming(false)}
        >
          {props.error != null && <ErrorNotice error={props.error} />}
        </ConfirmDialog>
      )}
    </div>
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
