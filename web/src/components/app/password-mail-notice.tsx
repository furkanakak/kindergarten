"use client";

import type { PasswordMailDto } from "@/api/schema";
import { formatDateTime } from "@/lib/format";
import { Icon } from "@/components/ui/icon";

/**
 * Platformun başlattığı şifre belirleme / sıfırlama. Link yalnızca hesap sahibinin kendi e-postasına gider; platform
 * ekibi linki görmez ve iletmez (KVKK: kurum yöneticisinin hesabı platformdan devralınamaz). Ekranda yalnızca
 * maskeli adres ve linkin son geçerlilik anı görünür.
 */
export function PasswordMailNotice({ mail, recipient, timeZone }: { mail: PasswordMailDto; recipient: string; timeZone: string }) {
  return (
    <div role="status" className="card tint">
      <div className="row" style={{ gap: 12, alignItems: "flex-start" }}>
        <Icon name="lock" size={36} />
        <p style={{ flex: 1 }}>
          <strong>{recipient}</strong> için şifre bağlantısı <strong>{mail.sentTo}</strong> adresine e-postayla gönderildi (
          {formatDateTime(mail.expiresAt, timeZone)} tarihine kadar geçerli, tek kullanımlık). Bağlantıyı yalnızca hesap sahibi görür; e-posta
          gelmediyse gereksiz klasörüne bakmasını isteyin ya da yeniden gönderin.
        </p>
      </div>
    </div>
  );
}
