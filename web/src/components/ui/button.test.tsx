import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { Button } from "./button";

describe("Button", () => {
  it("varsayılan olarak type=button: formun içinde yanlışlıkla gönderim yapmaz", async () => {
    const onSubmit = vi.fn((e: Event) => e.preventDefault());
    render(
      <form onSubmit={(e) => onSubmit(e.nativeEvent)}>
        <Button>Vazgeç</Button>
      </form>,
    );
    const button = screen.getByRole("button", { name: "Vazgeç" });
    expect(button).toHaveAttribute("type", "button");
    await userEvent.click(button);
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it("type=submit verilince formu gönderir", async () => {
    const onSubmit = vi.fn((e: Event) => e.preventDefault());
    render(
      <form onSubmit={(e) => onSubmit(e.nativeEvent)}>
        <Button type="submit">Kaydet</Button>
      </form>,
    );
    await userEvent.click(screen.getByRole("button", { name: "Kaydet" }));
    expect(onSubmit).toHaveBeenCalledTimes(1);
  });

  it("busy iken kapalıdır, aria-busy taşır ve tıklama gitmez", async () => {
    const onClick = vi.fn();
    render(
      <Button busy onClick={onClick}>
        Kaydet
      </Button>,
    );
    const button = screen.getByRole("button", { name: "Kaydet" });
    expect(button).toBeDisabled();
    expect(button).toHaveAttribute("aria-busy", "true");
    await userEvent.click(button);
    expect(onClick).not.toHaveBeenCalled();
  });

  it("disabled iken kapalıdır ama meşgul görünmez", () => {
    render(<Button disabled>Gönder</Button>);
    const button = screen.getByRole("button", { name: "Gönder" });
    expect(button).toBeDisabled();
    expect(button).not.toHaveAttribute("aria-busy");
  });

  it("açıkken tıklamayı iletir ve ek özellikleri geçirir", async () => {
    const onClick = vi.fn();
    render(
      <Button onClick={onClick} aria-label="Sil" variant="danger" size="sm" className="ek">
        ×
      </Button>,
    );
    const button = screen.getByRole("button", { name: "Sil" });
    await userEvent.click(button);
    expect(onClick).toHaveBeenCalledTimes(1);
    expect(button).toHaveClass("ek");
  });
});
