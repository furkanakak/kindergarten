"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useParams, useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { api, unwrap } from "@/lib/api/client";
import { useMeta } from "@/lib/api/meta";
import { completePassword } from "@/lib/api/session";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { ErrorNotice, Loading } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { Icon } from "@/components/ui/icon";

const browserTimeZone = () => Intl.DateTimeFormat().resolvedOptions().timeZone;

/**
 * Tek kullanımlık şifre linki (`/sifre/{token}`): yeni personel hesabının ilk şifresi ya da şifre sıfırlama.
 * Linki kurum yöneticisi (personel için) ya da platform destek ekibi (kurum yöneticisi için) üretir.
 * Şifre kaydedilince eski oturumların hepsi kapanır ve bu tarayıcıda yeni oturum açılır.
 */
export function PasswordLink() {
  const { token } = useParams<{ token: string }>();
  const preview = useQuery({
    queryKey: ["password-token", token],
    queryFn: () => unwrap(api.GET("/api/auth/password-tokens/{token}", { params: { path: { token } } })),
    retry: false,
  });

  if (preview.isPending) return <Loading />;
  if (preview.isError) return <ErrorNotice error={preview.error} />;

  const info = preview.data;
  return (
    <div className="grid gap-[14px]">
      <div className="row" style={{ gap: 12, alignItems: "flex-start" }}>
        <Icon name="lock" size={36} />
        <p style={{ flex: 1 }}>
        <strong>{info.organizationName}</strong> · {info.displayName}.{" "}
        {info.purpose === "SETUP" ? "Hesabınız için bir şifre belirleyin." : "Yeni şifrenizi belirleyin."} Link{" "}
        {formatDateTime(info.expiresAt, browserTimeZone())} tarihine kadar geçerli.
        </p>
      </div>
      <PasswordForm token={token} />
    </div>
  );
}

function PasswordForm({ token }: { token: string }) {
  const [password, setPassword] = useState("");
  const [repeat, setRepeat] = useState("");
  const minLength = useMeta().data?.passwordMinLength ?? 8;
  const router = useRouter();
  const queryClient = useQueryClient();
  const mutation = useMutation({
    mutationFn: completePassword,
    onSuccess: () => {
      queryClient.clear();
      router.replace("/");
    },
  });
  const mismatch = repeat.length > 0 && repeat !== password;
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!mismatch) mutation.mutate({ token, password });
  };

  return (
    <form onSubmit={submit} className="grid gap-[14px]">
      <Field label="Yeni şifre" hint={`En az ${minLength} karakter.`}>
        {(id) => (
          <Input id={id} type="password" autoComplete="new-password" minLength={minLength} required value={password} onChange={(e) => setPassword(e.target.value)} />
        )}
      </Field>
      <Field label="Yeni şifre (tekrar)" error={mismatch ? "Şifreler aynı değil." : undefined}>
        {(id) => (
          <Input id={id} type="password" autoComplete="new-password" required value={repeat} onChange={(e) => setRepeat(e.target.value)} aria-invalid={mismatch || undefined} />
        )}
      </Field>
      {mutation.isError && <ErrorNotice error={mutation.error} />}
      <Button type="submit" busy={mutation.isPending} disabled={mismatch} fill>
        Şifreyi kaydet ve giriş yap
      </Button>
    </form>
  );
}
