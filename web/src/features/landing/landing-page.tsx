import Link from "next/link";
import { Icon } from "@/components/ui/icon";
import { formatPostDate, sortedPosts } from "@/features/blog/posts";
import { features, homeTeasers, parentPoints, schoolPoints } from "./content";
import { LegacyAnchorRedirect } from "./legacy-anchor-redirect";
import { Clouds, StoreButtons, VideoSlot } from "./parts";
import { SiteShell } from "./site-shell";

/**
 * Ana sayfa: kısa tanıtım ve diğer sayfalara götüren bölümler (Özellikler, Ekranlar, Blog, İletişim), indirme
 * bölümü (#indir). Site çok sayfalıdır; eski tek sayfa bağlantıları (/#iletisim gibi) yeni sayfalara geçirilir.
 */
export function LandingPage() {
  const latest = sortedPosts().slice(0, 3);
  return (
    <SiteShell>
      <LegacyAnchorRedirect />
      <section className="lp-s lp-band lp-hero" aria-labelledby="giris-baslik">
        <Clouds />
        <div className="lp-w lp-two">
          <div>
            <h1 id="giris-baslik" className="lp-big">
              Kreş ile aile arasında tek uygulama
            </h1>
            <p className="lp-lead">
              Veliler çocuğunun gününü telefondan izler. Öğretmen ve yöneticiler yoklamadan aidata kadar her işi telefon ya da bilgisayardan yürütür.
            </p>
            <StoreButtons />
            <p className="lp-note">
              <Icon name="users" size={22} color="var(--lp-c3)" />
              Tek uygulama: veliler ve kreş personeli aynı uygulamayı kullanır.
            </p>
          </div>
          <VideoSlot />
        </div>
      </section>

      <section className="lp-s" aria-labelledby="ozet-baslik">
        <div className="lp-w">
          <h2 id="ozet-baslik" className="lp-h2">
            Neler var?
          </h2>
          <ul className="lp-grid lp-plain">
            {features.map((f) => (
              <li key={f.title} className="lp-card">
                <span className="lp-ic" style={{ ["--cx" as string]: f.color }}>
                  <Icon name={f.icon} size={28} color={f.color} />
                </span>
                <h3>{f.title}</h3>
                <p>{f.text}</p>
              </li>
            ))}
          </ul>
          <div className="lp-btns">
            <Link href="/ozellikler" className="lp-b p">
              Bütün özellikler
            </Link>
          </div>
        </div>
      </section>

      <section className="lp-s lp-band" aria-label="Veliler ve kreşler">
        <div className="lp-w lp-two top">
          <article className="lp-card" aria-labelledby="veliler-baslik">
            <span className="lp-tag" style={{ background: "var(--lp-c4)" }}>
              Veliler
            </span>
            <h2 id="veliler-baslik" className="lp-h2">
              Çocuğunuzun günü cebinizde
            </h2>
            <ul className="lp-ok">
              {parentPoints.map((p) => (
                <li key={p}>{p}</li>
              ))}
            </ul>
            <div className="lp-btns">
              <Link href="/ozellikler#veliler" className="lp-b sm">
                Veliler için
              </Link>
            </div>
          </article>
          <article className="lp-card" aria-labelledby="kresler-baslik">
            <span className="lp-tag" style={{ background: "var(--lp-c1)" }}>
              Kreşler
            </span>
            <h2 id="kresler-baslik" className="lp-h2">
              Öğretmen hızlı, yönetici rahat
            </h2>
            <ul className="lp-ok">
              {schoolPoints.map((p) => (
                <li key={p}>{p}</li>
              ))}
            </ul>
            <div className="lp-btns">
              <Link href="/ozellikler#kresler" className="lp-b sm">
                Kreşler için
              </Link>
              <Link href="/iletisim" className="lp-b sm p">
                İletişime geç
              </Link>
            </div>
          </article>
        </div>
      </section>

      <section className="lp-s" aria-labelledby="kesfet-baslik">
        <div className="lp-w">
          <h2 id="kesfet-baslik" className="lp-h2">
            Yakından tanıyın
          </h2>
          <ul className="lp-grid lp-plain">
            {homeTeasers.map((t) => (
              <li key={t.href} className="lp-card lp-teaser">
                <span className="lp-ic" style={{ ["--cx" as string]: t.color }}>
                  <Icon name={t.icon} size={28} color={t.color} />
                </span>
                <h3>
                  <Link href={t.href} className="lp-stretch">
                    {t.title}
                  </Link>
                </h3>
                <p>{t.text}</p>
                <span className="lp-more" aria-hidden="true">
                  {t.cta} →
                </span>
              </li>
            ))}
          </ul>
        </div>
      </section>

      <section className="lp-s lp-band" aria-labelledby="blog-baslik">
        <div className="lp-w">
          <h2 id="blog-baslik" className="lp-h2">
            Blogdan
          </h2>
          <ul className="lp-grid lp-plain">
            {latest.map((p) => (
              <li key={p.slug} className="lp-card lp-teaser">
                <span className="lp-meta">
                  {p.category} · <time dateTime={p.date}>{formatPostDate(p.date)}</time>
                </span>
                <h3>
                  <Link href={`/blog/${p.slug}`} className="lp-stretch">
                    {p.title}
                  </Link>
                </h3>
                <p>{p.description}</p>
              </li>
            ))}
          </ul>
          <div className="lp-btns">
            <Link href="/blog" className="lp-b">
              Bütün yazılar
            </Link>
          </div>
        </div>
      </section>

      <section id="indir" className="lp-s lp-center" aria-labelledby="indir-baslik">
        <div className="lp-w">
          <h2 id="indir-baslik" className="lp-big">
            Tek uygulama, her cihazda
          </h2>
          <p className="lp-lead">Veliler ve kreş personeli aynı uygulamayı indirir. Telefonda, tablette ve bilgisayarda çalışır.</p>
          <StoreButtons />
        </div>
      </section>
    </SiteShell>
  );
}
