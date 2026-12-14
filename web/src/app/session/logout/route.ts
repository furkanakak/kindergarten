import { signOutVia } from "@/server/auth-handler";

/** Kurum oturumundan çıkış: token Ktor'da iptal edilir, çerez silinir. */
export const POST = signOutVia("organization");
