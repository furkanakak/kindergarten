import type { CSSProperties, ReactNode } from "react";
import { Icon, moduleColor, type IconName } from "@/components/ui/icon";

export interface CloudStop {
  key: string;
  /** Saat ("08:42"). */
  time: string;
  icon: IconName;
  title: ReactNode;
  sub?: ReactNode;
}

/**
 * Günün bulut yolu (prototip revise.js › `tlCloud`): 320 genişliğinde bir SVG üzerinde duraklar sırayla 70 ve 250'de,
 * 40'tan başlayıp 60'ar aşağıda; aralarında ±38'lik kübik eğriler. Altta 18 kalınlıkta bulut çizgisi, üstünde akan
 * kesikli yüzey çizgisi; her durak 52'lik yuvarlak, yazısı yolun öbür yanında. `nowIndex` şu anki durağı zıplatır,
 * sonrakiler soluk görünür.
 */
export function CloudPath({ stops, nowIndex }: { stops: CloudStop[]; nowIndex?: number }) {
  const n = stops.length;
  if (n === 0) return null;
  const height = 60 * n + 40;
  const pts = stops.map((_, k) => [k % 2 ? 250 : 70, 40 + k * 60] as const);
  let d = `M${pts[0][0]} ${pts[0][1]}`;
  for (let k = 1; k < n; k++) {
    const [x0, y0] = pts[k - 1];
    const [x1, y1] = pts[k];
    d += ` C ${x0} ${y0 + 38}, ${x1} ${y1 - 38}, ${x1} ${y1}`;
  }
  return (
    <div className="tlc" style={{ height }}>
      <svg className="tlc-p" viewBox={`0 0 320 ${height}`} preserveAspectRatio="none" aria-hidden="true">
        <path d={d} style={{ fill: "none", stroke: "var(--cloud-line)", strokeWidth: 18, strokeLinecap: "round" }} />
        <path className="tlc-dash" d={d} style={{ fill: "none", stroke: "var(--surface)", strokeWidth: 3.5, strokeDasharray: "1 11", strokeLinecap: "round" }} />
      </svg>
      <ol className="contents">
      {stops.map((s, k) => {
        const [x, y] = pts[k];
        const state = nowIndex == null ? "" : k === nowIndex ? " now" : k > nowIndex ? " later" : "";
        return (
          <li
            key={s.key}
            className={`tlc-i${state}`}
            style={{ left: `${x / 3.2}%`, top: y, "--cx": moduleColor(s.icon), animationDelay: `${k * 70}ms` } as CSSProperties}
          >
            <span className="tlc-b">
              <Icon name={s.icon} size={26} />
            </span>
            <span className={`tlc-x ${x < 160 ? "r" : "l"}`}>
              <small>{s.time}</small>
              <b>{s.title}</b>
              {s.sub && <span>{s.sub}</span>}
            </span>
          </li>
        );
      })}
      </ol>
    </div>
  );
}
