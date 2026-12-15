import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { THEME_ATTRIBUTE, THEME_STORAGE_KEY } from "@/lib/landing-theme";
import { ThemeControl } from "./theme-control";

beforeEach(() => {
  localStorage.clear();
  window.matchMedia = vi.fn(() => ({ matches: false, addEventListener: vi.fn(), removeEventListener: vi.fn() })) as unknown as typeof window.matchMedia;
});

describe("ThemeControl", () => {
  it("Sistem / Açık / Koyu tek seçimli grup; ilk ziyarette Sistem seçili", () => {
    render(<ThemeControl />);
    expect(screen.getByRole("radiogroup", { name: "Tema" })).toBeInTheDocument();
    expect(screen.getAllByRole("radio").map((r) => r.textContent)).toEqual(["Sistem", "Açık", "Koyu"]);
    expect(screen.getByRole("radio", { name: "Sistem" })).toHaveAttribute("aria-checked", "true");
  });

  it("tıklama seçimi saklar ve uygular; iki kopya eşit kalır", async () => {
    render(
      <>
        <ThemeControl />
        <ThemeControl />
      </>,
    );
    await userEvent.click(screen.getAllByRole("radio", { name: "Koyu" })[0]);
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe("dark");
    expect(document.documentElement.getAttribute(THEME_ATTRIBUTE)).toBe("dark");
    for (const r of screen.getAllByRole("radio", { name: "Koyu" })) expect(r).toHaveAttribute("aria-checked", "true");
  });

  it("oklarla seçenek değişir, odak seçilene gider", async () => {
    render(<ThemeControl />);
    await userEvent.tab();
    expect(screen.getByRole("radio", { name: "Sistem" })).toHaveFocus();
    await userEvent.keyboard("{ArrowRight}");
    expect(screen.getByRole("radio", { name: "Açık" })).toHaveAttribute("aria-checked", "true");
    expect(screen.getByRole("radio", { name: "Açık" })).toHaveFocus();
    await userEvent.keyboard("{ArrowLeft}{ArrowLeft}");
    expect(screen.getByRole("radio", { name: "Koyu" })).toHaveAttribute("aria-checked", "true");
  });
});
