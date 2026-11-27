"use client";

import { useEffect, useState } from "react";
import { getMemberSession, logoutMember, type MemberSession } from "@/lib/backend-auth";
import Link from "next/link";
import { NotificationBell } from "@/components/NotificationBell";

export function MemberAuth() {
  const [session, setSession] = useState<MemberSession | null>(null);
  const [checked, setChecked] = useState(false);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    let active = true;
    getMemberSession().then((value) => {
      if (active) setSession(value);
    }).catch(() => {
      if (active) setError("로그인 상태 확인 실패");
    }).finally(() => {
      if (active) setChecked(true);
    });
    return () => { active = false; };
  }, []);

  async function logout() {
    setBusy(true);
    setError("");
    try {
      await logoutMember();
      window.location.assign("/");
    } catch {
      setError("로그아웃 실패. 다시 시도해 주세요.");
      setBusy(false);
    }
  }

  function preserveCurrentPage(event: React.MouseEvent<HTMLAnchorElement>) {
    if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    const returnTo = `${window.location.pathname}${window.location.search}${window.location.hash}`;
    const query = new URLSearchParams({ returnTo });
    window.location.assign(`${event.currentTarget.pathname}?${query.toString()}`);
  }

  return (
    <div className="flex flex-wrap items-center gap-2 text-xs">
      {session?.authenticated ? <>
        <NotificationBell />
        <details className="relative">
          <summary className="cursor-pointer rounded-lg border border-neutral-300 bg-white px-4 py-2.5 font-semibold focus-visible:outline-2 focus-visible:outline-black">마이페이지 · {session.user?.displayName}님</summary>
          <nav aria-label="회원 메뉴" className="absolute right-0 top-full z-50 mt-2 grid min-w-56 gap-1 rounded-xl border bg-white p-2 shadow-lg">
            {[["/mypage","대시보드"],["/mypage/orders","내 주문"],["/mypage/hosted","내가 개설한 공구"],["/mypage/account","계정 정보"]].map(([href,label])=><Link key={href} href={href} className="rounded-lg px-4 py-3 text-sm hover:bg-neutral-100 focus-visible:outline-2">{label}</Link>)}
            {session.user?.nicknameConfigured===false&&<Link href="/auth/setup-nickname" className="px-4 py-3 underline">닉네임을 설정해 주세요</Link>}
            <p className="border-t px-4 pt-3 text-neutral-600">{session.loginProvider==="kakao"?"[카카오 로그인]":session.loginProvider==="naver"?"[네이버 로그인]":session.loginProvider==="email"?"[이메일 로그인]":""}</p>
            <button type="button" disabled={busy} onClick={logout} className="rounded-lg px-4 py-3 text-left text-sm hover:bg-neutral-100 disabled:opacity-50">{busy?"처리 중":"로그아웃"}</button>
          </nav>
        </details>
        <Link href="/group-buys/new" className="rounded-lg bg-black px-4 py-2.5 font-semibold text-white">공구 만들기</Link>
      </> : checked && !error ? <>
        <Link href="/auth/login" onClick={preserveCurrentPage} className="shrink-0 border border-[#e5e5e5] px-3 py-2 font-semibold text-[#111111] hover:border-[#111111] hover:text-[#111111]">
          로그인
        </Link>
        <Link href="/auth/sign-up" onClick={preserveCurrentPage} className="shrink-0 bg-[#111111] px-3 py-2 font-semibold text-white hover:bg-[#333333]">
          회원가입
        </Link>
      </> : checked ? null : <span className="shrink-0 px-2 py-2 text-[#737373]" role="status">확인 중</span>}
      {error ? <span role="alert" className="text-[#333333]">{error}</span> : null}
    </div>
  );
}
