"use client";

import { useEffect, useRef, useState } from "react";
import { ArrowRight, ChevronLeft, ChevronRight } from "lucide-react";
import Image from "next/image";
import Link from "next/link";
import SiteHeader from "@/components/SiteHeader";
import { GroupBuyCatalog } from "@/components/GroupBuyCatalog";

const heroSlides = [
  {
    eyebrow: "생활용품",
    title: ["필요한 물건을", "함께 구매하세요"],
    description: "생활·주방부터 식품까지, 일상에 필요한 공구를 편하게 찾아보세요.",
    action: "공구 둘러보기",
    imageSrc: "/banner-lifestyle.svg",
    placeholderColor: "#35433d",
    bakedCopy: false,
  },
  {
    eyebrow: "해외직구",
    title: ["해외 상품도", "함께 찾아보세요"],
    description: "구매 국가와 모집 정보를 확인하고 나에게 맞는 해외직구 공구를 살펴보세요.",
    action: "해외직구 공구 보기",
    imageSrc: "/banner-promo.svg",
    placeholderColor: "#f7f5f1",
    bakedCopy: true,
  },
  {
    eyebrow: "취미·굿즈",
    title: ["좋아하는 취향을", "함께 모아보세요"],
    description: "애니메이션, 게임, 캐릭터 등 취향에 맞는 공구를 한곳에서 만나보세요.",
    action: "취미 공구 보기",
    imageSrc: "/banner-hobby.svg",
    placeholderColor: "#4a3e3a",
    bakedCopy: false,
  },
];

export default function HomePageContent() {
  const [activeSlide, setActiveSlide] = useState(0);
  const [hovered, setHovered] = useState(false);
  const [focused, setFocused] = useState(false);
  const [reducedMotion, setReducedMotion] = useState(false);
  const touchStart = useRef<{ x: number; y: number } | null>(null);

  useEffect(() => {
    const preference = window.matchMedia("(prefers-reduced-motion: reduce)");
    const updatePreference = () => setReducedMotion(preference.matches);
    updatePreference();
    preference.addEventListener("change", updatePreference);
    return () => preference.removeEventListener("change", updatePreference);
  }, []);

  useEffect(() => {
    if (hovered || focused || reducedMotion) return;
    const timer = window.setInterval(() => setActiveSlide(index => (index + 1) % heroSlides.length), 5000);
    return () => window.clearInterval(timer);
  }, [activeSlide, hovered, focused, reducedMotion]);

  function moveSlide(direction: number) {
    setActiveSlide(index => (index + direction + heroSlides.length) % heroSlides.length);
  }

  return (
    <main className="min-h-screen bg-background text-foreground">
      <SiteHeader active="browse" />

      <div className="mx-auto max-w-[1280px] px-4 pb-16 pt-5 sm:px-6 sm:pt-8 lg:px-8">
        <section
          className="relative isolate overflow-hidden bg-[#35433d] text-white"
          aria-label="모아공구 소개"
          aria-roledescription="캐러셀"
          onPointerEnter={event => { if (event.pointerType === "mouse") setHovered(true); }}
          onPointerLeave={event => { if (event.pointerType === "mouse") setHovered(false); }}
          onFocusCapture={() => setFocused(true)}
          onBlurCapture={event => { if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setFocused(false); }}
          onTouchStart={event => { touchStart.current = { x: event.touches[0].clientX, y: event.touches[0].clientY }; }}
          onTouchEnd={event => {
            if (!touchStart.current) return;
            const distanceX = event.changedTouches[0].clientX - touchStart.current.x;
            const distanceY = event.changedTouches[0].clientY - touchStart.current.y;
            touchStart.current = null;
            if (Math.abs(distanceX) > 50 && Math.abs(distanceX) > Math.abs(distanceY)) moveSlide(distanceX < 0 ? 1 : -1);
          }}
          onTouchCancel={() => { touchStart.current = null; }}
        >
          <div className="flex motion-safe:transition-transform motion-safe:duration-700 motion-safe:ease-in-out" style={{ transform: `translateX(-${activeSlide * 100}%)` }}>
            {heroSlides.map((slide, index) => <div
              key={slide.eyebrow}
              className="relative aspect-[4/5] min-h-[420px] min-w-full sm:aspect-[16/7] sm:min-h-[440px] lg:aspect-[12/5] lg:min-h-[500px]"
              style={{ backgroundColor: slide.placeholderColor }}
              role="group"
              aria-label={`${index + 1} / ${heroSlides.length}: ${slide.eyebrow}`}
              aria-hidden={index !== activeSlide}
            >
              <Image src={slide.imageSrc} alt="" fill priority={index === 0} sizes="(max-width: 640px) 100vw, 1280px" className={`object-cover ${slide.bakedCopy ? "object-right sm:object-center" : "object-left sm:object-center"}`} />
              <div className={`absolute inset-y-0 left-0 w-full ${slide.bakedCopy ? "bg-black/45 sm:w-[60%] sm:bg-[#171717]/90 sm:backdrop-blur-sm lg:w-[55%]" : "bg-gradient-to-r from-black/55 via-black/35 to-transparent sm:w-[70%] lg:w-[55%]"}`} aria-hidden="true" />
              <div className={`absolute inset-0 flex max-w-[800px] flex-col justify-center pb-20 pl-16 pr-5 pt-10 text-white sm:pl-20 sm:pr-8 lg:pl-24 lg:pr-12 ${slide.bakedCopy ? "sm:max-w-[60%] lg:max-w-[55%]" : "sm:max-w-[70%] lg:max-w-[55%]"}`}>
                <p className="text-xs font-bold tracking-[0.14em] text-white/85">{slide.eyebrow}</p>
                <h1 className="mt-3 text-[28px] font-semibold leading-[1.25] tracking-[-0.045em] sm:text-[40px] lg:text-[48px]">
                  {slide.title.map(line => <span key={line} className="block">{line}</span>)}
                </h1>
                <p className="mt-3 max-w-[440px] text-sm leading-6 text-white/90 sm:text-base sm:leading-7">{slide.description}</p>
                <Link href="#group-buys" tabIndex={index === activeSlide ? 0 : -1} className="mt-6 inline-flex min-h-12 w-fit items-center justify-center gap-3 rounded-lg bg-white px-6 py-3 text-sm font-bold text-[#171717] shadow-lg shadow-black/20 motion-safe:transition-all motion-safe:hover:-translate-y-0.5 hover:bg-white/90 hover:shadow-xl focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-white focus-visible:ring-offset-2 focus-visible:ring-offset-[#171717] sm:px-7 sm:text-base">
                  {slide.action} <ArrowRight size={18} className="shrink-0" aria-hidden="true" />
                </Link>
              </div>
            </div>)}
          </div>
          <button type="button" onClick={() => moveSlide(-1)} aria-label="이전 배너" className="absolute left-4 top-1/2 z-10 flex h-11 w-11 -translate-y-1/2 items-center justify-center rounded-full bg-white text-black shadow-sm transition-colors hover:bg-white/90 hover:shadow-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-black focus-visible:ring-offset-2"><ChevronLeft size={22} aria-hidden="true" /></button>
          <button type="button" onClick={() => moveSlide(1)} aria-label="다음 배너" className="absolute right-4 top-1/2 z-10 flex h-11 w-11 -translate-y-1/2 items-center justify-center rounded-full bg-white text-black shadow-sm transition-colors hover:bg-white/90 hover:shadow-md focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-black focus-visible:ring-offset-2"><ChevronRight size={22} aria-hidden="true" /></button>
        </section>

        <GroupBuyCatalog />
        <footer className="mt-14 border-t border-border pt-5 text-xs leading-5 text-muted-foreground">
          <p>MOAGONGGU</p>
        </footer>
      </div>
    </main>
  );
}
