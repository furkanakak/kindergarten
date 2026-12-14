"use client";

import { useState } from "react";
import { useSession } from "@/components/app/session-context";
import { AppPortal } from "@/components/ui/dialog";
import { Field, Input } from "@/components/ui/form";
import { Icon } from "@/components/ui/icon";
import { Sheet } from "@/components/ui/sheet";
import {
  countryForTimeZone,
  flagOf,
  formatNational,
  internationalPhone,
  isValidPhone,
  nationalDigits,
  searchCountries,
  type PhoneCountry,
} from "@/lib/phone";

/** Telefon alanının değeri: ülke ve ulusal numaranın haneleri. */
export interface PhoneValue {
  country: PhoneCountry;
  national: string;
}

/** Kurumun ülkesiyle (saat diliminden) boş telefon değeri. */
export function useEmptyPhone(): () => PhoneValue {
  const { me } = useSession();
  return () => ({ country: countryForTimeZone(me.organization.timezone), national: "" });
}

/** Sunucuya gidecek biçim; boşsa null, geçersizse undefined (gönderilmemeli). */
export function phoneToSend(value: PhoneValue): string | null | undefined {
  if (!value.national) return null;
  return internationalPhone(value.country, value.national) ?? undefined;
}

export const PHONE_ERROR = "Geçerli bir telefon numarası girin";

/**
 * Telefon numarası: solda bayraklı ülke kodu (dokununca aramalı ülke listesi alttan açılır), sağda ülkenin
 * gruplamasıyla boşluklu yazılan numara. Hata alanın hemen altında yazar: numara yeterince uzunsa ya da alan
 * bırakılınca (ve [forceError] ile gönderirken). Belirli bir ülkenin örneği yer tutucu olarak yazılmaz.
 */
export function PhoneField({
  label,
  value,
  onChange,
  required,
  forceError,
}: {
  label: string;
  value: PhoneValue;
  onChange: (value: PhoneValue) => void;
  required?: boolean;
  forceError?: boolean;
}) {
  const [picking, setPicking] = useState(false);
  const [touched, setTouched] = useState(false);
  const { country, national } = value;
  const valid = isValidPhone(country, national);
  const showError = !valid && (forceError || (national.length > 0 && (touched || national.length >= country.min)));
  return (
    <div className="grid gap-1.5">
      <div className="row" style={{ gap: 8, flexWrap: "nowrap", alignItems: "flex-start" }}>
        <button
          type="button"
          className="btn g"
          style={{ minHeight: 56, padding: "0 12px", gap: 6, borderRadius: "var(--fr,16px)", background: "var(--surface2)", flex: "none" }}
          aria-label={`Ülke kodu: ${country.name} +${country.dial}`}
          onClick={() => setPicking(true)}
        >
          <span aria-hidden style={{ fontSize: 20 }}>
            {flagOf(country.iso)}
          </span>
          <span>+{country.dial}</span>
        </button>
        <div className="min-w-0 flex-1">
          <Field label={label} error={showError ? PHONE_ERROR : undefined}>
            {(id) => (
              <Input
                id={id}
                type="tel"
                inputMode="tel"
                autoComplete="tel-national"
                required={required}
                aria-invalid={showError || undefined}
                value={formatNational(country, national)}
                onBlur={() => setTouched(true)}
                onChange={(e) => onChange({ country, national: nationalDigits(country, e.target.value).slice(0, country.max) })}
              />
            )}
          </Field>
        </div>
      </div>
      {/* Alan bir alt sayfanın içinde olabilir: ülke listesi uygulama köküne taşınır, üst üste doğru açılır. */}
      <AppPortal>
        <Sheet open={picking} onClose={() => setPicking(false)} title="Ülke kodu">
          <CountryList
            selected={country}
            onSelect={(next) => {
              setPicking(false);
              onChange({ country: next, national });
            }}
          />
        </Sheet>
      </AppPortal>
    </div>
  );
}

function CountryList({ selected, onSelect }: { selected: PhoneCountry; onSelect: (country: PhoneCountry) => void }) {
  const [query, setQuery] = useState("");
  const list = searchCountries(query);
  return (
    <>
      <Field label="Ülke ya da kod ara">{(id) => <Input id={id} type="search" autoFocus value={query} onChange={(e) => setQuery(e.target.value)} />}</Field>
      {list.length === 0 && <p className="muted">Sonuç yok.</p>}
      <ul className="list" role="listbox" aria-label="Ülkeler">
        {list.map((x) => (
          <li key={x.iso}>
            <button
              type="button"
              role="option"
              aria-selected={x.iso === selected.iso}
              className="tile"
              style={{ minHeight: 52, background: x.iso === selected.iso ? "var(--surface2)" : undefined }}
              onClick={() => onSelect(x)}
            >
              <span aria-hidden style={{ fontSize: 22 }}>
                {flagOf(x.iso)}
              </span>
              <span className="tile-tx min-w-0 flex-1">
                <b>{x.name}</b>
              </span>
              <span className="muted" style={{ fontWeight: 700 }}>
                +{x.dial}
              </span>
              {x.iso === selected.iso && <Icon name="check" size={18} />}
            </button>
          </li>
        ))}
      </ul>
    </>
  );
}
