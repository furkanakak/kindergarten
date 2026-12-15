import { act, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { THEME_ATTRIBUTE, THEME_STORAGE_KEY } from "@/lib/landing-theme";
import { ThemeControl } from "@/features/landing/theme-control";
import { PlatformRoot } from "./platform-root";

/** Sistem temasını taklit eder; `change` dinleyicileri elle tetiklenir. */
let system: { set(dark: boolean): void };
beforeEach(() => {
  localStorage.clear();
  document.documentElement.removeAttribute(THEME_ATTRIBUTE);
  const listeners = new Set<() => void>();
  const mql = {
    matches: false,
    addEventListener: (_: string, fn: () => void) => listeners.add(fn),
    removeEventListener: (_: string, fn: () => void) => listeners.delete(fn),
  };
  window.matchMedia = vi.fn(() => mql) as unknown as typeof window.matchMedia;
  system = {
    set(dark) {
      mql.matches = dark;
      listeners.forEach((fn) => fn());
    },
  };
});

const root = () => document.getElementById("sb-app")!;

describe("PlatformRoot", () => {
  it("açık temada yalnızca panel sınıfı; koyu seçilince `dark` sınıfı eklenir ve öznitelik yazılır", async () => {
    render(
      <PlatformRoot>
        <ThemeControl base="sb-theme" />
      </PlatformRoot>,
    );
    expect(root()).toHaveClass("t-a", "pf");
    expect(root()).not.toHaveClass("dark");

    await userEvent.click(screen.getByRole("radio", { name: "Koyu" }));
    expect(root()).toHaveClass("pf", "dark");
    expect(document.documentElement.getAttribute(THEME_ATTRIBUTE)).toBe("dark");
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe("dark");

    await userEvent.click(screen.getByRole("radio", { name: "Açık" }));
    expect(root()).not.toHaveClass("dark");
  });

  it("kayıtlı seçim (tanıtım sitesinde yapılmış olsa da) panelde de geçerli", () => {
    localStorage.setItem(THEME_STORAGE_KEY, "dark");
    render(<PlatformRoot>içerik</PlatformRoot>);
    expect(root()).toHaveClass("dark");
  });

  it("Sistem seçiliyken sistem teması değişince panel de değişir", () => {
    render(<PlatformRoot>içerik</PlatformRoot>);
    expect(root()).not.toHaveClass("dark");
    act(() => system.set(true));
    expect(root()).toHaveClass("dark");
    act(() => system.set(false));
    expect(root()).not.toHaveClass("dark");
  });
});

describe("panel tema seçicisi", () => {
  it("Sistem / Açık / Koyu üç seçenek; seçili olan aria-checked taşır", async () => {
    render(<ThemeControl base="sb-theme" />);
    const group = screen.getByRole("radiogroup", { name: "Tema" });
    expect(group).toHaveClass("sb-theme");
    expect(screen.getAllByRole("radio").map((r) => r.textContent)).toEqual(["Sistem", "Açık", "Koyu"]);
    expect(screen.getByRole("radio", { name: "Sistem" })).toHaveAttribute("aria-checked", "true");
    await userEvent.click(screen.getByRole("radio", { name: "Koyu" }));
    expect(screen.getByRole("radio", { name: "Koyu" })).toHaveAttribute("aria-checked", "true");
    expect(screen.getByRole("radio", { name: "Sistem" })).toHaveAttribute("aria-checked", "false");
  });
});
