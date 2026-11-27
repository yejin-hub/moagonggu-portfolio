"use client";
import { useEffect, useRef, useState } from "react";
type Result = { zonecode: string; roadAddress: string; autoRoadAddress: string };
type Postcode = new (options: { oncomplete: (result: Result) => void; width: string; height: string }) => { embed: (element: HTMLElement) => void };
declare global { interface Window { kakao?: { Postcode: Postcode }; daum?: { Postcode: Postcode } } }
let loading: Promise<void> | null = null;
function loadScript() {
  if (window.kakao?.Postcode || window.daum?.Postcode) return Promise.resolve();
  if (!loading) loading = new Promise<void>((resolve, reject) => {
    const script = document.createElement("script");
    const timer = setTimeout(() => { script.remove(); loading = null; reject(new Error()); }, 15000);
    script.src = "https://t1.kakaocdn.net/mapjsapi/bundle/postcode/prod/postcode.v2.js";
    script.onload = () => { clearTimeout(timer); if (window.kakao?.Postcode || window.daum?.Postcode) resolve(); else { loading = null; reject(new Error()); } };
    script.onerror = () => { clearTimeout(timer); script.remove(); loading = null; reject(new Error()); };
    document.head.appendChild(script);
  });
  return loading;
}
export function PostcodeSearch({ onSelect }: { onSelect: (postal: string, road: string) => void }) {
  const [open, setOpen] = useState(false);
  const [error, setError] = useState("");
  const container = useRef<HTMLDivElement>(null);
  const closeButton = useRef<HTMLButtonElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    if (!open) return;
    let active = true;
    closeButton.current?.focus();
    loadScript().then(() => {
      const Constructor = window.kakao?.Postcode ?? window.daum?.Postcode;
      if (!active || !container.current || !Constructor) return;
      new Constructor({ width: "100%", height: "100%", oncomplete: data => {
        const road = data.roadAddress || data.autoRoadAddress;
        if (!/^[0-9]{5}$/.test(data.zonecode) || !road) { setError("도로명 주소가 있는 검색 결과를 선택해 주세요."); return; }
        setOpen(false); onSelect(data.zonecode, road);
      } }).embed(container.current);
    }).catch(() => { if (active) setError("주소 검색을 불러오지 못했습니다. 창을 닫고 잠시 후 다시 시도해 주세요."); });
    return () => { active = false; };
  }, [open, onSelect]);
  function close() { setOpen(false); trigger.current?.focus(); }
  return <><button ref={trigger} type="button" className="border px-3 py-2 text-sm" onClick={() => { setError(""); setOpen(true); }}>우편번호 찾기</button>
    {open && <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/40 sm:p-3" onKeyDown={event => { if (event.key === "Escape") close(); }}><div role="dialog" aria-modal="true" aria-label="카카오 우편번호 검색" className="flex h-[min(600px,90dvh)] w-full max-w-lg flex-col bg-white"><button ref={closeButton} type="button" className="m-3 self-end border px-3 py-2" onClick={close}>닫기</button>{error && <p role="alert" className="p-3 text-sm">{error}</p>}<div ref={container} className="min-h-0 flex-1" /><p className="p-3 text-xs text-neutral-500">카카오 우편번호 서비스 · 검색 결과는 배송 가능성이나 수취인 인증을 보장하지 않습니다.</p></div></div>}
  </>;
}
