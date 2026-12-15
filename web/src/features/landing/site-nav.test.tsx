import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { SiteNav } from "./site-nav";

let pathname = "/";
vi.mock("next/navigation", () => ({ usePathname: () => pathname }));
vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: { href: string; children: React.ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

describe("SiteNav", () => {
  beforeEach(() => {
    pathname = "/";
  });

  it("menü öğeleri ayrı sayfalara bağlanır", () => {
    render(<SiteNav />);
    const nav = screen.getByRole("navigation", { name: "Ana menü" });
    const links = within(nav).getAllByRole("link");
    expect(links.map((a) => [a.textContent, a.getAttribute("href")])).toEqual([
      ["Özellikler", "/ozellikler"],
      ["Ekranlar", "/ekranlar"],
      ["Blog", "/blog"],
      ["SSS", "/sss"],
      ["İletişim", "/iletisim"],
    ]);
    expect(screen.getByRole("link", { name: "İndir" })).toHaveAttribute("href", "/#indir");
  });

  it("bulunulan sayfayı işaretler (blog yazısında Blog)", () => {
    pathname = "/blog/kreste-teslim-guvenligi";
    render(<SiteNav />);
    const nav = screen.getByRole("navigation", { name: "Ana menü" });
    expect(within(nav).getByRole("link", { name: "Blog" })).toHaveAttribute("aria-current", "page");
    expect(within(nav).getByRole("link", { name: "SSS" })).not.toHaveAttribute("aria-current");
  });

  it("dar ekran menüsü düğmeyle açılır, Escape ile kapanır", async () => {
    render(<SiteNav />);
    const button = screen.getByRole("button", { name: "Menü" });
    expect(button).toHaveAttribute("aria-expanded", "false");
    expect(screen.queryByRole("navigation", { name: "Ana menü (mobil)" })).toBeNull();

    await userEvent.click(button);
    expect(screen.getByRole("button", { name: "Kapat" })).toHaveAttribute("aria-expanded", "true");
    const mobile = screen.getByRole("navigation", { name: "Ana menü (mobil)" });
    expect(within(mobile).getAllByRole("link")).toHaveLength(5);

    await userEvent.keyboard("{Escape}");
    expect(screen.getByRole("button", { name: "Menü" })).toHaveAttribute("aria-expanded", "false");
  });
});
