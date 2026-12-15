import { Icon } from "@/components/ui/icon";
import { siteConfig } from "@/lib/site-config";
import { ContactForm } from "./contact-form";
import { faqs, features, navLinks, parentPoints, privacyCards, schoolPoints } from "./content";
import { Brand, Clouds, SiteFooter, StoreButtons, VideoSlot } from "./parts";
import "./landing.css";

/**
 * Tanıtım sitesi, onaylı "Klasik akış" yerleşimi (15 Aralık 2026):
 * Menü → Giriş (video, indirme) → Özellikler → Veliler | Kreşler → Gizlilik → İndirme (tek uygulama) → SSS →
 * İletişim formu → Alt bilgi. Fiyat ve demo talebi yok. Form talepleri Platform Yönetimi'ndeki
 * "Talepler / İletişim" kutusuna düşer.
 */
export function LandingPage() {
  return (
    <div className="lp">
      <a href="#icerik" className="lp-skip">
        İçeriğe geç
      </a>
      <header className="lp-top">
        <div className="lp-w">
          <Brand />
          <nav aria-label="Ana menü">
            <ul className="lp-links">
              {navLinks.map((l) => (
                <li key={l.href}>
                  <a href={l.href}>{l.label}</a>
                </li>
              ))}
            </ul>
          </nav>
          <div className="lp-top-cta">
            <a href="#iletisim" className="lp-b sm">
              İletişim
            </a>
            <a href="#indir" className="lp-b sm p">
              İndir
            </a>
          </div>
        </div>
      </header>

      <main id="icerik" tabIndex={-1}>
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

        <section id="ozellikler" className="lp-s" aria-labelledby="ozellikler-baslik">
          <div className="lp-w">
            <h2 id="ozellikler-baslik" className="lp-h2">
              Neler var?
            </h2>
            <ul className="lp-grid" style={{ listStyle: "none", padding: 0 }}>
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
          </div>
        </section>

        <section className="lp-s lp-band" aria-label="Veliler ve kreşler">
          <div className="lp-w">
            <div className="lp-two top">
              <article id="veliler" className="lp-card" aria-labelledby="veliler-baslik">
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
              </article>
              <article id="kresler" className="lp-card" aria-labelledby="kresler-baslik">
                <span className="lp-tag" style={{ background: "var(--lp-brand)" }}>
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
                  <a href="#iletisim" className="lp-b sm p">
                    İletişime geç
                  </a>
                </div>
              </article>
            </div>
            <p className="lp-cap lp-center">İki taraf da aynı uygulamayı kullanır, girişte rolüne göre açılır.</p>
          </div>
        </section>

        <section id="gizlilik" className="lp-s" aria-labelledby="gizlilik-baslik">
          <div className="lp-w">
            <h2 id="gizlilik-baslik" className="lp-h2">
              Çocuğunuzun bilgisi güvende
            </h2>
            <p className="lp-lead">Kreşler için tasarlanmış gizlilik kuralları baştan uygulamanın içinde.</p>
            <ul className="lp-grid" style={{ listStyle: "none", padding: 0 }}>
              {privacyCards.map((c) => (
                <li key={c.title} className="lp-card">
                  <span className="lp-ic">
                    <Icon name={c.icon} size={28} />
                  </span>
                  <h3>{c.title}</h3>
                  <p>{c.text}</p>
                </li>
              ))}
            </ul>
          </div>
        </section>

        <section id="indir" className="lp-s lp-band lp-center" aria-labelledby="indir-baslik">
          <div className="lp-w">
            <h2 id="indir-baslik" className="lp-big">
              Tek uygulama, her cihazda
            </h2>
            <p className="lp-lead">Veliler ve kreş personeli aynı uygulamayı indirir. Telefonda, tablette ve bilgisayarda çalışır.</p>
            <StoreButtons />
          </div>
        </section>

        <section id="sss" className="lp-s" aria-labelledby="sss-baslik">
          <div className="lp-w">
            <h2 id="sss-baslik" className="lp-h2">
              Sık sorulan sorular
            </h2>
            <div className="lp-faq">
              {faqs.map((q) => (
                <details key={q.question}>
                  <summary>{q.question}</summary>
                  {q.placeholder ? (
                    <p className="is-todo" data-placeholder="true">
                      <span className="lp-todo">Doldurulacak</span>
                      {q.answer}
                    </p>
                  ) : (
                    <p>{q.answer}</p>
                  )}
                </details>
              ))}
            </div>
          </div>
        </section>

        <section id="iletisim" className="lp-s lp-band" aria-labelledby="iletisim-baslik">
          <div className="lp-w lp-two top">
            <div>
              <h2 id="iletisim-baslik" className="lp-h2">
                İletişime geçin
              </h2>
              <p className="lp-lead">Kreşiniz için soru ya da talebiniz varsa yazın, size dönelim.</p>
              <p className="lp-mail">
                E-posta: <a href={`mailto:${siteConfig.contactEmail}`}>{siteConfig.contactEmail}</a>
              </p>
            </div>
            <ContactForm />
          </div>
        </section>
      </main>

      <SiteFooter />
    </div>
  );
}
