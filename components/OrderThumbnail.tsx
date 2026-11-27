"use client";
import Image from "next/image";
import { useState } from "react";
export function OrderThumbnail({ src, name }: { src: string | null; name: string }) {
  const [failed, setFailed] = useState(false);
  return src && !failed ? <Image src={src} alt={name} width={48} height={48} unoptimized onError={() => setFailed(true)} className="h-12 w-12 shrink-0 rounded object-cover" /> : <span aria-label="상품 이미지 없음" className="flex h-12 w-12 shrink-0 items-center justify-center rounded bg-neutral-100 text-[10px] text-neutral-500">이미지 없음</span>;
}
