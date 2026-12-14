import type { FeeStatus } from "@/api/schema";

export const feeTone: Record<FeeStatus, "success" | "warning" | "danger"> = { PAID: "success", UNPAID: "warning", OVERDUE: "danger" };
