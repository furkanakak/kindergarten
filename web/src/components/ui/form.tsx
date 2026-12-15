import { useId, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes, type TextareaHTMLAttributes } from "react";

/** Alanlar varsayılan olarak bulundukları sütunu doldurur; araç çubuğundaki seçiciler `inline` ile içerik kadar yer kaplar. */
type Sizing = { inline?: boolean };
const width = (inline?: boolean) => (inline ? "w-auto" : "w-full");

/** Etiketsiz kullanılan alanların (araç çubuğu, arama) görünümü: `.fld` içindeki alanla aynı zemin ve köşe. */
const bare =
  "min-h-[48px] rounded-[16px] border-[1.5px] border-transparent bg-[var(--surface2)] px-4 text-[16px] outline-none transition focus:border-[color-mix(in_srgb,var(--brand)_70%,var(--surface))] focus:bg-[var(--surface)] disabled:opacity-60";

/**
 * Etiketli form alanı (Şeker Bulut `.fld`): 56 yüksekliğinde açık pembe zemin, etiket alanın içinde sol üstte küçük ve
 * kalın; odakta kenarlık marka renginde. Alt öğeye `id` verir; böylece etiket ve alan erişilebilir biçimde bağlanır.
 */
export function Field({ label, hint, error, children }: { label: string; hint?: ReactNode; error?: string; children: (id: string) => ReactNode }) {
  const id = useId();
  return (
    <div className="grid gap-1.5">
      <div className={`fld fix${error ? " bad" : ""}`}>
        {children(id)}
        <label htmlFor={id}>{label}</label>
        {error && (
          <p className="err" role="alert">
            <span>{error}</span>
          </p>
        )}
      </div>
      {hint && <p className="note">{hint}</p>}
    </div>
  );
}

export function Input({ inline, className = "", ...props }: InputHTMLAttributes<HTMLInputElement> & Sizing) {
  return <input {...props} className={`${width(inline)} ${className}`} />;
}

export function Textarea({ className = "", ...props }: TextareaHTMLAttributes<HTMLTextAreaElement>) {
  return <textarea rows={4} {...props} className={`w-full ${className}`} />;
}

export function Select({ inline, className = "", ...props }: SelectHTMLAttributes<HTMLSelectElement> & Sizing) {
  return <select {...props} className={`${width(inline)} ${className}`} />;
}

/** `.fld` dışında tek başına duran alan (araç çubuğu seçicisi, arama). */
export const bareControl = bare;

/** Şeker Bulut onay kutusu (`.ck`): 28'lik yuvarlatılmış kutu, işaretlenince marka rengi ve çizilen tik. */
export function Checkbox({ label, className = "", ...props }: InputHTMLAttributes<HTMLInputElement> & { label: ReactNode }) {
  return (
    <label className={`ck ${className}`}>
      <input type="checkbox" {...props} />
      <span className="bx" aria-hidden>
        <svg viewBox="0 0 24 24">
          <path d="M5 12.5l4.5 4.5L19 7" />
        </svg>
      </span>
      <span>{label}</span>
    </label>
  );
}

/** Şeker Bulut anahtarı (`.sw`). */
export function Switch({ label, sub, ...props }: InputHTMLAttributes<HTMLInputElement> & { label: ReactNode; sub?: ReactNode }) {
  return (
    <label className="sw">
      <span>
        <span>{label}</span>
        {sub && (
          <>
            <br />
            <small className="muted" style={{ fontWeight: 600 }}>
              {sub}
            </small>
          </>
        )}
      </span>
      <input type="checkbox" role="switch" {...props} />
      <span className="trk" aria-hidden>
        <span className="kn" />
      </span>
    </label>
  );
}
