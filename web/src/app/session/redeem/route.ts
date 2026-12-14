import { authenticateVia } from "@/server/auth-handler";

export const POST = authenticateVia("/api/auth/invites/redeem");
