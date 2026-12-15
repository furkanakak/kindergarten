import Image from "next/image";
import Link from "next/link";
import { desktopScreens, phoneScreens } from "./screens";
import { PageHero, SiteShell } from "./site-shell";

/**
 * /ekranlar: uygulamanın gerçek ekranları; telefon çerçevesinde veli ve personel ekranları, pencere çerçevesinde
 * masaüstü ekranları. Her görüntünün altında ne işe yaradığı yazar. Görüntüler zaten boyutlandırılmış webp olduğu için
 * Next görüntü işleyicisinden geçmez (`unoptimized`); tembel yüklenir.
 */
export function ScreensPage() {
  return (
    <SiteShell>
      <PageHero id="ekranlar-baslik" title="Ekranlar" lead="Telefon ve bilgisayar uygulamasından gerçek ekranlar. Görüntülerdeki kurum ve kişiler demo verisidir.">
        <nav aria-label="Ekran grupları" className="lp-chips">
          <ul className="lp-plain">
            {phoneScreens.map((g) => (
              <li key={g.id}>
                <a href={`#${g.id}`}>{g.group}</a>
              </li>
            ))}
            <li>
              <a href="#masaustu">Masaüstü</a>
            </li>
          </ul>
        </nav>
      </PageHero>

      {phoneScreens.map((g, gi) => (
        <section key={g.id} id={g.id} className={`lp-s${gi % 2 ? " lp-band" : ""}`} aria-labelledby={`${g.id}-baslik`}>
          <div className="lp-w">
            <h2 id={`${g.id}-baslik`} className="lp-h2">
              {g.group}
            </h2>
            <p className="lp-lead">{g.lead}</p>
            <ul className="lp-shots lp-plain">
              {g.screens.map((s) => (
                <li key={s.file}>
                  <figure className="lp-shot">
                    <div className="lp-phone">
                      <Image src={`/ekranlar/${s.file}`} width={s.width} height={s.height} alt={s.alt} unoptimized />
                    </div>
                    <figcaption>
                      <b>{s.title}</b>
                      <span>{s.text}</span>
                    </figcaption>
                  </figure>
                </li>
              ))}
            </ul>
          </div>
        </section>
      ))}

      <section id="masaustu" className={`lp-s${phoneScreens.length % 2 ? " lp-band" : ""}`} aria-labelledby="masaustu-baslik">
        <div className="lp-w">
          <h2 id="masaustu-baslik" className="lp-h2">
            Masaüstü uygulaması
          </h2>
          <p className="lp-lead">Öğretmen ve yöneticiler aynı uygulamayı Windows ya da Mac bilgisayarda da kullanır; geniş ekranda menü solda durur.</p>
          {desktopScreens.map((s) => (
            <figure key={s.file} className="lp-desk">
              <div className="lp-desk-frame">
                <div className="lp-desk-bar" aria-hidden="true">
                  <i />
                  <i />
                  <i />
                </div>
                <Image src={`/ekranlar/${s.file}`} width={s.width} height={s.height} alt={s.alt} unoptimized />
              </div>
              <figcaption>
                <b>{s.title}</b>
                <span>{s.text}</span>
              </figcaption>
            </figure>
          ))}
          <div className="lp-btns">
            <Link href="/ozellikler" className="lp-b p">
              Özellikleri inceleyin
            </Link>
            <Link href="/#indir" className="lp-b">
              Uygulamayı indirin
            </Link>
          </div>
        </div>
      </section>
    </SiteShell>
  );
}
