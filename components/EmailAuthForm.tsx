"use client";

import { useState } from "react";
import { backendMutation, getMemberSession } from "@/lib/backend-auth";

export function EmailAuthForm({ signup, returnTo }: { signup: boolean; returnTo: string }) {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [confirmation, setConfirmation] = useState("");
  const [nickname, setNickname] = useState("");
  const [message, setMessage] = useState("");
  const [pending, setPending] = useState(false);
  async function submit() {
    setPending(true); setMessage("");
    try {
      const response = await backendMutation(`/api/auth/email/${signup ? "signup" : "login"}`, {
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(signup ? { email, password, confirmation, nickname } : { email, password }),
      });
      if (!response.ok) {
        const body: { message?: string } | null = await response.json().catch(() => null);
        throw new Error(body?.message || "요청에 실패했습니다. 잠시 후 다시 시도해 주세요.");
      }
      setPassword(""); setConfirmation("");
      {
        const destination = new URL(returnTo, window.location.origin);
        const safe = returnTo.startsWith("/") && destination.origin === window.location.origin
          ? destination.pathname + destination.search + destination.hash : "/";
        const session = await getMemberSession();
        window.location.assign(session.user?.nicknameConfigured === false ? `/auth/setup-nickname?${new URLSearchParams({ returnTo: safe })}` : safe); return;
      }
    } catch (error) { setMessage(error instanceof Error ? error.message : "연결에 실패했습니다."); }
    finally { setPending(false); }
  }
  const inputClass = "mt-1 w-full border border-[#e5e5e5] bg-white px-3 py-2 text-sm";
  return <form className="mt-5 grid gap-3 border-t border-[#eeeeee] pt-5" onSubmit={e => { e.preventDefault(); void submit(); }}>
    <h2 className="text-sm font-bold">이메일 {signup ? "회원가입" : "로그인"}</h2>
    <label className="text-xs">이메일<input className={inputClass} type="email" autoComplete="email" required maxLength={320} value={email} onChange={e => setEmail(e.target.value)} /></label>
    <>
      <label className="text-xs">비밀번호<input className={inputClass} type="password" autoComplete={signup ? "new-password" : "current-password"} required minLength={signup ? 10 : 1} maxLength={72} value={password} onChange={e => setPassword(e.target.value)} /></label>
      {signup && <>
        <label className="text-xs">비밀번호 확인<input className={inputClass} type="password" autoComplete="new-password" required maxLength={72} value={confirmation} onChange={e => setConfirmation(e.target.value)} /></label>
        <label className="text-xs">닉네임<input className={inputClass} required minLength={2} maxLength={20} value={nickname} onChange={e => setNickname(e.target.value)} /></label>
        <p className="text-xs text-[#737373]">비밀번호 10~72바이트 · 닉네임 공백 없이 문자·숫자·_·- 2~20자. 가입 즉시 로그인됩니다.</p>
      </>}
      <button disabled={pending} className="bg-[#111111] px-4 py-3 text-sm font-semibold text-white disabled:opacity-50">{pending ? "처리 중…" : signup ? "회원가입" : "이메일 로그인"}</button>
    </>
    {message && <p role="status" className="text-xs leading-5 text-[#111111]">{message}</p>}
  </form>;
}
