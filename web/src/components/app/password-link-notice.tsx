"use client";

import { useState } from "react";
import type { PasswordLinkDto } from "@/api/schema";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { Icon } from "@/components/ui/icon";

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
    <div role="status" className="card tint">
      <div className="row" style={{ gap: 12, alignItems: "flex-start" }}>
        <Icon name="lock" size={36} />
        <p style={{ flex: 1 }}>
          <strong>{recipient}</strong> için şifre linki ({formatDateTime(link.expiresAt, timeZone)} tarihine kadar geçerli, tek kullanımlık).
          Linki yalnızca bu kişiye iletin; ekrandan çıkınca bir daha gösterilmez.
        </p>
      </div>
      <div className="row">
        <code className="min-w-0 flex-1 break-all" style={{ background: "var(--surface)", borderRadius: 12, padding: "8px 12px", fontSize: 13 }}>
          {link.link}
        </code>
        <Button size="sm" variant="secondary" icon={copied ? "check" : "doc"} onClick={copy}>
          {copied ? "Kopyalandı" : "Kopyala"}
        </Button>
      </div>
    </div>
  );
}
