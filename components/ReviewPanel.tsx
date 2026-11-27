"use client";

import { useCallback, useEffect, useState } from "react";
import { backendMutation, backendUrl } from "@/lib/backend-auth";
import { formatDate, type ReviewStatus } from "@/lib/group-buy-api";
import { Button } from "@/components/ui/button";
import { ReviewCard } from "@/components/ui/review-card";
import { Textarea } from "@/components/ui/textarea";

const stateCopy: Record<ReviewStatus["state"], { title: string; description: string }> = {
  NOT_ELIGIBLE: { title: "리뷰 작성 전", description: "개별 주문의 거래와 배송이 완료되면 리뷰를 작성할 수 있습니다." },
  AVAILABLE: { title: "리뷰 작성 가능", description: "상대방의 리뷰와 동시에 공개되며, 한쪽만 작성하면 기한 종료 후 공개됩니다." },
  WAITING_FOR_OTHER: { title: "상대방 리뷰 대기", description: "리뷰를 제출했습니다. 상대방이 작성하면 즉시 함께 공개됩니다." },
  PUBLISHED: { title: "상호 리뷰 공개", description: "상호 작성이 완료되었거나 14일 작성 기한이 지나 공개되었습니다." },
  DEADLINE_EXPIRED: { title: "리뷰 기한 종료", description: "거래 완료 후 14일이 지나 새 리뷰를 작성할 수 없습니다." },
};

export function ReviewPanel({ orderId }: { orderId: string }) {
  const [data, setData] = useState<ReviewStatus | null>(null);
  const [error, setError] = useState("");
  const [notReady, setNotReady] = useState(false);
  const [rating, setRating] = useState(5);
  const [content, setContent] = useState("");
  const [saving, setSaving] = useState(false);

  const load = useCallback((signal?: AbortSignal) => {
    setError("");
    setNotReady(false);
    return fetch(`${backendUrl}/api/me/orders/${encodeURIComponent(orderId)}/reviews`, {
      credentials: "include", cache: "no-store", signal,
    }).then(async response => {
      if (response.status === 409) { setData(null); setNotReady(true); return null; }
      if (!response.ok) throw new Error("리뷰 상태를 불러오지 못했습니다.");
      return response.json() as Promise<ReviewStatus>;
    }).then(value => { if (value) setData(value); }).catch(failure => {
      if (!signal?.aborted) setError(failure instanceof Error ? failure.message : "리뷰 상태를 불러오지 못했습니다.");
    });
  }, [orderId]);

  useEffect(() => {
    const controller = new AbortController();
    void load(controller.signal);
    return () => controller.abort();
  }, [load]);

  async function submit() {
    if (!data?.canSubmit || saving) return;
    setSaving(true); setError("");
    try {
      const response = await backendMutation(`/api/me/orders/${encodeURIComponent(orderId)}/reviews`, {
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ rating, content: content.trim() || null }),
      });
      if (!response.ok) {
        const problem = await response.json().catch(() => null) as { detail?: string } | null;
        throw new Error(problem?.detail || "리뷰를 제출하지 못했습니다.");
      }
      setData(await response.json() as ReviewStatus);
      setContent("");
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "리뷰를 제출하지 못했습니다.");
    } finally { setSaving(false); }
  }

  return <section aria-labelledby="review-heading" className="mt-6 rounded-2xl border border-border bg-card p-5 sm:p-6">
    <div className="flex flex-wrap items-start justify-between gap-3">
      <div><p className="text-xs font-bold tracking-[0.12em] text-brand-strong">MUTUAL REVIEW</p><h2 id="review-heading" className="mt-1 text-lg font-semibold">상호 리뷰</h2></div>
      {data?.submissionDeadlineAt && <span className="rounded-full bg-secondary px-3 py-1 text-xs text-secondary-foreground">작성 기한 {formatDate(data.submissionDeadlineAt)}</span>}
    </div>
    {!data && !error && !notReady ? <p role="status" className="mt-4 text-sm text-muted-foreground">리뷰 상태를 확인하는 중입니다.</p> : null}
    {notReady && <p role="status" className="mt-4 text-sm text-muted-foreground">상호 리뷰는 거래·배송과 참여자의 수령 확인이 완료된 후 작성하고 확인할 수 있습니다.</p>}
    {error && <p role="alert" className="mt-4 text-sm text-red-700">{error}</p>}
    {data && <>
      {data.myDirection === "PARTICIPANT_TO_LEADER" && data.canSubmit && !data.submitted &&
        <p role="status" className="mt-4 rounded-xl border border-primary bg-secondary p-4 text-sm font-semibold text-brand-strong">수령 확인을 마쳤습니다. 아래에서 공구장 리뷰를 작성해 주세요.</p>}
      <div className="mt-4 rounded-xl bg-secondary/50 p-4"><strong className="text-sm">{stateCopy[data.state].title}</strong><p className="mt-1 text-sm leading-6 text-muted-foreground">{stateCopy[data.state].description}</p></div>
      {data.canSubmit && <div className="mt-5 space-y-4">
        <fieldset><legend className="text-sm font-semibold">평점</legend><div className="mt-2 flex flex-wrap gap-2">{[1,2,3,4,5].map(value => <label key={value} className={`cursor-pointer rounded-lg border px-3 py-2 text-sm ${rating === value ? "border-primary bg-secondary font-semibold" : "border-input"}`}><input type="radio" name={`review-rating-${orderId}`} value={value} checked={rating === value} onChange={() => setRating(value)} className="sr-only" />{value}점</label>)}</div></fieldset>
        <div><label htmlFor={`review-content-${orderId}`} className="text-sm font-semibold">리뷰 내용 <span className="font-normal text-muted-foreground">(선택)</span></label><Textarea id={`review-content-${orderId}`} value={content} maxLength={1000} onChange={event => setContent(event.target.value)} className="mt-2" placeholder="거래 경험을 남겨 주세요." /></div>
        <Button type="button" disabled={saving} onClick={submit} className="w-full sm:w-auto">{saving ? "제출 중" : "리뷰 제출"}</Button>
      </div>}
      {data.publishedReviews.length > 0 && <ul className="mt-5 grid gap-3">{data.publishedReviews.map(review => <li key={review.id}><ReviewCard author={review.authorNickname} rating={review.rating} content={review.content || "작성 내용 없음"} date={formatDate(review.createdAt)} /></li>)}</ul>}
    </>}
  </section>;
}
