import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterEach } from "vitest";

// Her testten sonra çizilen ağaç kaldırılır (vitest'te genel `afterEach` açık değil, otomatik temizlik çalışmaz).
afterEach(() => cleanup());
