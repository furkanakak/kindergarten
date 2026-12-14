import { screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api/client";
import { renderWithQuery } from "@/test/render";
import { LoginForm } from "./login-form";

const replace = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ replace, push: vi.fn() }) }));

const session = vi.hoisted(() => ({ login: vi.fn(), platformLogin: vi.fn() }));
vi.mock("@/lib/api/session", () => session);

async function fillAndSubmit(email: string, password: string) {
  await userEvent.type(screen.getByLabelText("E-posta"), email);
  await userEvent.type(screen.getByLabelText("Şifre"), password);
  await userEvent.click(screen.getByRole("button", { name: "Giriş yap" }));
}

describe("LoginForm", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.history.replaceState(null, "", "/giris");
  });

  it("kurum girişinde e-postayı kırpar, oturumu açar ve ana sayfaya döner", async () => {
    session.login.mockResolvedValue(undefined);
    renderWithQuery(<LoginForm />);

    await fillAndSubmit("  veli@papatya.test ", "sifre1234");

    await waitFor(() => expect(replace).toHaveBeenCalledWith("/"));
    expect(session.login).toHaveBeenCalledWith({ email: "veli@papatya.test", password: "sifre1234" });
    expect(session.platformLogin).not.toHaveBeenCalled();
    expect(screen.getByText(/davet bağlantısıyla/)).toBeInTheDocument();
  });

  it("güvenli dönüş adresine gider", async () => {
    session.login.mockResolvedValue(undefined);
    window.history.replaceState(null, "", "/giris?donus=%2Faidat");
    renderWithQuery(<LoginForm />);

    await fillAndSubmit("veli@papatya.test", "x");

    await waitFor(() => expect(replace).toHaveBeenCalledWith("/aidat"));
  });

  it("dış siteye dönüşü reddeder", async () => {
    session.login.mockResolvedValue(undefined);
    window.history.replaceState(null, "", "/giris?donus=https%3A%2F%2Fkotu.example");
    renderWithQuery(<LoginForm />);

    await fillAndSubmit("veli@papatya.test", "x");

    await waitFor(() => expect(replace).toHaveBeenCalledWith("/"));
  });

  it("hatalı şifrede sunucu mesajını gösterir ve yönlendirmez", async () => {
    session.login.mockRejectedValue(new ApiError(401, "invalid_credentials", "E-posta ya da şifre hatalı"));
    renderWithQuery(<LoginForm />);

    await fillAndSubmit("veli@papatya.test", "yanlis");

    expect(await screen.findByRole("alert")).toHaveTextContent("E-posta ya da şifre hatalı");
    expect(replace).not.toHaveBeenCalled();
    expect(screen.getByRole("button", { name: "Giriş yap" })).toBeEnabled();
  });

  it("platform girişi ayrı oturumu kullanır ve veli notunu göstermez", async () => {
    session.platformLogin.mockResolvedValue(undefined);
    renderWithQuery(<LoginForm realm="platform" />);
    expect(screen.queryByText(/davet bağlantısıyla/)).not.toBeInTheDocument();

    await fillAndSubmit("destek@kres.app", "sifre1234");

    await waitFor(() => expect(replace).toHaveBeenCalledWith("/platform"));
    expect(session.login).not.toHaveBeenCalled();
  });

  it("istek sürerken düğme meşguldür", async () => {
    session.login.mockReturnValue(new Promise(() => {}));
    renderWithQuery(<LoginForm />);

    await fillAndSubmit("veli@papatya.test", "x");

    await waitFor(() => expect(screen.getByRole("button", { name: "Giriş yap" })).toBeDisabled());
    expect(screen.getByRole("button", { name: "Giriş yap" })).toHaveAttribute("aria-busy", "true");
  });
});
