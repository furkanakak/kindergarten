import type { Metadata } from "next";
import { Suspense } from "react";
import { AuthFrame } from "@/features/auth/auth-frame";
import { InviteRedeem } from "@/features/auth/invite-redeem";
import { Loading } from "@/components/ui/feedback";

export const metadata: Metadata = { title: "Davet" };

export default function InvitePage() {
  return (
    <AuthFrame title="Veli hesabı aç">
      {/* Davet kodu adresten okunur; sayfanın kalanı önceden hazırlanabilsin diye Suspense içinde. */}
      <Suspense fallback={<Loading />}>
        <InviteRedeem />
      </Suspense>
    </AuthFrame>
  );
}
