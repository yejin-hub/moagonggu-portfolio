"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { backendMutation, backendUrl } from "@/lib/backend-auth";
import { formatDate, type OrderResponse } from "@/lib/group-buy-api";
import { Button } from "@/components/ui/button";
import { Textarea } from "@/components/ui/textarea";

export type Inquiry = {
  id: string; orderId: string; groupBuyId: string; groupBuyTitle: string;
  orderStatus: OrderResponse["status"]; participantNickname: string; orderTotalAmount: number;
  status: "WAITING" | "ANSWERED"; createdAt: string;
  messages: { authorRole: "PARTICIPANT" | "HOST"; authorName: string; content: string; createdAt: string }[];
};

export function InquiryThread({ inquiry, canAnswer, onChanged, showOrder = false }: {
  inquiry: Inquiry; canAnswer: boolean; onChanged: () => void; showOrder?: boolean;
}) {
  const [answer, setAnswer] = useState("");
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  async function submitAnswer() {
    if (!answer.trim() || saving || inquiry.status === "ANSWERED") return;
    setSaving(true); setError("");
    try {
      const response = await backendMutation(`/api/me/orders/${encodeURIComponent(inquiry.orderId)}/inquiries/${encodeURIComponent(inquiry.id)}/answer`, {
        headers: { "Content-Type": "application/json" }, body: JSON.stringify({ content: answer.trim() }),
      });
      if (!response.ok) throw new Error("답변을 등록하지 못했습니다.");
      setAnswer(""); onChanged();
    } catch (failure) { setError(failure instanceof Error ? failure.message : "답변을 등록하지 못했습니다."); }
    finally { setSaving(false); }
  }
  return <article id={`inquiry-${inquiry.id}`} className="scroll-mt-24 rounded-xl border border-border p-4">
    <div className="flex flex-wrap items-start justify-between gap-3"><div>{showOrder && <><Link href={`/mypage/hosted/${encodeURIComponent(inquiry.groupBuyId)}/orders/${encodeURIComponent(inquiry.orderId)}`} className="text-sm font-semibold text-brand-strong underline">주문 상세 확인</Link><p className="mt-1 text-xs text-muted-foreground">{inquiry.participantNickname} · {inquiry.orderTotalAmount.toLocaleString("ko-KR")}원 · {inquiry.orderId}</p></>}<time className="mt-1 block text-xs text-muted-foreground">문의 {formatDate(inquiry.createdAt)}</time></div><span className="rounded-full bg-secondary px-3 py-1 text-xs font-semibold text-secondary-foreground">{inquiry.status === "ANSWERED" ? "답변 완료" : "답변 대기"}</span></div>
    <ol className="mt-4 space-y-3">{inquiry.messages.map((message, index) => <li key={`${message.authorRole}-${message.createdAt}-${index}`} className={`rounded-xl p-4 ${message.authorRole === "HOST" ? "ml-4 bg-secondary/60 sm:ml-10" : "mr-4 bg-muted sm:mr-10"}`}><div className="flex flex-wrap items-center justify-between gap-2"><strong className="text-sm">{message.authorName} · {message.authorRole === "HOST" ? "공구장" : "참여자"}</strong><time className="text-xs text-muted-foreground">{formatDate(message.createdAt)}</time></div><p className="mt-2 whitespace-pre-wrap text-sm leading-6">{message.content}</p></li>)}</ol>
    {canAnswer && inquiry.status === "WAITING" && <div className="mt-4"><label className="text-sm font-semibold">답변<Textarea value={answer} onChange={event => setAnswer(event.target.value)} maxLength={3000} className="mt-2" placeholder="참여자에게 전달할 답변을 입력해 주세요." /></label><Button type="button" disabled={saving || !answer.trim()} onClick={() => void submitAnswer()} className="mt-3 w-full sm:w-auto">{saving ? "등록 중" : "답변 등록"}</Button></div>}
    {error && <p role="alert" className="mt-3 text-sm text-red-700">{error}</p>}
  </article>;
}

export function OrderInquiryPanel({ orderId }: { orderId: string }) {
  const [data, setData] = useState<{ canAsk: boolean; canAnswer: boolean; inquiries: Inquiry[] } | null>(null);
  const [question, setQuestion] = useState("");
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);
  const load = useCallback((signal?: AbortSignal) => fetch(`${backendUrl}/api/me/orders/${encodeURIComponent(orderId)}/inquiries`, { credentials: "include", cache: "no-store", signal })
    .then(async response => { if (!response.ok) throw new Error("1:1 문의를 불러오지 못했습니다."); return response.json(); })
    .then(setData).catch(failure => { if (!signal?.aborted) setError(failure instanceof Error ? failure.message : "1:1 문의를 불러오지 못했습니다."); }), [orderId]);
  useEffect(() => { const controller = new AbortController(); void load(controller.signal); return () => controller.abort(); }, [load]);
  async function ask() {
    if (!question.trim() || saving) return;
    setSaving(true); setError("");
    try {
      const response = await backendMutation(`/api/me/orders/${encodeURIComponent(orderId)}/inquiries`, { headers: { "Content-Type": "application/json" }, body: JSON.stringify({ content: question.trim() }) });
      if (!response.ok) throw new Error("문의를 등록하지 못했습니다.");
      setQuestion(""); await load();
    } catch (failure) { setError(failure instanceof Error ? failure.message : "문의를 등록하지 못했습니다."); }
    finally { setSaving(false); }
  }
  return <section id="inquiries" aria-labelledby="inquiries-heading" className="mt-6 scroll-mt-24 rounded-2xl border border-border bg-card p-5 sm:p-6"><p className="text-xs font-bold tracking-[0.12em] text-brand-strong">PRIVATE INQUIRY</p><h2 id="inquiries-heading" className="mt-1 text-lg font-semibold">1:1 문의</h2><p className="mt-2 text-sm text-muted-foreground">이 주문의 참여자와 공구장만 확인할 수 있습니다.</p>
    {error && <p role="alert" className="mt-4 text-sm text-red-700">{error}</p>}
    {data?.canAsk && <div className="mt-5 rounded-xl bg-secondary/40 p-4"><label className="text-sm font-semibold">새 문의<Textarea value={question} onChange={event => setQuestion(event.target.value)} maxLength={3000} className="mt-2" placeholder="주문에 관해 궁금한 내용을 입력해 주세요." /></label><Button type="button" disabled={saving || !question.trim()} onClick={() => void ask()} className="mt-3 w-full sm:w-auto">{saving ? "등록 중" : "문의 등록"}</Button></div>}
    {!data && !error && <p role="status" className="mt-4 text-sm text-muted-foreground">문의 내역을 불러오는 중입니다.</p>}
    {data && (data.inquiries.length === 0 ? <p className="mt-5 rounded-xl border border-dashed p-6 text-center text-sm text-muted-foreground">등록된 문의가 없습니다.</p> : <div className="mt-5 space-y-4">{data.inquiries.map(inquiry => <InquiryThread key={inquiry.id} inquiry={inquiry} canAnswer={data.canAnswer} onChanged={() => void load()} />)}</div>)}
  </section>;
}
