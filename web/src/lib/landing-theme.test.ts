// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  THEME_ATTRIBUTE,
  THEME_STORAGE_KEY,
  parseChoice,
  readChoice,
  readResolved,
  resolveTheme,
  setChoice,
  subscribeResolved,
  themeScript,
} from "./landing-theme";

/** Sistem temasını taklit eder; `change` dinleyicileri elle tetiklenir. */
function fakeSystem(dark: boolean) {
  const listeners: (() => void)[] = [];
  const mql = {
    matches: dark,
    addEventListener: (_: string, fn: () => void) => listeners.push(fn),
    removeEventListener: (_: string, fn: () => void) => listeners.splice(listeners.indexOf(fn), 1),
  };
  vi.stubGlobal("matchMedia", vi.fn(() => mql));
  window.matchMedia = globalThis.matchMedia;
  return {
    set(next: boolean) {
      mql.matches = next;
      listeners.forEach((fn) => fn());
    },
  };
}

const runScript = () => new Function(themeScript)();
const current = () => document.documentElement.getAttribute(THEME_ATTRIBUTE);

beforeEach(() => {
  localStorage.clear();
  document.documentElement.removeAttribute(THEME_ATTRIBUTE);
});
afterEach(() => vi.unstubAllGlobals());

describe("tema seçimi", () => {
  it("saklanan değer okunur; tanınmayan değer Sistem sayılır", () => {
    expect(parseChoice("light")).toBe("light");
    expect(parseChoice("dark")).toBe("dark");
    expect(parseChoice(null)).toBe("system");
    expect(parseChoice("mor")).toBe("system");
  });

  it("Sistem seçiliyse sistem teması, değilse seçim geçerli", () => {
    expect(resolveTheme("system", true)).toBe("dark");
    expect(resolveTheme("system", false)).toBe("light");
    expect(resolveTheme("light", true)).toBe("light");
    expect(resolveTheme("dark", false)).toBe("dark");
  });

  it("seçim saklanır, Sistem seçilince silinir ve sayfaya uygulanır", () => {
    fakeSystem(false);
    setChoice("dark");
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBe("dark");
    expect(readChoice()).toBe("dark");
    expect(current()).toBe("dark");
    setChoice("system");
    expect(localStorage.getItem(THEME_STORAGE_KEY)).toBeNull();
    expect(current()).toBe("light");
  });
});

describe("geçerli tema (Platform Yönetimi paneli)", () => {
  it("seçim ve sistem temasından hesaplanır", () => {
    const system = fakeSystem(false);
    expect(readResolved()).toBe("light");
    system.set(true);
    expect(readResolved()).toBe("dark");
    setChoice("light");
    expect(readResolved()).toBe("light");
  });

  it("seçim ve sistem teması değişince haber verir; abonelik bırakılınca vermez", () => {
    const system = fakeSystem(false);
    const onChange = vi.fn();
    const unsubscribe = subscribeResolved(onChange);
    setChoice("dark");
    system.set(true);
    expect(onChange).toHaveBeenCalledTimes(2);
    unsubscribe();
    setChoice("light");
    system.set(false);
    expect(onChange).toHaveBeenCalledTimes(2);
  });
});

describe("<head> tema betiği", () => {
  it("ilk ziyarette sistem temasını izler", () => {
    fakeSystem(true);
    runScript();
    expect(current()).toBe("dark");
  });

  it("saklanan seçimi sistem temasına üstün tutar", () => {
    fakeSystem(true);
    localStorage.setItem(THEME_STORAGE_KEY, "light");
    runScript();
    expect(current()).toBe("light");
  });

  it("Sistem seçiliyken sistem teması değişince sayfa da değişir; seçim varsa değişmez", () => {
    const system = fakeSystem(false);
    runScript();
    expect(current()).toBe("light");
    system.set(true);
    expect(current()).toBe("dark");
    localStorage.setItem(THEME_STORAGE_KEY, "light");
    document.documentElement.setAttribute(THEME_ATTRIBUTE, "light");
    system.set(false);
    system.set(true);
    expect(current()).toBe("light");
  });

  it("depolama ya da matchMedia yoksa hata vermez, açık temada kalır", () => {
    vi.stubGlobal("matchMedia", undefined);
    window.matchMedia = undefined as unknown as typeof window.matchMedia;
    expect(runScript).not.toThrow();
    expect(current()).toBe("light");
  });
});
