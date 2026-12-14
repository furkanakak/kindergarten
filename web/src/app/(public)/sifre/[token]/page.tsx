import type { Metadata } from "next";
import { Suspense } from "react";
import { AuthFrame } from "@/features/auth/auth-frame";
import { PasswordLink } from "@/features/auth/password-link";
import { Loading } from "@/components/ui/feedback";

export const metadata: Metadata = { title: "Şifre belirle" };

export default function PasswordLinkPage() {
  return (
    <AuthFrame title="Şifre belirle">
      <Suspense fallback={<Loading />}>
        <PasswordLink />
      </Suspense>
    </AuthFrame>
  );
}
