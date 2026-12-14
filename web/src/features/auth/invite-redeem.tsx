"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useParams, useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { api, unwrap } from "@/lib/api/client";
import { useMeta } from "@/lib/api/meta";
import { redeemInvite } from "@/lib/api/session";
import { formatDateTime } from "@/lib/format";
import { Button } from "@/components/ui/button";
import { ErrorNotice, Loading } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";


/** Davet önizlemesi kurumun saat dilimini taşımaz; tarayıcınınkini kullanırız. */
const browserTimeZone = () => Intl.DateTimeFormat().resolvedOptions().timeZone;

/** Velinin davet koduyla hesap açması. Ardından KVKK onay ekranı gelir (AppShell). */
export function InviteRedeem() {
  const { code } = useParams<{ code: string }>();
  const preview = useQuery({
    queryKey: ["invite", code],
    queryFn: () => unwrap(api.GET("/api/auth/invites/{code}", { params: { path: { code } } })),
  });

  if (preview.isPending) return <Loading />;
  if (preview.isError) return <ErrorNotice error={preview.error} />;

  const invite = preview.data;
  return (
    <div className="space-y-4">
      <p className="rounded-lg bg-brand-soft p-3 text-sm">
        <strong>{invite.organizationName}</strong> sizi <strong>{invite.participantFirstName}</strong> için{" "}
        <strong>{invite.relation}</strong> olarak davet etti. Davet {formatDateTime(invite.expiresAt, browserTimeZone())} tarihine kadar geçerli.
      </p>
      <RedeemForm code={code} />
    </div>
  );
}

function RedeemForm({ code }: { code: string }) {
  const [displayName, setDisplayName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [repeat, setRepeat] = useState("");
  const MIN_PASSWORD = useMeta().data?.passwordMinLength ?? 8;
  const router = useRouter();
  const queryClient = useQueryClient();
  const mutation = useMutation({
    mutationFn: redeemInvite,
    onSuccess: () => {
      queryClient.clear();
      router.replace("/");
    },
  });
  const mismatch = repeat.length > 0 && repeat !== password;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (mismatch) return;
    mutation.mutate({ code, displayName: displayName.trim(), email: email.trim(), password });
  };

  return (
    <form onSubmit={submit} className="space-y-4">
      <Field label="Adınız soyadınız">
        {(id) => <Input id={id} autoComplete="name" required value={displayName} onChange={(e) => setDisplayName(e.target.value)} />}
      </Field>
      <Field label="E-posta" hint="Zaten bir veli hesabınız varsa aynı e-postayı ve şifreyi girin; çocuk hesabınıza eklenir.">
        {(id) => <Input id={id} type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />}
      </Field>
      <Field label="Şifre" hint={`En az ${MIN_PASSWORD} karakter.`}>
        {(id) => (
          <Input
            id={id}
            type="password"
            autoComplete="new-password"
            minLength={MIN_PASSWORD}
            required
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
        )}
      </Field>
      <Field label="Şifre (tekrar)" hint={mismatch ? "Şifreler aynı değil." : undefined}>
        {(id) => (
          <Input id={id} type="password" autoComplete="new-password" required value={repeat} onChange={(e) => setRepeat(e.target.value)} />
        )}
      </Field>
      {mutation.isError && <ErrorNotice error={mutation.error} />}
      <Button type="submit" busy={mutation.isPending} disabled={mismatch} className="w-full">
        Hesabımı aç
      </Button>
      <p className="text-xs text-stone-500">Hesabınız açılınca aydınlatma metnini ve açık rıza metinlerini göreceksiniz.</p>
    </form>
  );
}
