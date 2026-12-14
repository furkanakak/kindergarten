"use client";

import { invitedChildren } from "@/lib/invite-share";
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
import { Icon } from "@/components/ui/icon";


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
    <div className="grid gap-[14px]">
      <div className="row" style={{ gap: 12, alignItems: "flex-start" }}>
        <Icon name="heart" size={36} />
        <p style={{ flex: 1 }}>
          <strong>{invite.organizationName}</strong> sizi <strong>{invitedChildren(invite.children)}</strong> için veli olarak davet etti.
          Davet {formatDateTime(invite.expiresAt, browserTimeZone())} tarihine kadar geçerli.
        </p>
      </div>
      <RedeemForm code={code} phoneVerification={invite.phoneVerification ?? false} maskedPhone={invite.maskedPhone ?? null} />
    </div>
  );
}

/**
 * Davet bir numaraya bağlıysa çocuk, ancak o numaranın sahibi telefonuna gelen kodu yazınca bağlanır.
 * Kod 10 dakika geçerlidir; bir dakika sonra yenisi istenebilir.
 */
function PhoneCodeField({ code, maskedPhone, value, onChange }: { code: string; maskedPhone: string | null; value: string; onChange: (v: string) => void }) {
  const send = useMutation({
    mutationFn: () => unwrap(api.POST("/api/auth/invites/{code}/phone-code", { params: { path: { code } }, body: {} })),
  });
  return (
    <div className="card tint">
      <p>
        Davet <strong>{maskedPhone}</strong> numarasına bağlı. Devam etmek için bu numaraya gelen kodu yazın.
      </p>
      <div className="flex items-center gap-2">
        <div className="min-w-0 flex-1">
          <Field label="Doğrulama kodu">
            {(id) => (
              <Input
                id={id}
                inputMode="numeric"
                autoComplete="one-time-code"
                maxLength={6}
                required
                value={value}
                onChange={(e) => onChange(e.target.value.replace(/\D/g, ""))}
              />
            )}
          </Field>
        </div>
        <Button type="button" variant="secondary" busy={send.isPending} onClick={() => send.mutate()}>
          {send.isSuccess ? "Yeniden gönder" : "Kod gönder"}
        </Button>
      </div>
      {send.isSuccess && <p className="note">Kod {send.data.maskedPhone} numarasına gönderildi.</p>}
      {send.isError && <ErrorNotice error={send.error} />}
    </div>
  );
}

function RedeemForm({ code, phoneVerification, maskedPhone }: { code: string; phoneVerification: boolean; maskedPhone: string | null }) {
  const [phoneCode, setPhoneCode] = useState("");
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
    mutation.mutate({ code, displayName: displayName.trim(), email: email.trim(), password, phoneCode: phoneVerification ? phoneCode : undefined });
  };

  return (
    <form onSubmit={submit} className="grid gap-[14px]">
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
      <Field label="Şifre (tekrar)" error={mismatch ? "Şifreler aynı değil." : undefined}>
        {(id) => (
          <Input id={id} type="password" autoComplete="new-password" required value={repeat} onChange={(e) => setRepeat(e.target.value)} />
        )}
      </Field>
      {phoneVerification && <PhoneCodeField code={code} maskedPhone={maskedPhone} value={phoneCode} onChange={setPhoneCode} />}
      {mutation.isError && <ErrorNotice error={mutation.error} />}
      <Button type="submit" busy={mutation.isPending} disabled={mismatch} fill>
        Hesabımı aç
      </Button>
      <p className="note">Hesabınız açılınca aydınlatma metnini ve açık rıza metinlerini göreceksiniz.</p>
    </form>
  );
}
