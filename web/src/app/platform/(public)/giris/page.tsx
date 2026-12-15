import type { Metadata } from "next";
import { AuthFrame } from "@/features/auth/auth-frame";
import { LoginForm } from "@/features/auth/login-form";

export const metadata: Metadata = { title: "Platform Yönetimi girişi" };

export default function PlatformLoginPage() {
  return (
    <AuthFrame title="Platform Yönetimi" platform>
      <LoginForm realm="platform" />
    </AuthFrame>
  );
}
