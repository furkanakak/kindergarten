"use client";

import { useMutation } from "@tanstack/react-query";
import type { OrganizationClosureDto } from "@/api/schema";
import { Button } from "@/components/ui/button";
import { ErrorNotice } from "@/components/ui/feedback";
import { Card } from "@/components/ui/layout";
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
    <Card title="Kurum hesabı kapatıldı">
      <div className="space-y-3 text-sm text-stone-700">
        <p>
          Kurumun bütün verileri <strong>{formatDateTime(closure.deletionDueAt, timeZone)}</strong> tarihinde kalıcı olarak silinecek. O zamana
          kadar kayıtları, fotoğrafları ve videoları tek dosya (ZIP) olarak indirebilirsiniz.
        </p>
        <p>Hesabın yeniden açılmasını istiyorsanız platform destek ekibiyle görüşün.</p>
        {exportData.isError && <ErrorNotice error={exportData.error} />}
        {exportData.data && (
          <p className="text-stone-500">
            Hazırlandı: {formatBytes(exportData.data.sizeBytes)}, {exportData.data.tables} tablo, {exportData.data.mediaFiles} dosya. İndirme başlamadıysa{" "}
            <a className="underline" href={exportData.data.url}>
              buraya tıklayın
            </a>
            .
          </p>
        )}
        <Button busy={exportData.isPending} onClick={() => exportData.mutate()}>
          Verileri indir
        </Button>
      </div>
    </Card>
  );
}
