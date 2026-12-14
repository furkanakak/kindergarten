"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import type { Feature, PlanDto } from "@/api/schema";
import { featureValues } from "@/api/schema";
import { api, unwrap } from "@/lib/api/client";
import { formatKurus, parseLiraToKurus } from "@/lib/format";
import { featureLabel } from "@/lib/labels";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView } from "@/components/ui/feedback";
import { Checkbox, Field, Input } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { usePlatformSession } from "./platform-shell";

const plansKey = ["platform-plans"] as const;

/**
 * Paketler ve varsayılan modülleri. Paketteki modüller yeni açılan kurumda açık başlar; kurum yöneticisi
 * paketinin dışındaki modülü açamaz. Paketi değiştirmek mevcut kurumların açık modüllerini değiştirmez.
 */
export function PlansScreen() {
  const { can } = usePlatformSession();
  const editable = can("POST /api/platform/plans");
  const [editing, setEditing] = useState<string | null>(null);
  const query = useQuery({ queryKey: plansKey, queryFn: () => unwrap(api.GET("/api/platform/plans")) });
  return (
    <>
      <PageHeader title="Paketler" description="Fiyat, çocuk sınırı ve varsayılan modüller." color={moduleColor("star")} />
      <div className="grid gap-[18px]">
        <QueryView query={query}>
          {(plans) =>
            plans.length === 0 ? (
              <Empty>Paket yok.</Empty>
            ) : (
              <div className="grid gap-[18px] lg:grid-cols-3">
                {plans.map((plan) =>
                  editing === plan.id ? (
                    <PlanForm key={plan.id} existing={plan} onDone={() => setEditing(null)} />
                  ) : (
                    <Card
                      key={plan.id}
                      title={plan.name}
                      actions={editable && <Button size="sm" variant="secondary" onClick={() => setEditing(plan.id)}>Düzenle</Button>}
                    >
                      <p>
                        <b style={{ font: "800 28px/1 var(--fh)" }}>{formatKurus(plan.monthlyPriceKurus)}</b> <span className="muted">/ ay</span>
                      </p>
                      <p className="muted">
                        {plan.maxParticipants ? `En çok ${plan.maxParticipants} çocuk` : "Çocuk sınırı yok"} · {plan.organizationCount ?? 0} kurum
                        {!plan.active && <> · <Badge tone="neutral">Satışta değil</Badge></>}
                      </p>
                      <div className="role-r">
                        {plan.features.map((f) => (
                          <Badge key={f}>{featureLabel[f]}</Badge>
                        ))}
                      </div>
                    </Card>
                  ),
                )}
              </div>
            )
          }
        </QueryView>
        {editable && <PlanForm />}
      </div>
    </>
  );
}

function PlanForm({ existing, onDone }: { existing?: PlanDto; onDone?: () => void }) {
  const queryClient = useQueryClient();
  const [code, setCode] = useState(existing?.code ?? "");
  const [name, setName] = useState(existing?.name ?? "");
  const [price, setPrice] = useState(existing ? String(existing.monthlyPriceKurus / 100).replace(".", ",") : "");
  const [max, setMax] = useState(existing?.maxParticipants ? String(existing.maxParticipants) : "");
  const [features, setFeatures] = useState<Feature[]>(existing?.features ?? []);
  const [active, setActive] = useState(existing?.active ?? true);
  const priceKurus = parseLiraToKurus(price);

  const save = useMutation({
    mutationFn: () => {
      const body = { code: code.trim(), name: name.trim(), monthlyPriceKurus: priceKurus ?? 0, maxParticipants: max ? Number(max) : null, features, active };
      return existing
        ? unwrap(api.PUT("/api/platform/plans/{planId}", { params: { path: { planId: existing.id } }, body }))
        : unwrap(api.POST("/api/platform/plans", { body }));
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: plansKey });
      if (!existing) {
        setCode("");
        setName("");
        setPrice("");
        setMax("");
        setFeatures([]);
      }
      onDone?.();
    },
  });
  const toggle = (f: Feature) => setFeatures((list) => (list.includes(f) ? list.filter((x) => x !== f) : [...list, f]));
  const submit = (event: FormEvent) => {
    event.preventDefault();
    save.mutate();
  };

  return (
    <Card title={existing ? `${existing.name} · düzenle` : "Yeni paket"}>
      <form onSubmit={submit} className="grid gap-[14px]">
        <div className="grid gap-[14px] sm:grid-cols-2">
          <Field label="Kod" hint="Küçük harf, rakam, tire (ör. standart)">
            {(id) => <Input id={id} required pattern="[a-z0-9-]{2,32}" value={code} onChange={(e) => setCode(e.target.value)} />}
          </Field>
          <Field label="Ad">{(id) => <Input id={id} required value={name} onChange={(e) => setName(e.target.value)} />}</Field>
          <Field label="Aylık fiyat (₺)">
            {(id) => <Input id={id} required inputMode="decimal" value={price} onChange={(e) => setPrice(e.target.value)} aria-invalid={price !== "" && priceKurus === null} />}
          </Field>
          <Field label="Çocuk sınırı" hint="Boş: sınırsız">
            {(id) => <Input id={id} type="number" min={1} value={max} onChange={(e) => setMax(e.target.value)} />}
          </Field>
        </div>
        <fieldset>
          <legend className="lbl mb-2">Varsayılan modüller</legend>
          <div className="grid gap-2 sm:grid-cols-2">
            {featureValues.map((f) => (
              <div key={f} className="opt">
                <Checkbox label={featureLabel[f]} checked={features.includes(f)} onChange={() => toggle(f)} />
              </div>
            ))}
          </div>
        </fieldset>
        <Checkbox label="Satışta (yeni kurumlara seçilebilir)" checked={active} onChange={(e) => setActive(e.target.checked)} />
        {save.isError && <ErrorNotice error={save.error} />}
        <div className="btns">
          <Button type="submit" busy={save.isPending} disabled={priceKurus === null}>
            {existing ? "Kaydet" : "Paketi oluştur"}
          </Button>
          {onDone && <Button variant="ghost" onClick={onDone}>Vazgeç</Button>}
        </div>
      </form>
    </Card>
  );
}
