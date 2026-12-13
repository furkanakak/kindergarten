"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import type { DailyReportDto, DailyReportFields } from "@/api/schema";
import { DayPicker, GroupSelect, useSelectedGroup } from "@/components/app/pickers";
import { useSession } from "@/components/app/session-context";
import { api, unwrap } from "@/lib/api/client";
import { ReportFields } from "@/features/today/child-today";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { Checkbox } from "@/components/ui/form";
import { Card, PageHeader } from "@/components/ui/layout";
import { FieldsEditor, isEmptyFields } from "./fields-editor";

/**
 * Toplu günlük rapor: önce sınıfın çoğuna uyan "varsayılan" girilir, sonra farklı olan çocuklar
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
        actions={
          <>
            <GroupSelect groups={groups} value={group?.id} onChange={setGroupId} />
            <DayPicker value={date} onChange={setDate} />
          </>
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

function BulkReportForm({ groupId, date, reports }: { groupId: string; date: string; reports: DailyReportDto[] }) {
  const queryClient = useQueryClient();
  const [defaults, setDefaults] = useState<DailyReportFields>({});
  const [overrides, setOverrides] = useState<Record<string, DailyReportFields>>({});
  const [onlyPresent, setOnlyPresent] = useState(true);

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

  const toggleOverride = (participantId: string) =>
    setOverrides(({ [participantId]: existing, ...rest }) => (existing ? rest : { ...rest, [participantId]: {} }));

  const nothingToSave = isEmptyFields(defaults) && Object.values(overrides).every(isEmptyFields);
  if (reports.length === 0) return <Empty>Bu sınıfta kayıtlı çocuk yok.</Empty>;

  return (
    <div className="space-y-4">
      <Card title="Sınıf için varsayılan" actions={<Checkbox label="Yalnızca gelen çocuklara uygula" checked={onlyPresent} onChange={(e) => setOnlyPresent(e.target.checked)} />}>
        <p className="mb-3 text-sm text-stone-600">Boş bıraktığınız alanlar değişmez; daha önce girilmiş bilgiler korunur.</p>
        <FieldsEditor value={defaults} onChange={setDefaults} />
      </Card>

      <Card title="Çocuklar">
        <ul className="divide-y divide-stone-100">
          {reports.map((r) => {
            const override = overrides[r.participantId];
            return (
              <li key={r.participantId} className="py-3">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0 flex-1">
                    <p className="font-medium">{r.participantName}</p>
                    {r.updatedAt ? <ReportFields fields={r.fields} updatedBy={r.updatedBy} /> : <p className="text-sm text-stone-500">Rapor yok</p>}
                  </div>
                  <Button variant={override ? "primary" : "secondary"} size="sm" aria-pressed={!!override} onClick={() => toggleOverride(r.participantId)}>
                    {override ? "İstisnayı kaldır" : "Farklı gir"}
                  </Button>
                </div>
                {override && (
                  <div className="mt-3 rounded-lg bg-stone-50 p-3">
                    <FieldsEditor value={override} onChange={(fields) => setOverrides((o) => ({ ...o, [r.participantId]: fields }))} />
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      </Card>

      {save.isError && <ErrorNotice error={save.error} />}
      {save.isSuccess && nothingToSave && <SuccessNotice>Raporlar kaydedildi; veliler görebilir.</SuccessNotice>}
      <div className="flex justify-end">
        <Button busy={save.isPending} disabled={nothingToSave} onClick={() => save.mutate()}>
          Kaydet
        </Button>
      </div>
    </div>
  );
}
