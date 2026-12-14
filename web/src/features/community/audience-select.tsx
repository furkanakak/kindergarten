"use client";

import { useSession } from "@/components/app/session-context";
import { hasPermission } from "@/lib/access";
import { Field, Select } from "@/components/ui/form";

/** Kurum geneli seçeneğinin değeri. Sözleşmede kurum geneli `groupId: null` demektir. */
const WHOLE_ORGANIZATION = "";

/**
 * Duyuru, etkinlik ve anketin kime gideceği. Kurum geneli paylaşım ORG_BROADCAST izni ister;
 * izni olmayan öğretmen yalnızca kendi sınıflarını görür.
 */
export function AudienceSelect({ value, onChange }: { value: string | null; onChange: (groupId: string | null) => void }) {
  const { me, viewer } = useSession();
  const canBroadcast = hasPermission(viewer, "ORG_BROADCAST");
  return (
    <Field label="Kime">
      {(id) => (
        <Select id={id} value={value ?? WHOLE_ORGANIZATION} onChange={(e) => onChange(e.target.value || null)}>
          {canBroadcast && <option value={WHOLE_ORGANIZATION}>Tüm kurum</option>}
          {me.groups.map((g) => (
            <option key={g.id} value={g.id}>
              {g.name}
            </option>
          ))}
        </Select>
      )}
    </Field>
  );
}

/** Formun ilk değeri: izin varsa kurum geneli, yoksa ilk sınıf. */
export function useDefaultAudience(): string | null {
  const { me, viewer } = useSession();
  return hasPermission(viewer, "ORG_BROADCAST") ? null : (me.groups[0]?.id ?? null);
}
