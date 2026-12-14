"use client";

import { useState } from "react";
import type { PasswordLinkDto } from "@/api/schema";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";

/**
 * Tek kullanımlık şifre linki. E-posta altyapısı yok: linki üreten kişi güvenli bir kanalla (yüz yüze, telefonla
 * okuyarak, kurumsal mesajlaşma) iletir. Link bir kez kullanılır ve süresi dolar; ekrandan çıkınca bir daha gösterilmez.
 */
export function PasswordLinkNotice({ link, recipient, timeZone }: { link: PasswordLinkDto; recipient: string; timeZone: string }) {
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    await navigator.clipboard.writeText(link.link);
    setCopied(true);
  };
  return (
    <div role="status" className="space-y-2 rounded-lg border border-amber-200 bg-amber-50 p-3 text-sm text-amber-900">
      <p>
        <strong>{recipient}</strong> için şifre linki ({formatDateTime(link.expiresAt, timeZone)} tarihine kadar geçerli, tek kullanımlık).
        Linki yalnızca bu kişiye iletin; ekrandan çıkınca bir daha gösterilmez.
      </p>
      <div className="flex flex-wrap items-center gap-2">
        <code className="min-w-0 flex-1 rounded bg-white px-2 py-1 text-xs break-all">{link.link}</code>
        <Button size="sm" variant="secondary" onClick={copy}>
          {copied ? "Kopyalandı" : "Kopyala"}
        </Button>
      </div>
    </div>
  );
}
