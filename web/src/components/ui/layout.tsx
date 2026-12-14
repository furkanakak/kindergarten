"use client";

import { useEffect, useRef, type CSSProperties, type ReactNode } from "react";
import { Icon, moduleColor, type IconName } from "./icon";

/** Prototipteki bulut (revise.js › CLD). */
const CLOUD = "M0 22a12 12 0 0 1 9-11.6A16 16 0 0 1 39 7a12 12 0 0 1 13 15z";

/** Büyük başlığın bulutları (RDECO); kaydırınca açılırlar. */
function HeaderClouds() {
  return (
    <svg viewBox="0 0 390 230" preserveAspectRatio="xMaxYMin slice" aria-hidden="true">
      <g className="cl-a"><path transform="translate(236 34) scale(1.9)" d={CLOUD} style={{ fill: "var(--cloud)" }} /></g>
      <g className="cl-b"><path transform="translate(24 128) scale(1.15)" d={CLOUD} style={{ fill: "var(--cloud)", opacity: 0.7 }} /></g>
      <g className="cl-c"><path transform="translate(300 146) scale(1)" d={CLOUD} style={{ fill: "var(--cloud)", opacity: 0.85 }} /></g>
      <g className="cl-d"><path transform="translate(150 6) scale(.7)" d={CLOUD} style={{ fill: "var(--cloud)", opacity: 0.55 }} /></g>
    </svg>
  );
}

/** Küçük başlık çubuğunun bulutları (RTB); çubuk inerken yerlerine kayarlar. */
function BarClouds() {
  return (
    <svg viewBox="0 0 390 100" preserveAspectRatio="xMidYMax slice" aria-hidden="true">
      <g className="tbc-l"><path transform="translate(-14 44) scale(1.25)" d={CLOUD} style={{ fill: "var(--cloud)", opacity: 0.9 }} /></g>
      <g className="tbc-r"><path transform="translate(300 30) scale(1.6)" d={CLOUD} style={{ fill: "var(--cloud)", opacity: 0.95 }} /></g>
      <g className="tbc-m"><path transform="translate(196 58) scale(.7)" d={CLOUD} style={{ fill: "var(--cloud)", opacity: 0.6 }} /></g>
    </svg>
  );
}

/**
 * Şeker Bulut sayfa başlığı (`.hd` + `.tb`): marka renginin açık tonunda, alt köşeleri 40 yuvarlak, bulutlu büyük başlık.
 * Sayfa kaydıkça bulutlar açılır, başlık küçülüp hafifçe döner; 78 pikselden sonra üstten bulutlu küçük çubuk iner.
 * `color` başlığın modül rengidir (ör. yoklama yeşil); verilmezse kurum rengi.
 */
export function PageHeader({
  title,
  description,
  actions,
  extra,
  color,
}: {
  title: string;
  /** Başlığın üstündeki küçük satır (`.hd-sub`). */
  description?: ReactNode;
  /** Sağ üstteki düğmeler; küçük çubukta da görünür. */
  actions?: ReactNode;
  /** Başlığın altındaki içerik (`.hd-x`): seçiciler, sekmeler. */
  extra?: ReactNode;
  color?: string;
}) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    let mini = false;
    const update = () => {
      const off = Math.max(0, window.scrollY);
      el.style.setProperty("--p", String(Math.min(1, off / 90)));
      if (!mini && off > 78) mini = true;
      else if (mini && off < 54) mini = false;
      el.classList.toggle("mini", mini);
    };
    update();
    window.addEventListener("scroll", update, { passive: true });
    return () => window.removeEventListener("scroll", update);
  }, []);
  return (
    <div ref={ref} className="sb-head" style={color ? ({ "--hc": color } as CSSProperties) : undefined}>
      <div className="tb">
        <div className="tb-deco" aria-hidden="true">
          <BarClouds />
        </div>
        <div className="tb-t" aria-hidden="true">
          {title}
        </div>
        {actions && <div className="sb-acts">{actions}</div>}
      </div>
      <header className="hd">
        <div className="hd-deco">
          <HeaderClouds />
        </div>
        <div className="hd-in">
          {description && <div className="hd-sub">{description}</div>}
          <h1 className="hd-t">{title}</h1>
          {extra && <div className="hd-x">{extra}</div>}
        </div>
      </header>
    </div>
  );
}

/** Başlık çubuğundaki yuvarlatılmış kare düğme (`.tb-b`), isteğe bağlı kırmızı nokta. */
export function BarButton({ icon, label, onClick, dot }: { icon: IconName; label: string; onClick?: () => void; dot?: boolean }) {
  return (
    <button type="button" className="tb-b" aria-label={label} title={label} onClick={onClick}>
      <Icon name={icon} />
      {dot && <span className="dotn" />}
    </button>
  );
}

/** Şeker Bulut kartı (`.card`): beyaz, 26 köşe, yumuşak pembe gölge. `tint` açık marka zemini. */
export function Card({
  title,
  actions,
  children,
  className = "",
  tint,
}: {
  title?: ReactNode;
  actions?: ReactNode;
  children: ReactNode;
  className?: string;
  tint?: boolean;
}) {
  return (
    <section className={`card${tint ? " tint" : ""} ${className}`}>
      {(title || actions) && (
        <div className="row between">
          {title && <h2 className="sb-card-t">{title}</h2>}
          {actions}
        </div>
      )}
      {children}
    </section>
  );
}

/** Başlıklı bölüm (`.sec`): 20'lik başlık ve sağda isteğe bağlı bağlantı. */
export function Section({ title, action, children }: { title: ReactNode; action?: ReactNode; children: ReactNode }) {
  return (
    <section className="sec">
      <div className="sec-h">
        <h2>{title}</h2>
        {action}
      </div>
      {children}
    </section>
  );
}

/** Liste satırı (`.tile`): renkli ikon kutusu, kalın başlık, gri alt satır, sağda ek. */
export function Tile({
  icon,
  title,
  sub,
  end,
  color,
  onClick,
}: {
  icon?: IconName;
  title: ReactNode;
  sub?: ReactNode;
  end?: ReactNode;
  color?: string;
  onClick?: () => void;
}) {
  const style = icon ? ({ "--cx": color ?? moduleColor(icon) } as CSSProperties) : undefined;
  const body = (
    <>
      {icon && (
        <span className="tile-ic">
          <Icon name={icon} color={color} />
        </span>
      )}
      <span className="tile-tx">
        <b>{title}</b>
        {sub && <small>{sub}</small>}
      </span>
      {end && <span className="tile-end">{end}</span>}
    </>
  );
  if (onClick)
    return (
      <button type="button" className="tile" style={style} onClick={onClick}>
        {body}
      </button>
    );
  return (
    <div className="tile" style={style}>
      {body}
    </div>
  );
}

/** Sayı kutusu (`.stat`). */
export function Stat({ value, label, color }: { value: ReactNode; label: ReactNode; color?: string }) {
  return (
    <div className="stat" style={color ? ({ "--cx": color } as CSSProperties) : undefined}>
      <b>{value}</b>
      <span>{label}</span>
    </div>
  );
}

type Tone = "neutral" | "success" | "warning" | "danger" | "brand";

const tones: Record<Tone, string> = {
  neutral: "",
  success: "ok",
  warning: "warn",
  danger: "bad",
  brand: "info",
};

/** Hap rozet (`.badge`): ok yeşil, warn sarı, bad kırmızı, info marka. */
export function Badge({ tone = "neutral", children }: { tone?: Tone; children: ReactNode }) {
  return <span className={`badge ${tones[tone]}`.trim()}>{children}</span>;
}

/** Tanım listesi satırı (`.kv`): "Kahvaltı · Hepsini yedi" */
export function Detail({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="sb-kv">
      <dt>{label}</dt>
      <dd>{children}</dd>
    </div>
  );
}
