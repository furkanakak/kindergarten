"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import type { ContactRequestDto, ContactRequestStatus } from "@/api/schema";
import { contactRequestStatusValues } from "@/api/schema";
import { api, unwrap } from "@/lib/api/client";
import { formatDateTime } from "@/lib/format";
import { contactRequestStatusLabel } from "@/lib/labels";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Select, bareControl } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, PageHeader } from "@/components/ui/layout";
import { PLATFORM_TIME_ZONE, usePlatformSession } from "./platform-shell";

const requestsKey = ["platform-contact-requests"] as const;
const tone: Record<ContactRequestStatus, "brand" | "warning" | "success"> = { NEW: "brand", CALLED: "warning", DONE: "success" };

/**
 * Talepler / İletişim: tanıtım sitesindeki "İletişime geçin" formundan gelen talepler, yeniden eskiye.
 * Ekip talebi karşılarken durumunu Yeni → Arandı → Tamamlandı diye ilerletir. Kurum verisi değildir.
 */
export function ContactRequestsScreen() {
  const [status, setStatus] = useState<ContactRequestStatus | "">("");
  const query = useQuery({
    queryKey: [...requestsKey, status],
    queryFn: () => unwrap(api.GET("/api/platform/contact-requests", { params: { query: { status: status || undefined } } })),
  });
  return (
    <>
      <PageHeader
        title="Talepler / İletişim"
        description="Tanıtım sitesindeki iletişim formundan gelenler."
        color={moduleColor("form")}
        extra={
          <div className="chips" role="group" aria-label="Duruma göre süz">
            <button type="button" className="chip" aria-pressed={status === ""} onClick={() => setStatus("")}>
              Tümü
            </button>
            {contactRequestStatusValues.map((s) => (
              <button key={s} type="button" className="chip" aria-pressed={status === s} onClick={() => setStatus(s)}>
                {contactRequestStatusLabel[s]}
              </button>
            ))}
          </div>
        }
      />
      <QueryView query={query}>{(requests) => (requests.length === 0 ? <Empty>Talep yok.</Empty> : <RequestList requests={requests} />)}</QueryView>
    </>
  );
}

function RequestList({ requests }: { requests: ContactRequestDto[] }) {
  return (
    <ul className="list" aria-label="Talepler">
      {requests.map((r) => (
        <RequestCard key={r.id} request={r} />
      ))}
    </ul>
  );
}

function RequestCard({ request: r }: { request: ContactRequestDto }) {
  const queryClient = useQueryClient();
  const { can } = usePlatformSession();
  const editable = can("PUT /api/platform/contact-requests/{contactRequestId}/status");
  const update = useMutation({
    mutationFn: (status: ContactRequestStatus) =>
      unwrap(api.PUT("/api/platform/contact-requests/{contactRequestId}/status", { params: { path: { contactRequestId: r.id } }, body: { status } })),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: requestsKey }),
  });
  const statusId = `talep-durum-${r.id}`;
  return (
    <li className="card">
      <div className="row between">
        <div className="tile-tx">
          <b>{r.name}</b>
          {r.organizationName && <small>{r.organizationName}</small>}
        </div>
        <Badge tone={tone[r.status]}>{contactRequestStatusLabel[r.status]}</Badge>
      </div>
      <dl className="grid gap-1" style={{ margin: 0 }}>
        <div className="sb-kv">
          <dt>Tarih</dt>
          <dd>{formatDateTime(r.createdAt, PLATFORM_TIME_ZONE)}</dd>
        </div>
        <div className="sb-kv">
          <dt>Telefon</dt>
          <dd>{r.phone ? <a href={`tel:${r.phone.replace(/[^\d+]/g, "")}`}>{r.phone}</a> : "—"}</dd>
        </div>
        <div className="sb-kv">
          <dt>E-posta</dt>
          <dd style={{ overflowWrap: "anywhere" }}>{r.email ? <a href={`mailto:${r.email}`}>{r.email}</a> : "—"}</dd>
        </div>
      </dl>
      <p style={{ whiteSpace: "pre-wrap", overflowWrap: "anywhere" }}>{r.message}</p>
      <div className="row between">
        <small className="muted">
          {r.updatedAt ? `Son değişiklik: ${r.updatedByName ?? "—"}, ${formatDateTime(r.updatedAt, PLATFORM_TIME_ZONE)}` : "Henüz işlem yapılmadı"}
        </small>
        {editable && (
          <div className="row">
            <label htmlFor={statusId} className="lbl">
              Durum
            </label>
            <Select
              id={statusId}
              inline
              className={bareControl}
              value={r.status}
              disabled={update.isPending}
              onChange={(e) => update.mutate(e.target.value as ContactRequestStatus)}
            >
              {contactRequestStatusValues.map((s) => (
                <option key={s} value={s}>
                  {contactRequestStatusLabel[s]}
                </option>
              ))}
            </Select>
          </div>
        )}
      </div>
      {update.isError && <ErrorNotice error={update.error} />}
    </li>
  );
}
