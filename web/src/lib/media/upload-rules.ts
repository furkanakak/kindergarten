import type { components } from "@/api/schema";
import { formatBytes } from "@/lib/format";

export type UploadRules = components["schemas"]["UploadRulesDto"];

/** Dosya seçici için kabul edilen türler (sunucunun listesinden). */
export function acceptAttribute(rules: UploadRules): string {
  return [...rules.photoContentTypes, ...rules.videoContentTypes].join(",");
}

/**
 * Seçilen dosya sunucunun yükleme kurallarına uymuyorsa kullanıcıya gösterilecek nedeni döner.
 * Son karar sunucunundur; bu yalnızca büyük bir dosyanın boşuna yüklenmesini önler.
 */
export function uploadProblem(file: Pick<File, "type" | "size">, rules: UploadRules): string | null {
  const allowed = [...rules.photoContentTypes, ...rules.videoContentTypes];
  if (!allowed.includes(file.type)) return "Bu dosya türü yüklenemez. Fotoğraf (JPEG, PNG, HEIC…) ya da video seçin.";
  if (file.size > rules.maxBytes) return `Dosya çok büyük (en çok ${formatBytes(rules.maxBytes)}).`;
  return null;
}
