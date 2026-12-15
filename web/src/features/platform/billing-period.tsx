import type { BillingPeriod } from "@/api/schema";
import { formatMonth, monthOf } from "@/lib/format";
import { billingPeriodLabel } from "@/lib/labels";
import { Select } from "@/components/ui/form";

/** "Aralık 2026" ya da yıllıkta "Aralık 2026 – Kasım 2027 (yıllık)". */
export function paymentPeriodLabel(p: { billingPeriod: BillingPeriod; periodStart: string; periodEnd: string }): string {
  const first = formatMonth(monthOf(p.periodStart));
  if (p.billingPeriod === "MONTHLY") return first;
  return `${first} – ${formatMonth(monthOf(p.periodEnd))} (yıllık)`;
}

/** Kurumun ücretlendirme dönemi seçimi; kurum açarken ve düzenlerken aynı. */
export function BillingPeriodSelect({ id, value, onChange, disabled }: { id: string; value: BillingPeriod; onChange: (value: BillingPeriod) => void; disabled?: boolean }) {
  return (
    <Select id={id} value={value} disabled={disabled} onChange={(e) => onChange(e.target.value as BillingPeriod)}>
      <option value="MONTHLY">{billingPeriodLabel.MONTHLY}</option>
      <option value="YEARLY">{billingPeriodLabel.YEARLY}</option>
    </Select>
  );
}

