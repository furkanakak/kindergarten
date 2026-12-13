"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useRouter } from "next/navigation";
import { useState, type FormEvent } from "react";
import { login } from "@/lib/api/session";
import { Button } from "@/components/ui/button";
import { ErrorNotice } from "@/components/ui/feedback";
import { Field, Input } from "@/components/ui/form";
import { safeReturnPath } from "@/lib/return-path";

export function LoginForm() {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const router = useRouter();
  const queryClient = useQueryClient();
  const mutation = useMutation({
    mutationFn: login,
    onSuccess: () => {
      queryClient.clear();
      router.replace(safeReturnPath(new URLSearchParams(window.location.search).get("donus")));
    },
  });

  const submit = (event: FormEvent) => {
    event.preventDefault();
    mutation.mutate({ email: email.trim(), password });
  };

  return (
    <form onSubmit={submit} className="space-y-4">
      <Field label="E-posta">
        {(id) => <Input id={id} type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />}
      </Field>
      <Field label="Şifre">
        {(id) => (
          <Input id={id} type="password" autoComplete="current-password" required value={password} onChange={(e) => setPassword(e.target.value)} />
        )}
      </Field>
      {mutation.isError && <ErrorNotice error={mutation.error} />}
      <Button type="submit" busy={mutation.isPending} className="w-full">
        Giriş yap
      </Button>
      <p className="text-center text-xs text-stone-500">
        Veliyseniz hesabınızı kurumunuzun gönderdiği davet bağlantısıyla açarsınız.
      </p>
    </form>
  );
}
