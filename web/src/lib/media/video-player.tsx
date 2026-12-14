"use client";

/**
 * Video oynatıcı adaptörü. Ekranlar yalnızca `VideoPlayer`'ı kullanır; uyarlamalı akış (HLS),
 * filigran ya da ücretli bir oynatıcıya geçilirse yalnızca bu dosyadaki uygulama değişir.
 *
 * Bugünkü uygulama tarayıcının yerleşik oynatıcısıdır: sunucu süreli imzalı linki verir ve
 * kısmi içerik (Range) desteklediği için ileri-geri sarma çalışır.
 */
export interface VideoPlayerProps {
  src: string;
  contentType: string;
  title: string;
  className?: string;
}

function NativeVideoPlayer({ src, contentType, title, className = "" }: VideoPlayerProps) {
  return (
    <video controls playsInline preload="metadata" aria-label={title} className={`bg-black ${className}`} controlsList="nodownload">
      <source src={src} type={contentType} />
      Tarayıcınız bu videoyu oynatamıyor.
    </video>
  );
}

export const VideoPlayer = NativeVideoPlayer;
