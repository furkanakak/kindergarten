"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRef } from "react";
import type { ImageUploadTicket } from "@/api/schema";
import { api, ApiError, unwrap } from "@/lib/api/client";
import { Button } from "@/components/ui/button";
import { ErrorNotice } from "@/components/ui/feedback";
import { Avatar } from "@/components/ui/remote-image";
import { useSession } from "./session-context";

/** Sunucunun kabul ettiği görseller (shared ImageRules). */
export const PHOTO_TYPES = ["image/jpeg", "image/png", "image/webp"];
export const PHOTO_MAX_BYTES = 5 * 1024 * 1024;

/** Seçilen dosya profil fotoğrafı olabilir mi? Olamıyorsa kullanıcıya gösterilecek metin. */
export function photoProblem(file: { type: string; size: number }): string | null {
  if (!PHOTO_TYPES.includes(file.type)) return "JPEG, PNG ya da WebP bir fotoğraf seçin.";
  if (file.size > PHOTO_MAX_BYTES) return "Fotoğraf en fazla 5 MB olabilir.";
  return null;
}

async function putFile(ticket: ImageUploadTicket, file: File) {
  const response = await fetch(ticket.uploadUrl, { method: ticket.method, headers: ticket.headers, body: file });
  if (!response.ok) throw new ApiError(response.status, "upload_failed", "Fotoğraf yüklenemedi. Yeniden deneyin.");
}

/**
 * Kişinin kendi profil fotoğrafı (personel ve veli). Uç noktalar yalnızca oturumdaki kişiye yazar; başkasının
 * fotoğrafını değiştirmenin yolu yoktur. Bitince oturum bilgisi yenilenir, fotoğraf her yerde güncellenir.
 */
export function ProfilePhoto() {
  const { me } = useSession();
  const queryClient = useQueryClient();
  const input = useRef<HTMLInputElement>(null);
  const refresh = () => queryClient.invalidateQueries({ queryKey: ["me"] });
  const upload = useMutation({
    mutationFn: async (file: File) => {
      const problem = photoProblem(file);
      if (problem) throw new ApiError(400, "invalid_photo", problem);
      const ticket = await unwrap(api.POST("/api/me/photo", { body: { contentType: file.type, sizeBytes: file.size } }));
      await putFile(ticket, file);
      return unwrap(api.POST("/api/uploads/{uploadId}/complete", { params: { path: { uploadId: ticket.uploadId } }, body: { ok: true } }));
    },
    onSuccess: refresh,
  });
  const remove = useMutation({ mutationFn: () => unwrap(api.DELETE("/api/me/photo")), onSuccess: refresh });
  const busy = upload.isPending || remove.isPending;
  return (
    <div className="grid gap-2">
      <div className="row" style={{ gap: 12, flexWrap: "nowrap" }}>
        <Avatar name={me.user.displayName} photoUrl={me.user.photoUrl} size="lg" />
        <div className="btns" style={{ gap: 8 }}>
          <Button size="sm" variant="secondary" icon="cam" busy={upload.isPending} disabled={busy} onClick={() => input.current?.click()}>
            {me.user.photoUrl ? "Fotoğrafı değiştir" : "Fotoğraf ekle"}
          </Button>
          {me.user.photoUrl && (
            <Button size="sm" variant="ghost" icon="trash" busy={remove.isPending} disabled={busy} onClick={() => remove.mutate()}>
              Kaldır
            </Button>
          )}
        </div>
      </div>
      <input
        ref={input}
        type="file"
        accept={PHOTO_TYPES.join(",")}
        hidden
        aria-label="Profil fotoğrafı seç"
        onChange={(e) => {
          const file = e.target.files?.[0];
          e.target.value = "";
          if (file) upload.mutate(file);
        }}
      />
      <p className="note">Fotoğrafınızı yalnızca siz değiştirebilirsiniz; kurumunuzdaki kişiler görür.</p>
      {upload.isError && <ErrorNotice error={upload.error} />}
      {remove.isError && <ErrorNotice error={remove.error} />}
    </div>
  );
}
