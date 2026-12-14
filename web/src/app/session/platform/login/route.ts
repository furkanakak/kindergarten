import { authenticateVia } from "@/server/auth-handler";

/** Platform Yönetimi girişi: token ayrı bir çereze yazılır (kurum oturumuyla karışmaz). */
export const POST = authenticateVia("/api/platform/auth/login");
