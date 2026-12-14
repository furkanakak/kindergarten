import type { ContextDto } from "@/api/schema";
import { roleLabel } from "./labels";

/** Kurum seçicisindeki ad: "Papatya · Defne, Kerem" (veli) ya da "Lale · Öğretmen" (personel). */
export function contextLabel(c: ContextDto): string {
  const children = (c.children ?? []).map((ch) => ch.firstName).join(", ");
  const who = c.role === "GUARDIAN" && children ? children : roleLabel[c.role];
  return `${c.organization.name} · ${who}`;
}
