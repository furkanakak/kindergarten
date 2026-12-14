"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type CSSProperties } from "react";
import type { DailyReportDto, DailyReportFields } from "@/api/schema";
import { DayPicker, GroupSelect, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { formatDate } from "@/lib/format";
import { mealLabel, moodLabel } from "@/lib/labels";
import { ReportFields } from "@/features/today/child-today";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Checkbox } from "@/components/ui/form";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Badge, Card, PageHeader, Section } from "@/components/ui/layout";
import { Avatar } from "@/components/ui/remote-image";
import { Sheet } from "@/components/ui/sheet";
import { FieldsEditor, isEmptyFields } from "./fields-editor";

/**
 * Toplu günlük rapor (prototip `log`): önce sınıfın çoğuna uyan "varsayılan" girilir, sonra farklı olan çocuklar
 * için istisna eklenir. Öğretmen 14 çocuk için 14 form doldurmaz.
 */
export function DailyReportScreen() {
  const { today } = useSession();
  const { groups, group, setGroupId } = useSelectedGroup();
  const [date, setDate] = useState(today);
  return (
    <>
      <PageHeader
        title="Günlük rapor"
        color={moduleColor("meal")}
        description={group ? `${group.name} · ${formatDate(date, { day: "numeric", month: "long" })}` : undefined}
        extra={
          <div className="grid gap-3">
            <GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />
            <DayPicker value={date} onChange={setDate} />
          </div>
        }
      />
      {group ? <GroupReports key={`${group.id}:${date}`} groupId={group.id} date={date} /> : <Empty>Size atanmış sınıf yok.</Empty>}
    </>
  );
}

function GroupReports({ groupId, date }: { groupId: string; date: string }) {
  const query = useQuery({
    queryKey: ["daily-reports", groupId, date],
    queryFn: () => unwrap(api.GET("/api/groups/{groupId}/daily-reports", { params: { path: { groupId }, query: { date } } })),
  });
  return <QueryView query={query}>{(reports) => <BulkReportForm groupId={groupId} date={date} reports={reports} />}</QueryView>;
}

/** Çocuğun kayıtlı raporunun tek satırlık özeti. */
function summary(r: DailyReportDto): string {
  if (!r.updatedAt) return "Rapor yok";
  const f = r.fields;
  return (
    [f.lunch && `Öğle: ${mealLabel[f.lunch]}`, f.napMinutes != null && `Uyku ${f.napMinutes} dk`, f.mood && moodLabel[f.mood]].filter(Boolean).join(" · ") ||
    "Rapor girildi"
  );
}

function BulkReportForm({ groupId, date, reports }: { groupId: string; date: string; reports: DailyReportDto[] }) {
  const queryClient = useQueryClient();
  const [defaults, setDefaults] = useState<DailyReportFields>({});
  const [overrides, setOverrides] = useState<Record<string, DailyReportFields>>({});
  const [onlyPresent, setOnlyPresent] = useState(true);
  const [editing, setEditing] = useState<string | null>(null);

  const save = useMutation({
    mutationFn: () =>
      unwrap(
        api.PUT("/api/groups/{groupId}/daily-reports", {
          params: { path: { groupId } },
          body: {
            date,
            defaults,
            onlyPresent,
            overrides: Object.entries(overrides)
              .filter(([, fields]) => !isEmptyFields(fields))
              .map(([participantId, fields]) => ({ participantId, fields })),
          },
        }),
      ),
    onSuccess: (saved) => {
      queryClient.setQueryData(["daily-reports", groupId, date], saved);
      setDefaults({});
      setOverrides({});
    },
  });

  const removeOverride = (participantId: string) =>
    setOverrides((o) => Object.fromEntries(Object.entries(o).filter(([id]) => id !== participantId)));

  const nothingToSave = isEmptyFields(defaults) && Object.values(overrides).every(isEmptyFields);
  if (reports.length === 0) return <Empty>Bu sınıfta kayıtlı çocuk yok.</Empty>;
  const current = reports.find((r) => r.participantId === editing);
  const currentOverride = editing ? overrides[editing] : undefined;

  return (
    <>
      <Card title="Herkese uygula">
        <p className="note">Boş bıraktığınız alanlar değişmez; daha önce girilmiş bilgiler korunur.</p>
        <Checkbox label="Yalnızca gelen çocuklara uygula" checked={onlyPresent} onChange={(e) => setOnlyPresent(e.target.checked)} />
        <FieldsEditor value={defaults} onChange={setDefaults} />
      </Card>

      <Section title="Çocuklar">
        <p className="note">Farklı olan çocuğa dokunun; yalnızca onun için girdiğiniz alanlar varsayılanın yerine geçer.</p>
        <ul className="list">
          {reports.map((r) => {
            const override = overrides[r.participantId];
            const different = !!override && !isEmptyFields(override);
            return (
              <li key={r.participantId}>
                <button
                  type="button"
                  className="tile"
                  style={{ "--cx": moduleColor("child") } as CSSProperties}
                  aria-pressed={different}
                  onClick={() => setEditing(r.participantId)}
                >
                  <span className="tile-ic">
                    <Avatar name={r.participantName} />
                  </span>
                  <span className="tile-tx">
                    <b>{r.participantName}</b>
                    <small>{summary(r)}</small>
                  </span>
                  <span className="tile-end">
                    {different && <Badge tone="brand">Farklı</Badge>}
                    <Icon name="chev" />
                  </span>
                </button>
              </li>
            );
          })}
        </ul>
      </Section>

      {save.isError && <ErrorNotice error={save.error} />}
      {save.isSuccess && nothingToSave && <SuccessNotice>Raporlar kaydedildi; veliler görebilir.</SuccessNotice>}
      {(!nothingToSave || save.isPending) && (
      <div className="sticky bottom-[86px] z-10 pr-[62px] min-[900px]:bottom-4 min-[900px]:pr-0">
        <Button fill icon="send" busy={save.isPending} disabled={nothingToSave} onClick={() => save.mutate()}>
          Kaydet
        </Button>
      </div>
      )}

      <Sheet open={!!current} onClose={() => setEditing(null)} title={current?.participantName}>
        {current && (
          <>
            {current.updatedAt && (
              <div className="card flat" style={{ background: "var(--surface2)" }}>
                <div className="lbl">Kayıtlı rapor</div>
                <ReportFields fields={current.fields} updatedBy={current.updatedBy} />
              </div>
            )}
            <FieldsEditor value={currentOverride ?? {}} onChange={(fields) => setOverrides((o) => ({ ...o, [current.participantId]: fields }))} />
            <div className="btns">
              <Button onClick={() => setEditing(null)}>Tamam</Button>
              {currentOverride && (
                <Button
                  variant="ghost"
                  onClick={() => {
                    removeOverride(current.participantId);
                    setEditing(null);
                  }}
                >
                  İstisnayı kaldır
                </Button>
              )}
            </div>
          </>
        )}
      </Sheet>
    </>
  );
}
