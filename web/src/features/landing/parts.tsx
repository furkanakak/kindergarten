import Link from "next/link";
import { siteConfig, stores, type StoreKey } from "@/lib/site-config";
import { navLinks } from "./content";

/** Bulut logosu (süs; adı yanındaki yazı taşır). */
export function CloudLogo({ size = 36 }: { size?: number }) {
  return (
    <svg width={size} height={Math.round(size * 0.7)} viewBox="0 0 40 28" aria-hidden="true">
      <path d="M10 26a8 8 0 0 1-1-16 11 11 0 0 1 21 2 7 7 0 0 1 0 14z" fill="var(--lp-brand)" />
    </svg>
  );
}

export function Brand({ href = "/" }: { href?: string }) {
  return (
    <Link href={href} className="lp-logo">
      <CloudLogo />
      {siteConfig.brandName}
    </Link>
  );
}

const storeIcon: Record<StoreKey, string> = {
  play: "M5 3.5v17l9-8.5zM5 3.5l12 7-3 2zM5 20.5l12-7-3-1.5zM17 10.5l2.8 1.5L17 13.5z",
  appStore: "M15.5 3c.2 1.4-.4 2.7-1.3 3.6-.9.9-2 1.4-3.2 1.3-.2-1.3.4-2.6 1.3-3.5.9-.9 2.1-1.4 3.2-1.4zM19 16.6c-.5 1.2-.8 1.7-1.5 2.8-1 1.4-2.3 3.1-3.9 3.1-1.4 0-1.8-.9-3.6-.9-1.9 0-2.3.9-3.7.9-1.6 0-2.8-1.6-3.8-3C.1 15.6-.3 11 1.6 8.6 2.8 7 4.6 6 6.3 6c1.7 0 2.8.9 4.2.9 1.4 0 2.2-.9 4.2-.9 1.5 0 3.1.8 4.2 2.2-3.7 2-3.1 7.3.1 8.4z",
  windows: "M3 5.5l7.5-1v7H3zM11.5 4.3 21 3v8.5h-9.5zM3 12.5h7.5v7L3 18.5zM11.5 12.5H21V21l-9.5-1.3z",
  mac: "M4 5h16a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zM9 20h6M12 17v3",
};

function StoreIcon({ store }: { store: StoreKey }) {
  const outline = store === "mac";
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true" style={outline ? { fill: "none", stroke: "currentColor", strokeWidth: 2, strokeLinecap: "round" } : { fill: "currentColor" }}>
      <path d={storeIcon[store]} />
    </svg>
  );
}

/**
 * Dört indirme düğmesi (Google Play, App Store, Windows, Mac). Bağlantısı henüz yazılmamış olan tıklanamaz,
 * "Yakında" yazar; adres [siteConfig.storeLinks]'e girilince gerçek bağlantı olur.
 */
export function StoreButtons({ className = "lp-btns" }: { className?: string }) {
  return (
    <ul className={className} style={{ listStyle: "none", padding: 0 }} aria-label="Uygulamayı indir">
      {stores.map((s) => {
        const href = siteConfig.storeLinks[s.key];
        return (
          <li key={s.key} style={{ display: "contents" }}>
            {href ? (
              <a className="lp-store" href={href} target="_blank" rel="noopener noreferrer">
                <StoreIcon store={s.key} />
                <span>
                  <small>{s.caption}</small>
                  <b>{s.name}</b>
                </span>
              </a>
            ) : (
              <span className="lp-store is-soon" aria-disabled="true" title="Bağlantı yakında eklenecek">
                <StoreIcon store={s.key} />
                <span>
                  <small>Yakında</small>
                  <b>{s.name}</b>
                </span>
              </span>
            )}
          </li>
        );
      })}
    </ul>
  );
}

/** Tanıtım videosu: adres yoksa 16:9 yer tutucu. */
export function VideoSlot() {
  const url = siteConfig.videoUrl;
  if (url) {
    return (
      <div className="lp-video">
        {/\.(mp4|webm)(\?|$)/i.test(url) ? (
          <video src={url} controls preload="none" aria-label={`${siteConfig.brandName} tanıtım videosu`} />
        ) : (
          <iframe src={url} title={`${siteConfig.brandName} tanıtım videosu`} loading="lazy" allow="encrypted-media; picture-in-picture; fullscreen" allowFullScreen />
        )}
      </div>
    );
  }
  return (
    <figure className="lp-video" style={{ margin: 0 }}>
      <span className="lp-play" aria-hidden="true">
        <svg width="30" height="30" viewBox="0 0 24 24">
          <path d="M7 4l13 8-13 8z" fill="var(--lp-brand-strong)" />
        </svg>
      </span>
      <figcaption className="lp-video-cap">Tanıtım videosu yakında</figcaption>
    </figure>
  );
}

/** Süs bulutları (Giriş bölümü). */
export function Clouds() {
  const d = "M10 26a8 8 0 0 1-1-16 11 11 0 0 1 21 2 7 7 0 0 1 0 14z";
  return (
    <div className="lp-clouds" aria-hidden="true">
      {["a", "b", "c"].map((k) => (
        <svg key={k} className={`lp-cloud ${k}`} viewBox="0 0 40 28">
          <path d={d} />
        </svg>
      ))}
    </div>
  );
}

/** Alt bilgi: Site (menüdeki sayfalar), Uygulama, Kreşler, Yasal. */
export function SiteFooter() {
  return (
    <footer className="lp-foot">
      <div className="lp-w">
        <div>
          <Brand />
          <p style={{ marginTop: 12 }}>{siteConfig.tagline}</p>
        </div>
        <nav aria-labelledby="ft-site">
          <h2 id="ft-site">Site</h2>
          <ul>
            <li><Link href="/">Ana sayfa</Link></li>
            {navLinks.map((l) => (
              <li key={l.href}><Link href={l.href}>{l.label}</Link></li>
            ))}
          </ul>
        </nav>
        <nav aria-labelledby="ft-app">
          <h2 id="ft-app">Uygulama</h2>
          <ul>
            {stores.map((s) => {
              const href = siteConfig.storeLinks[s.key];
              return <li key={s.key}>{href ? <a href={href} target="_blank" rel="noopener noreferrer">{s.name}</a> : <span className="soon">{s.name} (yakında)</span>}</li>;
            })}
          </ul>
        </nav>
        <nav aria-labelledby="ft-kres">
          <h2 id="ft-kres">Kreşler</h2>
          <ul>
            <li><Link href="/iletisim">Bize yazın</Link></li>
            <li><a href={`mailto:${siteConfig.contactEmail}`}>Destek</a></li>
          </ul>
        </nav>
        <nav aria-labelledby="ft-legal">
          <h2 id="ft-legal">Yasal</h2>
          <ul>
            <li><Link href="/yasal#kvkk">KVKK aydınlatma metni</Link></li>
            <li><Link href="/yasal#gizlilik">Gizlilik politikası</Link></li>
            <li><Link href="/yasal#kosullar">Kullanım koşulları</Link></li>
            <li><Link href="/yasal#cerez">Çerez politikası</Link></li>
          </ul>
        </nav>
        <p className="lp-copy">© {siteConfig.brandName}</p>
      </div>
    </footer>
  );
}
