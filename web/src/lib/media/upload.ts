import type { CreatePostRequest, MediaDto, UploadTicket } from "@/api/schema";
import { api, ApiError, unwrap } from "@/lib/api/client";

/**
 * Medya yükleme (sözleşmedeki üç adım):
 *   1. POST /api/posts                 → gönderi açılır, her dosya için süreli yükleme bileti
 *   2. dosya bilet adresine gönderilir (S3 / R2 / yerel depolama; sunucuya uğramaz)
 *   3. POST /api/posts/{id}/complete   → gönderi yayınlanır, sınıfın velilerine bildirim gider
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
  const request: CreatePostRequest = {
    groupIds: [input.groupId],
    wholeSchool: false,
    caption: input.caption?.trim() || null,
    items: [{ kind: input.file.type.startsWith("video/") ? "VIDEO" : "PHOTO", contentType: input.file.type, sizeBytes: input.file.size }],
    participantIds: input.participantIds,
  };
  const ticket = await unwrap(api.POST("/api/posts", { body: request }));
  await transport(ticket.uploads[0], input.file, onProgress);
  const post = await unwrap(api.POST("/api/posts/{postId}/complete", { params: { path: { postId: ticket.postId } }, body: { ok: true } }));
  return post.media[0];
}
