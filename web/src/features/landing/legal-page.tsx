import Link from "next/link";
import { Brand, SiteFooter } from "./parts";
import "./landing.css";

const documents = [
  { id: "kvkk", title: "KVKK aydınlatma metni" },
  { id: "gizlilik", title: "Gizlilik politikası" },
  { id: "kosullar", title: "Kullanım koşulları" },
  { id: "cerez", title: "Çerez politikası" },
];

/**
 * Tanıtım sitesinin yasal metinleri. Metinler henüz yazılmadı: her başlığın yeri hazır, içerik yayından önce
 * hukuk danışmanıyla birlikte doldurulacak. Uygulama içindeki kurum KVKK metinleri ayrıdır (kurumlar kendi metnini yayınlar).
 */
export function LegalPage() {
  return (
    <div className="lp">
      <a href="#icerik" className="lp-skip">
        İçeriğe geç
      </a>
      <header className="lp-top">
        <div className="lp-w">
          <Brand />
          <div className="lp-top-cta">
            <Link href="/#iletisim" className="lp-b sm">
              İletişim
            </Link>
          </div>
        </div>
      </header>
      <main id="icerik" tabIndex={-1} className="lp-s">
        <div className="lp-w lp-legal">
          <h1 className="lp-h2">Yasal metinler</h1>
          {documents.map((d) => (
            <section key={d.id} id={d.id} className="lp-card" aria-labelledby={`${d.id}-baslik`}>
              <h2 id={`${d.id}-baslik`} style={{ fontSize: 24 }}>
                {d.title}
              </h2>
              <p className="is-todo" data-placeholder="true">
                <span className="lp-todo">Doldurulacak</span>
                Bu metin hazırlanıyor ve yayından önce eklenecek.
              </p>
            </section>
          ))}
        </div>
      </main>
      <SiteFooter />
    </div>
  );
}
