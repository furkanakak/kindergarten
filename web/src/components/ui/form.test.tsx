import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { Checkbox, Field, Input, Select, Textarea } from "./form";

describe("form alanları", () => {
  it("Field etiketi alana bağlar ve ipucunu gösterir", async () => {
    const onChange = vi.fn();
    render(<Field label="E-posta" hint="Giriş için kullanılır">{(id) => <Input id={id} onChange={onChange} />}</Field>);
    const input = screen.getByLabelText("E-posta");
    expect(screen.getByText("Giriş için kullanılır")).toBeInTheDocument();
    await userEvent.type(input, "a@b.c");
    expect(input).toHaveValue("a@b.c");
    expect(onChange).toHaveBeenCalled();
  });

  it("iki Field farklı kimlik alır", () => {
    render(
      <>
        <Field label="Ad">{(id) => <Input id={id} />}</Field>
        <Field label="Soyad">{(id) => <Input id={id} />}</Field>
      </>,
    );
    expect(screen.getByLabelText("Ad").id).not.toBe(screen.getByLabelText("Soyad").id);
  });

  it("Input varsayılan olarak tam genişlik, inline ile içerik kadar", () => {
    render(
      <>
        <Input aria-label="tam" />
        <Input aria-label="dar" inline />
      </>,
    );
    expect(screen.getByLabelText("tam")).toHaveClass("w-full");
    expect(screen.getByLabelText("dar")).toHaveClass("w-auto");
    expect(screen.getByLabelText("dar")).not.toHaveAttribute("inline");
  });

  it("Select seçimi iletir", async () => {
    const onChange = vi.fn();
    render(
      <Select aria-label="Sınıf" defaultValue="g1" onChange={(e) => onChange(e.target.value)}>
        <option value="g1">Papatyalar</option>
        <option value="g2">Laleler</option>
      </Select>,
    );
    await userEvent.selectOptions(screen.getByRole("combobox", { name: "Sınıf" }), "g2");
    expect(onChange).toHaveBeenCalledWith("g2");
  });

  it("Textarea dört satırla açılır, değiştirilebilir", () => {
    render(
      <>
        <Textarea aria-label="Not" />
        <Textarea aria-label="Uzun not" rows={8} />
      </>,
    );
    expect(screen.getByLabelText("Not")).toHaveAttribute("rows", "4");
    expect(screen.getByLabelText("Uzun not")).toHaveAttribute("rows", "8");
  });

  it("Checkbox etiketine tıklayınca işaretlenir", async () => {
    render(<Checkbox label="Fotoğraf izni" defaultChecked={false} />);
    const box = screen.getByRole("checkbox", { name: "Fotoğraf izni" });
    expect(box).not.toBeChecked();
    await userEvent.click(screen.getByText("Fotoğraf izni"));
    expect(box).toBeChecked();
  });
});
