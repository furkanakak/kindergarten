"use client";

import { useId } from "react";
import { useSession } from "@/components/app/session-context";
import { hasPermission } from "@/lib/access";

/**
 * Duyuru, etkinlik ve anketin kime gideceği (prototipteki "Kime?" etiketi ve tek seçimli çipler).
 * Sözleşmede kurum geneli `groupId: null` demektir. Kurum geneli paylaşım ORG_BROADCAST izni ister;
 * izni olmayan öğretmen yalnızca kendi sınıflarını görür.
 */
export function AudienceSelect({ value, onChange }: { value: string | null; onChange: (groupId: string | null) => void }) {
  const { me, viewer } = useSession();
  const labelId = useId();
  const canBroadcast = hasPermission(viewer, "ORG_BROADCAST");
  const options: { id: string | null; name: string }[] = [...(canBroadcast ? [{ id: null, name: "Tüm kurum" }] : []), ...me.groups];
  return (
    <div className="grid gap-2">
      <span id={labelId} className="lbl">
        Kime
      </span>
      <div className="chips" role="radiogroup" aria-labelledby={labelId} style={{ flexWrap: "wrap" }}>
        {options.map((o) => (
          <button
            key={o.id ?? "org"}
            type="button"
            role="radio"
            aria-checked={value === o.id}
            className={`chip${value === o.id ? " on" : ""}`}
            onClick={() => onChange(o.id)}
          >
            {o.name}
          </button>
        ))}
      </div>
    </div>
  );
}

/** Formun ilk değeri: izin varsa kurum geneli, yoksa ilk sınıf. */
export function useDefaultAudience(): string | null {
  const { me, viewer } = useSession();
  return hasPermission(viewer, "ORG_BROADCAST") ? null : (me.groups[0]?.id ?? null);
}
