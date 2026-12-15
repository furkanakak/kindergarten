import type { Metadata } from "next";
import { notFound } from "next/navigation";
import { BlogPostPage } from "@/features/blog/blog-pages";
import { findPost, posts } from "@/features/blog/posts";
import { pageMetadata } from "@/lib/seo";

/** Yazılar depoda durduğu için hepsi derlemede üretilir. */
export function generateStaticParams() {
  return posts.map((p) => ({ slug: p.slug }));
}

export async function generateMetadata({ params }: PageProps<"/blog/[slug]">): Promise<Metadata> {
  const post = findPost((await params).slug);
  if (!post) return { title: "Yazı bulunamadı" };
  return pageMetadata({ path: `/blog/${post.slug}`, title: post.title, description: post.description, type: "article", publishedTime: post.date });
}

export default async function Page({ params }: PageProps<"/blog/[slug]">) {
  const post = findPost((await params).slug);
  if (!post) notFound();
  return <BlogPostPage post={post} />;
}
