import type { Metadata } from "next";
import { AuthFrame } from "@/features/auth/auth-frame";
import { LoginForm } from "@/features/auth/login-form";

export const metadata: Metadata = { title: "Giriş" };

export default function LoginPage() {
  return (
    <AuthFrame title="Giriş yap">
      <LoginForm />
    </AuthFrame>
  );
}
