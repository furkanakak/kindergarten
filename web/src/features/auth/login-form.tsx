"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import type { LoginRequest } from "@/api/schema";
import { login, platformLogin } from "@/lib/api/session";
import { Button } from "@/components/ui/button";
import { ErrorNotice } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Icon } from "@/components/ui/icon";
import { safeReturnPath } from "@/lib/return-path";

/**
 * Giriş formu. `organization`: Veli Uygulaması ve Kurum Paneli; `platform`: Platform Yönetimi (ayrı oturum).
 */
export function LoginForm({ realm = "organization" }: { realm?: "organization" | "platform" }) {
  const home = realm === "platform" ? "/platform" : "/";
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const router = useRouter();
  const queryClient = useQueryClient();
  const mutation = useMutation({
    mutationFn: async (body: LoginRequest) => {
      await (realm === "platform" ? platformLogin(body) : login(body));
    },
    onSuccess: () => {
      queryClient.clear();
      router.replace(safeReturnPath(new URLSearchParams(window.location.search).get("donus"), home));
    },
  });

  const submit = (event: FormEvent) => {
    event.preventDefault();
    mutation.mutate({ email: email.trim(), password });
  };

  return (
    <form onSubmit={submit} className="grid gap-[14px]">
      {realm === "organization" && (
        <>
          <h3>Hoş geldiniz</h3>
          <p className="muted" style={{ marginTop: -6 }}>
            Veliyseniz hesabınızı kurumunuzun gönderdiği davet bağlantısıyla açarsınız. Şifrenizi unuttuysanız kurumunuzun
            yöneticisinden yeni şifre linki isteyin.
          </p>
        </>
      )}
      <Field label="E-posta">
        {(id) => (
          <>
            <Input id={id} type="email" autoComplete="email" placeholder=" " required value={email} onChange={(e) => setEmail(e.target.value)} />
            <span className="fi" aria-hidden>
              <Icon name="user" />
            </span>
          </>
        )}
      </Field>
      <Field label="Şifre">
        {(id) => (
          <>
            <Input id={id} type="password" autoComplete="current-password" placeholder=" " required value={password} onChange={(e) => setPassword(e.target.value)} />
            <span className="fi" aria-hidden>
              <Icon name="lock" />
            </span>
          </>
        )}
      </Field>
      {mutation.isError && <ErrorNotice error={mutation.error} />}
      <Button type="submit" busy={mutation.isPending} fill>
        Giriş yap
      </Button>
    </form>
  );
}
