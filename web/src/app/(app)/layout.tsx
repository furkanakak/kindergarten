import { Suspense } from "react";
import { AppShell } from "@/components/app/app-shell";
import { Loading } from "@/components/ui/feedback";

/**
 * Oturum açılmış alan. Oturum tarayıcının okuyamadığı bir çerezde durur; kullanıcı bilgisi
 * (`GET /api/me`) BFF üzerinden tarayıcıda yüklenir. AppShell yalnızca tarayıcıda çizilir;
 * sunucunun hazırladığı HTML bu sınırın yedeğidir.
 *
 * Next.js'in "anında gezinme" doğrulaması sunucuda hazırlanan bölümler içindir; bu alan ve altındaki
 * sayfalar `instant = false` ile doğrulama dışında tutulur. Sayfalar arası geçişler yine anındadır:
 * çerçeve ve oturum bilgisi bellekte kalır, yalnızca ekranın verisi yüklenir.
 */
export const instant = false;

export default function AuthenticatedLayout({ children }: LayoutProps<"/">) {
  return (
    <Suspense fallback={<Loading label="Hesabınız açılıyor…" />}>
      <AppShell>{children}</AppShell>
    </Suspense>
  );
}
