"use client";

import { useMutation } from "@tanstack/react-query";
import type { OrganizationClosureDto } from "@/api/schema";
import { Button } from "@/components/ui/button";
import { ErrorNotice } from "@/components/ui/feedback";
import { Icon, moduleColor } from "@/components/ui/icon";
import { Card, PageHeader } from "@/components/ui/layout";
import { api, unwrap } from "@/lib/api/client";
import { formatBytes, formatDateTime } from "@/lib/format";

/**
 * Kapatılan kurumda yönetici yalnızca bu ekranı görür: bekleme süresi bitmeden verileri indirebilir.
 * Sunucu da diğer bütün uç noktalara 403 organization_closed döner.
 */
export function ClosureScreen({ closure, timeZone }: { closure: OrganizationClosureDto; timeZone: string }) {
  const exportData = useMutation({
    mutationFn: () => unwrap(api.POST("/api/organization/export", { body: {} })),
    onSuccess: (result) => window.location.assign(result.url),
  });
  return (
    <>
      <PageHeader title="Kurum hesabı kapatıldı" color={moduleColor("lock")} />
      <div className="card tint">
        <div className="row" style={{ gap: 12, alignItems: "flex-start" }}>
          <Icon name="lock" size={36} />
          <p style={{ flex: 1 }}>
            Kurumun bütün verileri <strong>{formatDateTime(closure.deletionDueAt, timeZone)}</strong> tarihinde kalıcı olarak silinecek. O zamana
            kadar kayıtları, fotoğrafları ve videoları tek dosya (ZIP) olarak indirebilirsiniz.
          </p>
        </div>
      </div>
      <Card>
        <p className="muted">Hesabın yeniden açılmasını istiyorsanız platform destek ekibiyle görüşün.</p>
        {exportData.isError && <ErrorNotice error={exportData.error} />}
        {exportData.data && (
          <p className="note">
            Hazırlandı: {formatBytes(exportData.data.sizeBytes)}, {exportData.data.tables} tablo, {exportData.data.mediaFiles} dosya. İndirme başlamadıysa{" "}
            <a className="link" href={exportData.data.url}>
              buraya tıklayın
            </a>
            .
          </p>
        )}
        <Button icon="down" fill busy={exportData.isPending} onClick={() => exportData.mutate()}>
          Verileri indir
        </Button>
      </Card>
    </>
  );
}
