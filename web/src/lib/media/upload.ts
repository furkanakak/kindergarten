import type { CreateUploadRequest, MediaDto, UploadTicket } from "@/api/schema";
import { api, ApiError, unwrap } from "@/lib/api/client";

/**
 * Medya yükleme (sözleşmedeki üç adım):
 *   1. POST /api/media/uploads      → süreli yükleme bileti
 *   2. dosya bilet adresine gönderilir (S3 / R2 / yerel depolama; sunucuya uğramaz)
 *   3. POST /api/media/{id}/complete → etiketli çocukların velilerine bildirim gider
 *
 * 2. adım `UploadTransport` adaptörüdür: depolama sağlayıcısı değişse de bilet aynı biçimde gelir;
 * yalnızca gönderim biçimi (ör. çok parçalı yükleme) değişirse burada yeni bir uygulama yazılır.
 */
export type UploadTransport = (ticket: UploadTicket, file: File, onProgress?: (ratio: number) => void) => Promise<void>;

/** Biletteki metot ve başlıklarla doğrudan gönderim; ilerleme bilgisi için XMLHttpRequest. */
export const directUpload: UploadTransport = (ticket, file, onProgress) =>
  new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open(ticket.method, ticket.uploadUrl);
    for (const [name, value] of Object.entries(ticket.headers)) xhr.setRequestHeader(name, value);
    xhr.upload.onprogress = (e) => e.lengthComputable && onProgress?.(e.loaded / e.total);
    xhr.onload = () =>
      xhr.status >= 200 && xhr.status < 300
        ? resolve()
        : reject(new ApiError(xhr.status, "upload_failed", "Dosya yüklenemedi. Yeniden deneyin."));
    xhr.onerror = () => reject(new ApiError(0, "network", "Dosya yüklenemedi. Bağlantınızı kontrol edin."));
    xhr.send(file);
  });

export interface UploadInput {
  file: File;
  groupId: string;
  caption?: string;
  participantIds: string[];
}

export async function uploadMedia(input: UploadInput, onProgress?: (ratio: number) => void, transport: UploadTransport = directUpload): Promise<MediaDto> {
  const request: CreateUploadRequest = {
    groupId: input.groupId,
    kind: input.file.type.startsWith("video/") ? "VIDEO" : "PHOTO",
    contentType: input.file.type,
    sizeBytes: input.file.size,
    caption: input.caption?.trim() || null,
    participantIds: input.participantIds,
  };
  const ticket = await unwrap(api.POST("/api/media/uploads", { body: request }));
  await transport(ticket, input.file, onProgress);
  return unwrap(api.POST("/api/media/{mediaId}/complete", { params: { path: { mediaId: ticket.mediaId } }, body: { ok: true } }));
}
