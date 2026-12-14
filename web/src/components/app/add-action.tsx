"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";

/**
 * Bir ekranda hiçbir zaman iki "+" olmaz: kendi ekleme düğmesi olan ekran bunu [useOwnAddAction] ile bildirir, kabuk
 * da o ekran açıkken alt menünün hızlı işlem düğmesini (+) ve raydaki "Hızlı işlem"i gizler.
 */
interface AddActionRegistry {
  claimed: boolean;
  claim: () => () => void;
}

const AddActionContext = createContext<AddActionRegistry | null>(null);

export function AddActionProvider({ children }: { children: ReactNode }) {
  const [count, setCount] = useState(0);
  const claim = useCallback(() => {
    setCount((c) => c + 1);
    return () => setCount((c) => Math.max(0, c - 1));
  }, []);
  const value = useMemo(() => ({ claimed: count > 0, claim }), [count, claim]);
  return <AddActionContext.Provider value={value}>{children}</AddActionContext.Provider>;
}

/** Kabuğun hızlı işlem düğmesini göstermesi gerekmiyor mu (ekran kendi ekleme düğmesini gösteriyor). */
export function useAddActionClaimed(): boolean {
  return useContext(AddActionContext)?.claimed ?? false;
}

/** Bu ekranın kendi ekleme düğmesi var ([active] iken): kabuk hızlı işlem düğmesini gizler. Kabuk dışında etkisizdir. */
export function useOwnAddAction(active = true) {
  const claim = useContext(AddActionContext)?.claim;
  useEffect(() => {
    if (!active || !claim) return;
    return claim();
  }, [active, claim]);
}
