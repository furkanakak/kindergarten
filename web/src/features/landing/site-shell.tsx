import type { ReactNode } from "react";
import { Brand, SiteFooter } from "./parts";
import { SiteNav } from "./site-nav";
import "./landing-tokens.css";
import "./landing.css";

/**
 * Tanıtım sitesinin bütün sayfalarının ortak iskeleti: "İçeriğe geç" bağlantısı, üst menü, ana içerik ve alt bilgi.
 * Her sayfa içeriğini `main` içine verir; sayfanın tek `h1`'i sayfanın kendisindedir.
 */
export function SiteShell({ children, mainClassName }: { children: ReactNode; mainClassName?: string }) {
  return (
    <div className="lp">
      <a href="#icerik" className="lp-skip">
        İçeriğe geç
      </a>
      <header className="lp-top">
        <div className="lp-w">
          <Brand />
          <SiteNav />
        </div>
      </header>
      <main id="icerik" tabIndex={-1} className={mainClassName}>
        {children}
      </main>
      <SiteFooter />
    </div>
  );
}

/** Alt sayfaların başlık bandı: h1 ve kısa açıklama. */
export function PageHero({ id, title, lead, children }: { id: string; title: string; lead: string; children?: ReactNode }) {
  return (
    <section className="lp-s lp-band lp-hero lp-page-hero" aria-labelledby={id}>
      <div className="lp-w">
        <h1 id={id} className="lp-big">
          {title}
        </h1>
        <p className="lp-lead">{lead}</p>
        {children}
      </div>
    </section>
  );
}
