import { useId, type InputHTMLAttributes, type ReactNode, type SelectHTMLAttributes, type TextareaHTMLAttributes } from "react";

const control =
  "rounded-2xl border-2 border-transparent bg-stone-100 px-3.5 py-2 text-sm placeholder:text-stone-400 focus:border-brand focus:bg-white focus:outline-none disabled:opacity-60";

/** Alanlar varsayılan olarak bulundukları sütunu doldurur; araç çubuğundaki seçiciler `inline` ile içerik kadar yer kaplar. */
type Sizing = { inline?: boolean };
const width = (inline?: boolean) => (inline ? "w-auto" : "w-full");

/** Etiketli form alanı. Alt öğeye `id` verir; böylece etiket ve alan erişilebilir biçimde bağlanır. */
export function Field({ label, hint, children }: { label: string; hint?: ReactNode; children: (id: string) => ReactNode }) {
  const id = useId();
  return (
    <div className="space-y-1">
      <label htmlFor={id} className="block text-sm font-medium text-stone-700">
        {label}
      </label>
      {children(id)}
      {hint && <p className="text-xs text-stone-500">{hint}</p>}
    </div>
  );
}

export function Input({ inline, className = "", ...props }: InputHTMLAttributes<HTMLInputElement> & Sizing) {
  return <input {...props} className={`${control} ${width(inline)} ${className}`} />;
}

export function Textarea({ className = "", ...props }: TextareaHTMLAttributes<HTMLTextAreaElement>) {
  return <textarea rows={4} {...props} className={`${control} w-full ${className}`} />;
}

export function Select({ inline, className = "", ...props }: SelectHTMLAttributes<HTMLSelectElement> & Sizing) {
  return <select {...props} className={`${control} ${width(inline)} ${className}`} />;
}

export function Checkbox({ label, ...props }: InputHTMLAttributes<HTMLInputElement> & { label: ReactNode }) {
  return (
    <label className="inline-flex items-center gap-2 text-sm">
      <input type="checkbox" {...props} className="size-4 rounded border-stone-300 accent-[var(--brand)]" />
      {label}
    </label>
  );
}
