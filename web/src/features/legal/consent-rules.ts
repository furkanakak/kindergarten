import type { LegalDocumentDto } from "@/api/schema";

/**
 * Onay ekranından çıkılabilir mi? Sunucudaki kuralla aynı (Policy.consentRequired):
 * aydınlatma metni onaylanmış ve her açık rıza metnine (onay ya da ret) bir karar verilmiş olmalı.
 */
export function allRequiredDecided(docs: LegalDocumentDto[]): boolean {
  return docs.every((d) => (d.kind === "PRIVACY_NOTICE" ? d.myDecision?.accepted === true : d.myDecision != null));
}
