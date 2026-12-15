"use client";

import Link from "next/link";
import { useId, useState, type FormEvent } from "react";
import type { SubmitContactRequest } from "@/api/schema";
import { api, errorMessage, unwrap } from "@/lib/api/client";

/** Sunucudaki sınırların aynısı (shared: SubmitContactRequest). Sunucu yine denetler. */
export const CONTACT_LIMITS = { name: 100, organizationName: 150, phone: 30, email: 254, message: 2000 } as const;

const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
const PHONE = /^[+0-9 ()-]+$/;

/** Formu gönderilebilir hale getirir; eksik ya da hatalıysa kullanıcıya gösterilecek iletiyi döndürür. */
export function prepareContact(values: Record<keyof SubmitContactRequest, string>): { request: SubmitContactRequest } | { error: string } {
  const name = values.name.trim();
  const organizationName = values.organizationName.trim();
  const phone = values.phone.trim();
  const email = values.email.trim();
  const message = values.message.trim();
  if (!name) return { error: "Adınızı yazın." };
  if (!message) return { error: "Mesajınızı yazın." };
  if (!phone && !email) return { error: "Size dönebilmemiz için telefon ya da e-posta yazın." };
  if (phone && (!PHONE.test(phone) || phone.replace(/\D/g, "").length < 7 || phone.replace(/\D/g, "").length > 15)) {
    return { error: "Geçerli bir telefon numarası yazın." };
  }
  if (email && !EMAIL.test(email)) return { error: "Geçerli bir e-posta adresi yazın." };
  return {
    request: {
      name,
      message,
      ...(organizationName ? { organizationName } : {}),
      ...(phone ? { phone } : {}),
      ...(email ? { email } : {}),
    },
  };
}

/** Talebi BFF üzerinden sunucuya gönderir (oturum gerekmez). */
export async function sendContactRequest(request: SubmitContactRequest): Promise<void> {
  await unwrap(api.POST("/api/platform/contact-requests", { body: request }));
}

type State = { kind: "idle" } | { kind: "sending" } | { kind: "sent" } | { kind: "error"; message: string };

const empty = { name: "", organizationName: "", phone: "", email: "", message: "" };

/**
 * "İletişime geçin" formu. Gönderilen talep Platform Yönetimi'ndeki "Talepler / İletişim" kutusuna düşer.
 * Botlara karşı ekranda görünmeyen bir tuzak alanı vardır: doluysa talep gönderilmez, kullanıcıya yine
 * başarılı görünür. Sonuç `aria-live` alanında okunur; gönderirken düğme kapalıdır.
 */
export function ContactForm({ send = sendContactRequest }: { send?: (request: SubmitContactRequest) => Promise<void> }) {
  const id = useId();
  const [values, setValues] = useState(empty);
  const [trap, setTrap] = useState("");
  const [state, setState] = useState<State>({ kind: "idle" });
  const sending = state.kind === "sending";

  const field = (key: keyof typeof empty) => ({
    id: `${id}-${key}`,
    name: key,
    value: values[key],
    maxLength: CONTACT_LIMITS[key],
    disabled: sending,
    onChange: (e: { target: { value: string } }) => setValues((v) => ({ ...v, [key]: e.target.value })),
  });

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (sending) return;
    if (trap) {
      setValues(empty);
      setState({ kind: "sent" });
      return;
    }
    const prepared = prepareContact(values);
    if ("error" in prepared) {
      setState({ kind: "error", message: prepared.error });
      return;
    }
    setState({ kind: "sending" });
    try {
      await send(prepared.request);
      setValues(empty);
      setState({ kind: "sent" });
    } catch (error) {
      setState({ kind: "error", message: errorMessage(error) });
    }
  };

  return (
    <form className="lp-form" onSubmit={submit} noValidate aria-describedby={`${id}-kvkk`}>
      <label className="lp-f" htmlFor={`${id}-name`}>
        Adınız
        <input {...field("name")} autoComplete="name" required aria-required="true" />
      </label>
      <label className="lp-f" htmlFor={`${id}-organizationName`}>
        Kurum adı
        <input {...field("organizationName")} autoComplete="organization" />
      </label>
      <div className="lp-pair">
        <label className="lp-f" htmlFor={`${id}-phone`}>
          Telefon
          <input {...field("phone")} type="tel" inputMode="tel" autoComplete="tel" />
        </label>
        <label className="lp-f" htmlFor={`${id}-email`}>
          E-posta
          <input {...field("email")} type="email" autoComplete="email" />
        </label>
      </div>
      <p className="lp-kvkk" style={{ marginTop: -6 }}>
        Telefon ya da e-postadan en az birini yazın.
      </p>
      <label className="lp-f" htmlFor={`${id}-message`}>
        Mesajınız
        <textarea {...field("message")} rows={5} required aria-required="true" />
      </label>
      {/* Tuzak alanı: insanlar görmez ve doldurmaz. */}
      <div className="lp-hp" aria-hidden="true">
        <label htmlFor={`${id}-website`}>Web siteniz</label>
        <input id={`${id}-website`} name="website" tabIndex={-1} autoComplete="off" value={trap} onChange={(e) => setTrap(e.target.value)} />
      </div>
      <div>
        <button type="submit" className="lp-b p" disabled={sending} aria-busy={sending}>
          {sending ? "Gönderiliyor…" : "Gönder"}
        </button>
      </div>
      <p className={`lp-msg${state.kind === "sent" ? " ok" : state.kind === "error" ? " err" : ""}`} role="status" aria-live="polite">
        {state.kind === "sent" && "Teşekkürler, talebiniz bize ulaştı. En kısa sürede size döneceğiz."}
        {state.kind === "error" && state.message}
      </p>
      <p id={`${id}-kvkk`} className="lp-kvkk">
        Formu göndererek bilgilerinizin yalnızca talebinize dönüş yapmak için işlenmesine ilişkin{" "}
        <Link href="/yasal#kvkk">KVKK aydınlatma metnini</Link> okuduğunuzu kabul edersiniz.
      </p>
    </form>
  );
}
