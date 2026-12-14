"use client";

import { createContext, useContext, type ReactNode } from "react";
import type { MeResponse } from "@/api/schema";
import { viewerOf, type Viewer } from "@/lib/access";
import { todayIn } from "@/lib/format";

/** Oturumdaki kullanıcının her ekranda gereken bilgileri. AppShell `GET /api/me` ile doldurur. */
export interface Session {
  me: MeResponse;
  viewer: Viewer;
  /** Kurumun saat dilimi; günler ve saatler buna göre gösterilir. */
  timeZone: string;
  /** Kurum saat dilimine göre bugün, YYYY-MM-DD. */
  today: string;
}

const SessionContext = createContext<Session | null>(null);

export function SessionProvider({ me, children }: { me: MeResponse; children: ReactNode }) {
  const timeZone = me.organization.timezone;
  const value: Session = { me, viewer: viewerOf(me), timeZone, today: todayIn(timeZone) };
  return <SessionContext.Provider value={value}>{children}</SessionContext.Provider>;
}

export function useSession(): Session {
  const session = useContext(SessionContext);
  if (!session) throw new Error("useSession yalnızca AppShell içinde kullanılabilir");
  return session;
}
