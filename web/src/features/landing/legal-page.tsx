import { SiteShell } from "./site-shell";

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
    <SiteShell mainClassName="lp-s">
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
    </SiteShell>
  );
}
