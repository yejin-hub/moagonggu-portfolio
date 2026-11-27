"use client";
import { useState } from "react";
import { backendMutation } from "@/lib/backend-auth";
export function NicknameForm({ configured, onSaved }: { configured?: boolean; onSaved: () => void }) {
  const [nickname, setNickname] = useState("");
  const [message, setMessage] = useState("");
  const [pending, setPending] = useState(false);
  return <form className="mt-4 grid gap-2 border-t pt-3" onSubmit={async e => {
    e.preventDefault(); setPending(true); setMessage("");
    try {
      const response = await backendMutation("/api/me/nickname", { headers: { "Content-Type": "application/json" }, body: JSON.stringify({ nickname }) });
      if (!response.ok) { const body = await response.json(); throw new Error(body.message || "닉네임 변경에 실패했습니다."); }
      setMessage("닉네임을 변경했습니다."); onSaved();
    } catch (error) { setMessage(error instanceof Error ? error.message : "연결에 실패했습니다."); }
    finally { setPending(false); }
  }}>
    {!configured && <p className="text-xs text-[#111111]">처음 이용하신다면 사용할 닉네임을 설정해 주세요.</p>}
    <label className="text-xs">닉네임 변경<input required minLength={2} maxLength={20} value={nickname} onChange={e => setNickname(e.target.value)} className="mt-1 w-full border p-2" placeholder="공백 없이 문자·숫자·_·- 2~20자" /></label>
    <button disabled={pending} className="bg-[#111111] p-2 text-xs text-white disabled:opacity-50">{pending ? "저장 중…" : "닉네임 저장"}</button>
    {message && <p role="status" className="text-xs">{message}</p>}
  </form>;
}
