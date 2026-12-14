import { describe, expect, it } from "vitest";
import type { LegalDocumentDto } from "@/api/schema";
import { allRequiredDecided } from "./consent-rules";

const doc = (kind: LegalDocumentDto["kind"], accepted?: boolean): LegalDocumentDto => ({
  id: kind,
  kind,
  purpose: "GENERAL",
  version: 1,
  title: "",
  body: "",
  publishedAt: "2026-01-01T00:00:00Z",
  myDecision: accepted === undefined ? null : { accepted, decidedAt: "2026-01-01T00:00:00Z" },
});

describe("KVKK kapısı", () => {
  it("aydınlatma metni onaylanmadan açılmaz", () => {
    expect(allRequiredDecided([doc("PRIVACY_NOTICE")])).toBe(false);
    expect(allRequiredDecided([doc("PRIVACY_NOTICE", true)])).toBe(true);
  });

  it("açık rızayı reddetmek de bir karardır", () => {
    expect(allRequiredDecided([doc("PRIVACY_NOTICE", true), doc("EXPLICIT_CONSENT", false)])).toBe(true);
    expect(allRequiredDecided([doc("PRIVACY_NOTICE", true), doc("EXPLICIT_CONSENT")])).toBe(false);
  });
});
