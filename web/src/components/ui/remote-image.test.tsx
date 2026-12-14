import { fireEvent, render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { Avatar, RemoteImage } from "./remote-image";

describe("RemoteImage", () => {
  it("görseli tembel yükler", () => {
    render(<RemoteImage src="https://cdn/x.jpg" alt="Gezi" />);
    const img = screen.getByRole("img", { name: "Gezi" });
    expect(img).toHaveAttribute("src", "https://cdn/x.jpg");
    expect(img).toHaveAttribute("loading", "lazy");
  });

  it("süresi dolmuş linkte kırık resim yerine yer tutucu gösterir", () => {
    render(<RemoteImage src="https://cdn/eski.jpg" alt="Gezi" />);
    fireEvent.error(screen.getByRole("img", { name: "Gezi" }));
    const placeholder = screen.getByRole("img", { name: "Gezi" });
    expect(placeholder.tagName).toBe("SPAN");
    expect(placeholder).toHaveTextContent("Görsel açılamadı");
  });
});

describe("Avatar", () => {
  it("fotoğraf yoksa Türkçe büyük harfle baş harfleri gösterir", () => {
    const { container } = render(<Avatar name="ilker şahin yıldız" />);
    expect(container).toHaveTextContent("İŞ");
  });

  it("fotoğraf varsa adı alt metin olarak kullanır", () => {
    render(<Avatar name="Defne Çelik" photoUrl="https://cdn/p.jpg" />);
    expect(screen.getByRole("img", { name: "Defne Çelik" })).toHaveAttribute("src", "https://cdn/p.jpg");
  });
});
