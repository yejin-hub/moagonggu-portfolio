"use client";

import Link from "next/link";
import { EmailAuthForm } from "@/components/EmailAuthForm";
import { useEffect, useState } from "react";
import { backendUrl } from "@/lib/backend-auth";

type AuthChoicesProps = {
  mode: "login" | "sign-up";
};

export function AuthChoices({ mode }: AuthChoicesProps) {
  const [returnTo, setReturnTo] = useState("/");
  const [failed, setFailed] = useState(false);
  const [authNotice, setAuthNotice] = useState("");
  const isSignUp = mode === "sign-up";

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    setReturnTo(params.get("returnTo") || "/");
    setFailed(params.get("login") === "failed");
    const auth = params.get("auth");
    setAuthNotice(auth === "password-reset-unavailable"
      ? "비밀번호 재설정은 아직 제공하지 않습니다. 기존 계정으로 로그인해 주세요."
      : auth === "unsupported" ? "이 인증 링크는 현재 계정 방식에서 사용할 수 없습니다." : "");
  }, []);

  function startSocialLogin(provider: "kakao" | "naver") {
    const params = new URLSearchParams();
    if (returnTo !== "/") params.set("returnTo", returnTo);
    const query = params.size ? `?${params.toString()}` : "";
    window.location.assign(`${backendUrl}/oauth2/authorization/${provider}${query}`);
  }

  const destinationQuery = returnTo === "/" ? "" : `?returnTo=${encodeURIComponent(returnTo)}`;

  return (
    <main className="flex min-h-svh w-full items-center justify-center bg-white px-5 py-12 text-[#111111]">
      <section className="auth-card w-full max-w-[460px] rounded-3xl border border-[#e5e5e5] bg-white p-6 sm:p-10">
        <div className="flex items-center justify-between border-b border-[#eeeeee] pb-4">
          <Link href="/" className="text-lg font-extrabold tracking-[-0.06em]" aria-label="모아공구 홈">
            모아<span className="text-[#111111]">공구</span>
          </Link>
          <nav aria-label="로그인 메뉴" className="flex gap-1 text-xs">
            <Link
              href={`/auth/login${destinationQuery}`}
              aria-current={!isSignUp ? "page" : undefined}
              className={`px-3 py-2 font-semibold ${!isSignUp ? "bg-[#111111] text-white" : "text-[#666666] hover:text-[#111111]"}`}
            >
              로그인
            </Link>
            <Link
              href={`/auth/sign-up${destinationQuery}`}
              aria-current={isSignUp ? "page" : undefined}
              className={`px-3 py-2 font-semibold ${isSignUp ? "bg-[#111111] text-white" : "text-[#666666] hover:text-[#111111]"}`}
            >
              회원가입
            </Link>
          </nav>
        </div>

        <div className="py-6">
          <p className="text-xs font-bold tracking-[0.14em] text-[#111111]">MOAGONGGU ACCOUNT</p>
          <h1 className="mt-3 text-3xl font-semibold tracking-tight">{isSignUp ? "함께 시작해요" : "다시 만나 반가워요"}</h1>
          <p className="mt-2 text-xs leading-5 text-[#666666]">
            소셜 계정 또는 이메일로 시작하세요. 이메일 계정은 가입 즉시 이용할 수 있습니다.
          </p>
        </div>

        {authNotice ? <p role="status" className="mb-4 border border-[#d4d4d4] bg-[#f5f5f5] px-3 py-2 text-xs leading-5 text-[#333333]">{authNotice}</p> : null}
        {failed ? (
          <p role="alert" className="mb-4 border border-[#d4d4d4] bg-[#f5f5f5] px-3 py-2 text-xs leading-5 text-[#333333]">
            소셜 로그인에 실패했습니다. 동의 항목과 계정 상태를 확인한 뒤 다시 시도해 주세요.
          </p>
        ) : null}

        <div className="grid gap-3">
          <button
            type="button"
            onClick={() => startSocialLogin("kakao")}
            className="flex min-h-12 items-center justify-center gap-2 bg-[#fee500] px-4 text-sm font-semibold text-[#191919] transition hover:brightness-95 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#191919]"
          >
            <span aria-hidden="true" className="flex size-6 items-center justify-center rounded-full bg-[#191919] text-xs font-bold text-[#fee500]">K</span>
            카카오로 계속하기
          </button>
          <button
            type="button"
            onClick={() => startSocialLogin("naver")}
            className="flex min-h-12 items-center justify-center gap-2 bg-[#03c75a] px-4 text-sm font-semibold text-white transition hover:brightness-95 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#008f40]"
          >
            <span aria-hidden="true" className="flex size-6 items-center justify-center rounded-full bg-white text-xs font-extrabold text-[#03c75a]">N</span>
            네이버로 계속하기
          </button>
        </div>

        <EmailAuthForm signup={isSignUp} returnTo={returnTo} />
        <Link href="/" className="mt-6 block border-t border-[#eeeeee] pt-4 text-center text-xs text-[#666666] hover:text-[#111111]">
          모아공구 둘러보기
        </Link>
      </section>
    </main>
  );
}
