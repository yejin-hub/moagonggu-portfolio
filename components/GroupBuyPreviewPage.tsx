"use client";

import { useEffect, useRef, useState } from "react";
import { ArrowLeft, Image as ImageIcon } from "lucide-react";
import Image from "next/image";
import Link from "next/link";
import {
  cancelPreviewCleanup, schedulePreviewCleanup,
  getGroupBuyPreview,
  type GroupBuyPreview,
} from "@/lib/group-buy-preview";

function ImagePlaceholder({ label }: { label: string }) {
  return (
    <div className="flex h-full min-h-36 flex-col items-center justify-center gap-2 bg-[#f5f5f5] text-[#737373]">
      <ImageIcon size={23} strokeWidth={1.4} aria-hidden="true" />
      <span className="text-xs">{label}</span>
    </div>
  );
}

export default function GroupBuyPreviewPage() {
  const [preview, setPreview] = useState<GroupBuyPreview | null>(null);
  const returningToForm = useRef(false);

  useEffect(() => {
    cancelPreviewCleanup();
    setPreview(getGroupBuyPreview());
    return () => {
      if (!returningToForm.current) schedulePreviewCleanup();
    };
  }, []);

  return (
    <main className="min-h-screen bg-[#ffffff] text-[#111111]">
      <div className="mx-auto max-w-[1040px] px-4 pb-16 pt-6 sm:px-6 sm:pt-9">
        <Link
          href="/group-buys/new"
          onClick={() => {
            returningToForm.current = true;
          }}
          className="inline-flex items-center gap-1.5 text-xs font-medium text-[#666666] hover:text-[#111111]"
        >
          <ArrowLeft size={14} aria-hidden="true" /> 개설 화면으로
        </Link>

        <div className="mt-4 flex flex-wrap items-end justify-between gap-3 border-b border-[#e5e5e5] pb-4">
          <div>
            <p className="text-xs font-bold tracking-[0.14em] text-[#111111]">LOCAL PREVIEW</p>
            <h1 className="mt-1 text-[25px] font-bold tracking-[-0.05em]">공구 상세 미리보기</h1>
          </div>
          <span className="border border-[#e5e5e5] bg-white px-2.5 py-1.5 text-xs text-[#666666]">
            미리보기 · 저장되지 않음
          </span>
        </div>

        <p className="mt-3 border-l-2 border-[#111111] bg-white px-3 py-2.5 text-xs leading-5 text-[#666666]">
          브라우저에서 선택한 이미지를 현재 화면에만 표시합니다. 이 미리보기는 공유·저장되지 않으며 참여 신청이나 공구 등록을 할 수 없습니다.
        </p>

        <article className="mt-4 grid overflow-hidden border border-[#e5e5e5] bg-white md:grid-cols-[1.05fr_.95fr]">
          <div className="relative min-h-[280px] bg-[#f5f5f5] sm:min-h-[390px]">
            {preview?.coverImage ? (
              <Image
                src={preview.coverImage}
                alt="공구 대표 이미지 미리보기"
                fill
                unoptimized
                sizes="(max-width: 768px) 100vw, 52vw"
                className="object-cover"
              />
            ) : (
              <ImagePlaceholder label="대표 이미지가 없습니다" />
            )}
          </div>

          <div className="p-5 sm:p-7">
            <div className="flex flex-wrap items-center gap-2 text-xs">
              <span className="bg-[#efeee9] px-1.5 py-0.5 font-medium text-[#666666]">미리보기</span>
            </div>
            <h2 className="mt-3 break-words text-[24px] font-bold leading-tight tracking-[-0.045em] sm:text-[29px]">
              {preview?.title || "공구 제목"}
            </h2>
            <p className="mt-3 whitespace-pre-wrap text-xs leading-6 text-[#666666]">
              {preview?.description || "공구 설명이 여기에 표시됩니다."}
            </p>
            <p className="mt-3 text-xs text-neutral-500">한국 시간 {preview?.starts || "시작 미입력"} ~ {preview?.ends || "종료 미입력"}</p>

            <section className="mt-6 border-t border-[#e5e5e5] pt-5" aria-label="상품별 정보">
              <h3 className="text-sm font-bold">상품별 정보</h3>
              {preview?.items.length ? (
                <ul className="mt-3 space-y-2">
                  {preview.items.map((item, index) => (
                    <li key={item.id} className="grid grid-cols-[64px_1fr_auto] items-center gap-3 border border-[#e5e2db] p-2">
                      <div className="relative aspect-square bg-[#f5f5f5]">
                        {item.image ? (
                          <Image
                            src={item.image}
                            alt={`${item.name || `상품 ${index + 1}`} 이미지 미리보기`}
                            fill
                            unoptimized
                            sizes="64px"
                            className="object-cover"
                          />
                        ) : (
                          <div className="flex h-full items-center justify-center text-[#737373]">
                            <ImageIcon size={19} strokeWidth={1.4} aria-hidden="true" />
                          </div>
                        )}
                      </div>
                      <div className="min-w-0 text-xs"><p className="truncate font-medium">{item.name || `상품 ${index + 1}`}</p><p className="mt-1 text-neutral-500">수량 {item.quantity || "미입력"}</p></div>
                      <p className="text-right text-xs font-bold tabular-nums">
                        {item.price ? Number(item.price).toLocaleString("ko-KR") : "가격 미입력"}
                        {item.price ? <span className="ml-0.5 text-xs font-medium">원</span> : null}
                      </p>
                    </li>
                  ))}
                </ul>
              ) : (
                <div className="mt-3 border border-dashed border-[#d4d4d4] px-4 py-6 text-center text-xs text-[#737373]">
                  상품 정보가 없습니다.
                </div>
              )}
            </section>

          </div>
        </article>
      </div>
    </main>
  );
}
