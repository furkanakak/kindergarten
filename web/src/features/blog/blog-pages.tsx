import Link from "next/link";
import { PageHero, SiteShell } from "@/features/landing/site-shell";
import { siteConfig } from "@/lib/site-config";
import { formatPostDate, sortedPosts, type BlogPost, type PostBlock } from "./posts";

/** /blog: yazı listesi, yeniden eskiye. */
export function BlogListPage() {
  return (
    <SiteShell>
      <PageHero id="blog-baslik" title="Blog" lead="Kreş ile aile iletişimi, KVKK, günlük rapor ve teslim güvenliği üzerine pratik yazılar." />
      <section className="lp-s" aria-label="Yazılar">
        <div className="lp-w">
          <ul className="lp-grid lp-plain lp-posts">
            {sortedPosts().map((p) => (
              <li key={p.slug} className="lp-card lp-teaser">
                <span className="lp-meta">
                  {p.category} · <time dateTime={p.date}>{formatPostDate(p.date)}</time> · {p.readingMinutes} dk okuma
                </span>
                <h2 className="lp-post-title">
                  <Link href={`/blog/${p.slug}`} className="lp-stretch">
                    {p.title}
                  </Link>
                </h2>
                <p>{p.description}</p>
                <span className="lp-more" aria-hidden="true">
                  Devamını oku →
                </span>
              </li>
            ))}
          </ul>
        </div>
      </section>
    </SiteShell>
  );
}

function Block({ block }: { block: PostBlock }) {
  switch (block.type) {
    case "h2":
      return <h2>{block.text}</h2>;
    case "ul":
      return (
        <ul>
          {block.items.map((i) => (
            <li key={i}>{i}</li>
          ))}
        </ul>
      );
    case "tip":
      return (
        <aside className="lp-tip" aria-label="İpucu">
          <strong>İpucu: </strong>
          {block.text}
        </aside>
      );
    default:
      return <p>{block.text}</p>;
  }
}

/** Arama motorları için yazı bilgisi (schema.org Article). */
export function articleJsonLd(post: BlogPost) {
  return {
    "@context": "https://schema.org",
    "@type": "Article",
    headline: post.title,
    description: post.description,
    datePublished: post.date,
    inLanguage: "tr-TR",
    mainEntityOfPage: `${siteConfig.siteUrl}/blog/${post.slug}`,
    author: { "@type": "Organization", name: siteConfig.brandName },
    publisher: { "@type": "Organization", name: siteConfig.brandName },
  };
}

/** /blog/[slug]: tek yazı. */
export function BlogPostPage({ post }: { post: BlogPost }) {
  const others = sortedPosts().filter((p) => p.slug !== post.slug).slice(0, 3);
  return (
    <SiteShell>
      <script type="application/ld+json" dangerouslySetInnerHTML={{ __html: JSON.stringify(articleJsonLd(post)).replace(/</g, "\\u003c") }} />
      <article aria-labelledby="yazi-baslik">
        <header className="lp-s lp-band lp-hero lp-page-hero">
          <div className="lp-w lp-article-w">
            <nav aria-label="Konum" className="lp-crumbs">
              <Link href="/blog">← Blog</Link>
            </nav>
            <span className="lp-meta">
              {post.category} · <time dateTime={post.date}>{formatPostDate(post.date)}</time> · {post.readingMinutes} dk okuma
            </span>
            <h1 id="yazi-baslik" className="lp-big lp-article-h1">
              {post.title}
            </h1>
            <p className="lp-lead">{post.description}</p>
          </div>
        </header>
        <div className="lp-s">
          <div className="lp-w lp-article-w lp-prose">
            {post.body.map((b, i) => (
              <Block key={i} block={b} />
            ))}
          </div>
        </div>
      </article>
      {others.length > 0 && (
        <section className="lp-s lp-band" aria-labelledby="diger-baslik">
          <div className="lp-w">
            <h2 id="diger-baslik" className="lp-h2">
              Diğer yazılar
            </h2>
            <ul className="lp-grid lp-plain">
              {others.map((p) => (
                <li key={p.slug} className="lp-card lp-teaser">
                  <span className="lp-meta">{p.category}</span>
                  <h3>
                    <Link href={`/blog/${p.slug}`} className="lp-stretch">
                      {p.title}
                    </Link>
                  </h3>
                  <p>{p.description}</p>
                </li>
              ))}
            </ul>
          </div>
        </section>
      )}
    </SiteShell>
  );
}
