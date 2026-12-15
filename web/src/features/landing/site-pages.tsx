import Link from "next/link";
import { Icon } from "@/components/ui/icon";
import { siteConfig } from "@/lib/site-config";
import { ContactForm } from "./contact-form";
import { faqs, modules, parentPoints, privacyCards, schoolPoints } from "./content";
import { PageHero, SiteShell } from "./site-shell";

/** /ozellikler: modüller tek tek, her biri veli ve kreş açısından; ardından veliler | kreşler ve gizlilik. */
export function FeaturesPage() {
  return (
    <SiteShell>
      <PageHero id="ozellikler-baslik" title="Özellikler" lead="Kreşin bütün günlük işleri tek uygulamada. Her modül velinin gördüğünü ve kreşin yaptığını birlikte düşünür; kullanmadığınız modülü kapatabilirsiniz.">
        <nav aria-label="Modüller" className="lp-chips">
          <ul className="lp-plain">
            {modules.map((m) => (
              <li key={m.id}>
                <a href={`#${m.id}`}>{m.title}</a>
              </li>
            ))}
          </ul>
        </nav>
      </PageHero>

      <section className="lp-s" aria-labelledby="moduller-baslik">
        <div className="lp-w">
          <h2 id="moduller-baslik" className="lp-h2">
            Modüller
          </h2>
          <ul className="lp-mods lp-plain">
            {modules.map((m) => (
              <li key={m.id} id={m.id} className="lp-card lp-mod">
                <span className="lp-ic" style={{ ["--cx" as string]: m.color }}>
                  <Icon name={m.icon} size={28} color={m.color} />
                </span>
                <h3>{m.title}</h3>
                <p>{m.text}</p>
                <dl className="lp-sides">
                  <div>
                    <dt>Veli için</dt>
                    <dd>{m.parent}</dd>
                  </div>
                  <div>
                    <dt>Kreş için</dt>
                    <dd>{m.school}</dd>
                  </div>
                </dl>
              </li>
            ))}
          </ul>
        </div>
      </section>

      <section className="lp-s lp-band" aria-label="Veliler ve kreşler">
        <div className="lp-w lp-two top">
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
              <Link href="/iletisim" className="lp-b sm p">
                İletişime geç
              </Link>
            </div>
          </article>
        </div>
        <p className="lp-cap lp-center lp-w">İki taraf da aynı uygulamayı kullanır, girişte rolüne göre açılır.</p>
      </section>

      <section id="gizlilik" className="lp-s" aria-labelledby="gizlilik-baslik">
        <div className="lp-w">
          <h2 id="gizlilik-baslik" className="lp-h2">
            Çocuğunuzun bilgisi güvende
          </h2>
          <p className="lp-lead">Kreşler için tasarlanmış gizlilik kuralları baştan uygulamanın içinde.</p>
          <ul className="lp-grid lp-plain">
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
          <div className="lp-btns">
            <Link href="/ekranlar" className="lp-b p">
              Ekranları görün
            </Link>
            <Link href="/sss" className="lp-b">
              Sık sorulan sorular
            </Link>
          </div>
        </div>
      </section>
    </SiteShell>
  );
}

/** /sss: sık sorulan sorular. */
export function FaqPage() {
  return (
    <SiteShell>
      <PageHero id="sss-baslik" title="Sık sorulan sorular" lead="Veliler ve kreşlerden en sık gelen sorular. Yanıtını bulamadığınız bir soru varsa bize yazın." />
      <section className="lp-s" aria-label="Sorular ve yanıtlar">
        <div className="lp-w">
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
          <div className="lp-btns">
            <Link href="/iletisim" className="lp-b p">
              Sorunuzu yazın
            </Link>
          </div>
        </div>
      </section>
    </SiteShell>
  );
}

/** /iletisim: iletişim formu (talepler Platform Yönetimi › Talepler / İletişim kutusuna düşer). */
export function ContactPage() {
  return (
    <SiteShell>
      <section className="lp-s lp-band lp-hero" aria-labelledby="iletisim-baslik">
        <div className="lp-w lp-two top">
          <div>
            <h1 id="iletisim-baslik" className="lp-big">
              İletişime geçin
            </h1>
            <p className="lp-lead">Kreşiniz için soru ya da talebiniz varsa yazın, size dönelim.</p>
            <p className="lp-mail">
              E-posta: <a href={`mailto:${siteConfig.contactEmail}`}>{siteConfig.contactEmail}</a>
            </p>
            <p className="lp-cap">
              Önce sık sorulan sorulara göz atmak isterseniz: <Link href="/sss">SSS</Link>
            </p>
          </div>
          <ContactForm />
        </div>
      </section>
    </SiteShell>
  );
}
