import { Suspense } from "react";
import { PlatformShell } from "@/features/platform/platform-shell";
import { Loading } from "@/components/ui/feedback";
import { SekerBulutRoot } from "@/components/ui/root";

/** Platform Yönetimi: oturum ayrı bir httpOnly çerezde; çerçeve tarayıcıda çizilir (bkz. (app)/layout.tsx). */
export const instant = false;

export default function PlatformLayout({ children }: { children: React.ReactNode }) {
  return (
    <Suspense
      fallback={
        <SekerBulutRoot>
          <Loading label="Platform Yönetimi açılıyor…" />
        </SekerBulutRoot>
      }
    >
      <PlatformShell>{children}</PlatformShell>
    </Suspense>
  );
}
