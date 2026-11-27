"use client";
import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { backendMutation } from "@/lib/backend-auth";

export function EmailVerification() {
  const [token, setToken] = useState("");
  const [message, setMessage] = useState("인증 링크를 확인하고 있습니다.");
  const [pending, setPending] = useState(false);
  const [done, setDone] = useState(false);
  const readLink = useRef(false);
  useEffect(() => {
    if (readLink.current) return;
    readLink.current = true;
    const value = new URLSearchParams(window.location.hash.slice(1)).get("token") || "";
    window.history.replaceState(null, "", window.location.pathname);
    setToken(value);
    setMessage(value ? "아래 버튼을 눌러 이메일 인증을 완료해 주세요. 링크는 30분간 유효합니다." : "인증 링크가 없거나 유효하지 않습니다. 로그인 화면에서 메일을 재발송해 주세요.");
  }, []);
  async function verify() {
    setPending(true);
    try {
      const response = await backendMutation("/api/auth/email/verify", { headers: { "Content-Type": "application/json" }, body: JSON.stringify({ token }) });
      const body: { message?: string } | null = await response.json().catch(() => null);
      if (!response.ok) throw new Error(body?.message || "인증에 실패했습니다. 링크 만료 여부를 확인하고 메일을 재발송해 주세요.");
      if (!body?.message) throw new Error("인증 결과를 확인하지 못했습니다. 다시 시도해 주세요.");
      setDone(true); setToken(""); setMessage(body.message);
    } catch (error) { setMessage(error instanceof Error ? error.message : "연결에 실패했습니다. 다시 시도해 주세요."); }
    finally { setPending(false); }
  }
  return <main className="flex min-h-svh items-center justify-center bg-[#ffffff] p-5"><section className="w-full max-w-md border bg-white p-8">
    <h1 className="text-xl font-bold text-[#111111]">이메일 인증 {done ? "완료" : "확인"}</h1>
    <p role="status" className="my-5 text-sm leading-6">{message}</p>
    {token && !done && <button disabled={pending} onClick={() => void verify()} className="mb-5 block bg-[#111111] p-3 text-sm text-white disabled:opacity-50">{pending ? "인증 중…" : "이메일 인증 완료하기"}</button>}
    <Link href="/auth/login" className="text-sm underline">로그인 · 인증 메일 재발송</Link>
  </section></main>;
}
