"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo, useState, type FormEvent } from "react";
import type { LanguageDto, TextEntryDto } from "@/api/schema";
import { api, unwrap } from "@/lib/api/client";
import { languageFlag } from "@/lib/phone";
import { Button } from "@/components/ui/button";
import { Empty, ErrorNotice, QueryView, SuccessNotice } from "@/components/ui/feedback";
import { bareControl, Checkbox, Field, Input, Textarea } from "@/components/ui/form";
import { moduleColor } from "@/components/ui/icon";
import { Badge, Card, PageHeader } from "@/components/ui/layout";
import { usePlatformSession } from "./platform-shell";

const languagesKey = ["platform-languages"] as const;
const textsKey = (locale: string) => ["platform-texts", locale] as const;
const PAGE_SIZE = 50;
const placeholders = (text: string) => [...new Set(text.match(/\{\d+\}/g) ?? [])].sort().join(" ");

/**
 * Uygulamadaki metinler ve diller. Türkçe kaynak metinler ve gömülü çeviriler uygulamanın içindedir;
 * burada yapılan değişiklik yeni bir dil paketi sürümü olarak yayınlanır, uygulamalar bir sonraki açılışta
 * yalnızca değişenleri indirir. Yeni sürüm (mağaza güncellemesi) gerekmez.
 */
export function TextsScreen() {
  const { can } = usePlatformSession();
  const languages = useQuery({ queryKey: languagesKey, queryFn: () => unwrap(api.GET("/api/platform/languages")) });
  const [locale, setLocale] = useState("en");

  return (
    <>
      <PageHeader
        title="Diller ve metinler"
        description="Uygulamadaki metinleri değiştirin ya da yeni dil ekleyin. Kaydedince yeni paket sürümü yayınlanır; uygulama bir sonraki açılışta yalnızca değişenleri indirir."
        color={moduleColor("msg")}
      />
      <QueryView query={languages}>
        {(list) => (
          <div className="grid gap-[18px]">
            <LanguagesCard languages={list} selected={locale} onSelect={setLocale} canManage={can("POST /api/platform/languages")} />
            {list.some((l) => l.code === locale) && <TextsCard key={locale} language={list.find((l) => l.code === locale)!} editable={can("PUT /api/platform/texts/{locale}")} />}
          </div>
        )}
      </QueryView>
    </>
  );
}

function LanguagesCard(props: { languages: LanguageDto[]; selected: string; onSelect: (code: string) => void; canManage: boolean }) {
  const queryClient = useQueryClient();
  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  const [rtl, setRtl] = useState(false);
  const create = useMutation({
    mutationFn: () => unwrap(api.POST("/api/platform/languages", { body: { code: code.trim(), name: name.trim(), rtl } })),
    onSuccess: (dto) => {
      void queryClient.invalidateQueries({ queryKey: languagesKey });
      setCode("");
      setName("");
      setRtl(false);
      props.onSelect(dto.code);
    },
  });
  const toggle = useMutation({
    mutationFn: (l: LanguageDto) =>
      unwrap(api.PUT("/api/platform/languages/{locale}", { params: { path: { locale: l.code } }, body: { name: l.name, enabled: !l.enabled, rtl: l.rtl } })),
    onSuccess: () => void queryClient.invalidateQueries({ queryKey: languagesKey }),
  });
  const submit = (e: FormEvent) => {
    e.preventDefault();
    create.mutate();
  };

  return (
    <Card title="Diller">
      <ul className="divide-y divide-[var(--line)]">
        {props.languages.map((l) => (
          <li key={l.code} className="flex flex-wrap items-center justify-between gap-2 py-2">
            <button type="button" onClick={() => props.onSelect(l.code)} className={`chip${props.selected === l.code ? " on" : ""}`} aria-pressed={props.selected === l.code}>
              <span aria-hidden>{languageFlag(l.code)}</span> {l.name} <span className="font-mono" style={{ fontSize: 12, opacity: 0.75 }}>{l.code}</span>
            </button>
            <span className="flex flex-wrap items-center gap-2">
              <Badge>sürüm {l.version}</Badge>
              {l.rtl && <Badge>sağdan sola</Badge>}
              {!l.enabled && <Badge tone="warning">kapalı</Badge>}
              {props.canManage && l.code !== "tr" && (
                <Button size="sm" variant="ghost" disabled={toggle.isPending} onClick={() => toggle.mutate(l)}>
                  {l.enabled ? "Kapat" : "Aç"}
                </Button>
              )}
            </span>
          </li>
        ))}
      </ul>
      {toggle.error && <ErrorNotice error={toggle.error} />}
      {props.canManage && (
        <form onSubmit={submit} className="grid gap-[14px] border-t border-[var(--line)] pt-4 sm:grid-cols-[120px_1fr_auto_auto] sm:items-center">
          <Field label="Kod" hint="de, ar, pt-BR">{(id) => <Input id={id} value={code} onChange={(e) => setCode(e.target.value)} maxLength={5} />}</Field>
          <Field label="Dilin kendi adıyla">{(id) => <Input id={id} value={name} onChange={(e) => setName(e.target.value)} maxLength={40} placeholder="Deutsch" />}</Field>
          <Checkbox label="Sağdan sola" checked={rtl} onChange={(e) => setRtl(e.target.checked)} />
          <Button type="submit" disabled={create.isPending || !code.trim() || !name.trim()}>
            Dil ekle
          </Button>
          {create.error && (
            <div className="sm:col-span-4">
              <ErrorNotice error={create.error} />
            </div>
          )}
        </form>
      )}
    </Card>
  );
}

function TextsCard({ language, editable }: { language: LanguageDto; editable: boolean }) {
  const queryClient = useQueryClient();
  const texts = useQuery({
    queryKey: textsKey(language.code),
    queryFn: () => unwrap(api.GET("/api/platform/texts/{locale}", { params: { path: { locale: language.code } } })),
  });
  const [changes, setChanges] = useState<Record<string, string | null>>({});
  const [search, setSearch] = useState("");
  const [onlyMissing, setOnlyMissing] = useState(false);
  const [page, setPage] = useState(0);
  const save = useMutation({
    mutationFn: () => unwrap(api.PUT("/api/platform/texts/{locale}", { params: { path: { locale: language.code } }, body: { changes } })),
    onSuccess: () => {
      setChanges({});
      void queryClient.invalidateQueries({ queryKey: textsKey(language.code) });
      void queryClient.invalidateQueries({ queryKey: languagesKey });
    },
  });
  const count = Object.keys(changes).length;

  return (
    <Card title={`${language.name} metinleri`}>
      <QueryView query={texts}>
        {(rows) => (
          <TextsTable
            rows={rows}
            isSource={language.code === "tr"}
            editable={editable}
            changes={changes}
            onChange={(key, value) => {
              setChanges((c) => ({ ...c, [key]: value }));
              save.reset();
            }}
            onRevert={(key) =>
              setChanges((c) => {
                const next = { ...c };
                delete next[key];
                return next;
              })
            }
            search={search}
            onSearch={(s) => {
              setSearch(s);
              setPage(0);
            }}
            onlyMissing={onlyMissing}
            onOnlyMissing={(v) => {
              setOnlyMissing(v);
              setPage(0);
            }}
            page={page}
            onPage={setPage}
          />
        )}
      </QueryView>
      {save.error && <ErrorNotice error={save.error} />}
      {save.isSuccess && <SuccessNotice>Yayınlandı. Uygulamalar bir sonraki açılışta değişiklikleri alır.</SuccessNotice>}
      {editable && (
        <div className="sticky bottom-0 flex flex-wrap items-center gap-3 border-t border-[var(--line)] bg-[var(--surface)] py-3">
          <Button disabled={count === 0 || save.isPending} onClick={() => save.mutate()}>
            {count === 0 ? "Değişiklik yok" : `${count} değişikliği yayınla`}
          </Button>
          {count > 0 && (
            <Button variant="ghost" onClick={() => setChanges({})}>
              Vazgeç
            </Button>
          )}
        </div>
      )}
    </Card>
  );
}

function TextsTable(props: {
  rows: TextEntryDto[];
  isSource: boolean;
  editable: boolean;
  changes: Record<string, string | null>;
  onChange: (key: string, value: string | null) => void;
  onRevert: (key: string) => void;
  search: string;
  onSearch: (s: string) => void;
  onlyMissing: boolean;
  onOnlyMissing: (v: boolean) => void;
  page: number;
  onPage: (p: number) => void;
}) {
  const { rows, changes } = props;
  const filtered = useMemo(() => {
    const q = props.search.trim().toLocaleLowerCase("tr");
    return rows.filter((r) => {
      if (props.onlyMissing && (r.value ?? r.embedded)) return false;
      if (!q) return true;
      return [r.key, r.source, r.embedded ?? "", r.value ?? ""].some((t) => t.toLocaleLowerCase("tr").includes(q));
    });
  }, [rows, props.search, props.onlyMissing]);
  const pages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE));
  const visible = filtered.slice(props.page * PAGE_SIZE, (props.page + 1) * PAGE_SIZE);

  return (
    <div className="grid gap-[14px]">
      <div className="flex flex-wrap items-center gap-3">
        <Field label="Ara">{(id) => <Input id={id} inline value={props.search} onChange={(e) => props.onSearch(e.target.value)} placeholder="anahtar ya da metin" />}</Field>
        {!props.isSource && <Checkbox label="Yalnızca çevrilmemişler" checked={props.onlyMissing} onChange={(e) => props.onOnlyMissing(e.target.checked)} />}
        <span className="muted">
          {filtered.length} / {rows.length} metin
        </span>
      </div>
      {visible.length === 0 ? (
        <Empty>Eşleşen metin yok</Empty>
      ) : (
        <ul className="divide-y divide-[var(--line)]">
          {visible.map((r) => {
            const changed = r.key in changes;
            const current = changed ? changes[r.key] : r.value;
            const fallback = r.embedded ?? r.source;
            const expected = placeholders(r.source);
            const wrongPlaceholders = current != null && placeholders(current) !== expected;
            return (
              <li key={r.key} className="grid gap-2 py-3 md:grid-cols-2">
                <div className="min-w-0">
                  <p className="note font-mono">{r.key}</p>
                  <p style={{ fontWeight: 700 }}>{r.source}</p>
                  {!props.isSource && r.embedded && <p className="note">Uygulamadaki: {r.embedded}</p>}
                </div>
                <div className="grid gap-1">
                  <Textarea
                    aria-label={`${r.key} metni`}
                    rows={Math.min(4, Math.max(1, Math.ceil((current ?? fallback).length / 60)))}
                    value={current ?? ""}
                    placeholder={fallback}
                    disabled={!props.editable}
                    onChange={(e) => props.onChange(r.key, e.target.value)}
                    className={bareControl}
                    style={{ minHeight: 0, padding: "10px 14px", ...(changed ? { borderColor: "var(--c2)", background: "color-mix(in srgb,var(--c2) 12%,var(--surface))" } : {}) }}
                  />
                  <div className="note flex flex-wrap items-center gap-2">
                    {current == null ? <span>Boş: uygulamadaki metin kullanılır</span> : <Badge tone="brand">Sunucudan</Badge>}
                    {wrongPlaceholders && <span className="text-[var(--danger-ink)]">Yer tutucular korunmalı: {expected || "yer tutucu olmamalı"}</span>}
                    {props.editable && r.value != null && !changed && (
                      <button type="button" className="link" onClick={() => props.onChange(r.key, null)}>
                        Uygulamadakine dön
                      </button>
                    )}
                    {changed && (
                      <button type="button" className="link" onClick={() => props.onRevert(r.key)}>
                        Değişikliği geri al
                      </button>
                    )}
                  </div>
                </div>
              </li>
            );
          })}
        </ul>
      )}
      {pages > 1 && (
        <div className="row">
          <Button size="sm" variant="secondary" disabled={props.page === 0} onClick={() => props.onPage(props.page - 1)}>
            Önceki
          </Button>
          <span>
            {props.page + 1} / {pages}
          </span>
          <Button size="sm" variant="secondary" disabled={props.page >= pages - 1} onClick={() => props.onPage(props.page + 1)}>
            Sonraki
          </Button>
        </div>
      )}
    </div>
  );
}

