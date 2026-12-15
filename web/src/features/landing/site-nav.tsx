"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useEffect, useId, useState } from "react";
import { downloadHref, isActiveLink, navLinks } from "./content";
import { ThemeControl } from "./theme-control";

/**
 * Üst menü. Her öğe ayrı bir sayfadır; bulunulan sayfa `aria-current="page"` ile işaretlenir ve vurgulu görünür.
 * Dar ekranda (≤ 900 px) bağlantılar "Menü" düğmesiyle açılan panelde durur; Escape ya da bir bağlantı paneli kapatır.
 * Tema seçici (Sistem / Açık / Koyu) geniş ekranda üst menüde, dar ekranda menü panelinin altındadır.
 */
export function SiteNav() {
  const pathname = usePathname();
  const panelId = useId();
  const [open, setOpen] = useState(false);

  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open]);

  const links = (className: string) => (
    <ul className={className}>
      {navLinks.map((l) => {
        const active = isActiveLink(l.href, pathname);
        return (
          <li key={l.href}>
            <Link href={l.href} aria-current={active ? "page" : undefined} className={active ? "is-active" : undefined} onClick={() => setOpen(false)}>
              {l.label}
            </Link>
          </li>
        );
      })}
    </ul>
  );

  return (
    <>
      <nav aria-label="Ana menü" className="lp-nav">
        {links("lp-links")}
      </nav>
      <div className="lp-top-cta">
        <ThemeControl className="lp-theme-top" />
        <Link href={downloadHref} className="lp-b sm p">
          İndir
        </Link>
        <button type="button" className="lp-b sm lp-menu-btn" aria-expanded={open} aria-controls={panelId} onClick={() => setOpen((o) => !o)}>
          {open ? "Kapat" : "Menü"}
        </button>
      </div>
      <nav id={panelId} aria-label="Ana menü (mobil)" className="lp-mnav" hidden={!open}>
        {links("lp-mlinks")}
        <div className="lp-mtheme">
          <span aria-hidden="true">Tema</span>
          <ThemeControl />
        </div>
      </nav>
    </>
  );
}
