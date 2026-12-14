import { describe, expect, it } from "vitest";
import { acceptAttribute, uploadProblem, type UploadRules } from "./upload-rules";

const rules: UploadRules = {
  photoContentTypes: ["image/jpeg", "image/png"],
  videoContentTypes: ["video/mp4"],
  maxBytes: 10 * 1024 * 1024,
  captionMaxLength: 500,
};

describe("yükleme kuralları", () => {
  it("izin verilen türü ve boyutu kabul eder", () => {
    expect(uploadProblem({ type: "image/jpeg", size: 1024 }, rules)).toBeNull();
    expect(uploadProblem({ type: "video/mp4", size: rules.maxBytes }, rules)).toBeNull();
  });
  it("bilinmeyen türü ve büyük dosyayı reddeder", () => {
    expect(uploadProblem({ type: "application/pdf", size: 10 }, rules)).toMatch(/türü/);
    expect(uploadProblem({ type: "image/png", size: rules.maxBytes + 1 }, rules)).toMatch(/10 MB/);
  });
  it("seçiciye sunucunun listesini verir", () => {
    expect(acceptAttribute(rules)).toBe("image/jpeg,image/png,video/mp4");
  });
});
