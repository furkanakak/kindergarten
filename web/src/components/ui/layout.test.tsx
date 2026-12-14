import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { Badge, Card, Detail, PageHeader } from "./layout";

describe("sayfa düzeni bileşenleri", () => {
  it("PageHeader başlığı h1 olarak, açıklama ve eylemleri gösterir", () => {
    render(<PageHeader title="Yoklama" description="Bugünün yoklaması" actions={<button>Kaydet</button>} />);
    expect(screen.getByRole("heading", { level: 1, name: "Yoklama" })).toBeInTheDocument();
    expect(screen.getByText("Bugünün yoklaması")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Kaydet" })).toBeInTheDocument();
  });

  it("Card başlık verilince h2 çizer, verilmezse başlık satırı yoktur", () => {
    const { rerender } = render(<Card title="Sağlık">İçerik</Card>);
    expect(screen.getByRole("heading", { level: 2, name: "Sağlık" })).toBeInTheDocument();
    rerender(<Card>Yalnız içerik</Card>);
    expect(screen.queryByRole("heading")).not.toBeInTheDocument();
    expect(screen.getByText("Yalnız içerik")).toBeInTheDocument();
  });

  it("Card başlıksız da eylem gösterebilir", () => {
    render(<Card actions={<button>Düzenle</button>}>x</Card>);
    expect(screen.getByRole("button", { name: "Düzenle" })).toBeInTheDocument();
  });

  it.each([
    ["success", "ok"],
    ["warning", "warn"],
    ["danger", "bad"],
    ["brand", "info"],
  ] as const)("Badge %s tonu prototipin rozet sınıfını alır", (tone, cls) => {
    render(<Badge tone={tone}>Etiket</Badge>);
    expect(screen.getByText("Etiket")).toHaveClass(cls);
  });

  it("Badge varsayılan tonu nötrdür", () => {
    render(<Badge>Taslak</Badge>);
    expect(screen.getByText("Taslak")).toHaveClass("badge");
    expect(screen.getByText("Taslak")).not.toHaveClass("ok", "warn", "bad", "info");
  });

  it("Detail etiket ve değeri tanım listesi olarak verir", () => {
    render(
      <dl>
        <Detail label="Kahvaltı">Hepsini yedi</Detail>
      </dl>,
    );
    expect(screen.getByRole("term")).toHaveTextContent("Kahvaltı");
    expect(screen.getByRole("definition")).toHaveTextContent("Hepsini yedi");
  });
});
