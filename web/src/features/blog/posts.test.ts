import { describe, expect, it } from "vitest";
import { findPost, formatPostDate, posts, sortedPosts } from "./posts";

describe("blog yazıları", () => {
  it("en az üç yazı var, adları benzersiz ve adrese uygun", () => {
    expect(posts.length).toBeGreaterThanOrEqual(3);
    const slugs = posts.map((p) => p.slug);
    expect(new Set(slugs).size).toBe(slugs.length);
    for (const slug of slugs) expect(slug).toMatch(/^[a-z0-9]+(-[a-z0-9]+)*$/);
  });

  it("her yazının başlığı, kısa açıklaması, geçerli tarihi ve gövdesi var", () => {
    for (const p of posts) {
      expect(p.title.trim(), p.slug).not.toBe("");
      expect(p.description.length, p.slug).toBeGreaterThan(40);
      expect(p.description.length, p.slug).toBeLessThanOrEqual(170);
      expect(p.date, p.slug).toMatch(/^\d{4}-\d{2}-\d{2}$/);
      expect(Number.isNaN(Date.parse(p.date)), p.slug).toBe(false);
      expect(p.readingMinutes, p.slug).toBeGreaterThan(0);
      expect(p.body.length, p.slug).toBeGreaterThan(2);
      expect(p.body[0].type, `${p.slug}: giriş paragrafla başlar`).toBe("p");
    }
  });

  it("liste yeniden eskiye sıralıdır", () => {
    const dates = sortedPosts().map((p) => p.date);
    expect(dates).toEqual([...dates].sort().reverse());
  });

  it("adla yazı bulunur, olmayan ad boş döner", () => {
    expect(findPost(posts[0].slug)).toBe(posts[0]);
    expect(findPost("olmayan-yazi")).toBeUndefined();
  });

  it("tarih Türkçe yazılır", () => {
    expect(formatPostDate("2026-12-01")).toBe("1 Aralık 2026");
  });
});
