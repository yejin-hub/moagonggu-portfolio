"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import Image from "next/image";
import { ArrowRight, Image as ImageIcon } from "lucide-react";
import SiteHeader from "@/components/SiteHeader";
import { backendUrl } from "@/lib/backend-auth";
import { formatDate, statusLabels, type PublicProfile } from "@/lib/group-buy-api";
import { ReviewCard } from "@/components/ui/review-card";
import { TrustGauge } from "@/components/ui/trust-gauge";
import { FollowButton } from "@/components/FollowButton";

export function PublicProfilePage({ userId }: { userId: string }) {
  const [profile, setProfile] = useState<PublicProfile | null>(null);
  const [error, setError] = useState("");
  const [retry, setRetry] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    setError("");
    setProfile(null);
    if (!/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(userId)) {
      setError("공구장 프로필을 찾을 수 없습니다.");
      return () => controller.abort();
    }
    fetch(`${backendUrl}/api/profiles/${encodeURIComponent(userId)}`, { cache: "no-store", signal: controller.signal })
      .then(async response => {
        if (!response.ok) throw new Error(response.status === 404 ? "공구장 프로필을 찾을 수 없습니다." : "공구장 정보를 불러오지 못했습니다.");
        return response.json() as Promise<PublicProfile>;
      })
      .then(value => { if (!controller.signal.aborted) setProfile(value); })
      .catch(value => { if (!controller.signal.aborted) setError(value instanceof Error ? value.message : "공구장 정보를 불러오지 못했습니다."); });
    return () => controller.abort();
  }, [userId, retry]);

  return <main><SiteHeader active="browse" /><div className="mx-auto max-w-5xl px-4 py-10 sm:px-6">
    <Link href="/#group-buys" className="text-sm text-neutral-500">← 공구 목록</Link>
    {error ? <div role="alert" className="mt-8 border p-6"><p>{error}</p><button type="button" onClick={() => setRetry(value => value + 1)} className="mt-4 border px-4 py-2 text-sm">다시 시도</button></div>
      : !profile ? <p role="status" className="py-20 text-center text-sm">공구장 정보를 불러오는 중입니다.</p>
        : <>
          <section className="mt-7 border border-neutral-200 p-6 sm:p-8">
            <p className="text-xs font-semibold tracking-[0.14em] text-neutral-500">PUBLIC HOST PROFILE</p>
            <div className="mt-2 flex flex-wrap items-center justify-between gap-3"><h1 className="text-3xl font-semibold tracking-tight">{profile.nickname}</h1><FollowButton hostId={profile.id} /></div>
            <dl className="mt-5 grid gap-4 border-t pt-5 text-sm sm:grid-cols-2">
              <div><dt className="text-xs text-neutral-500">가입일</dt><dd className="mt-1">{formatDate(profile.joinedAt)}</dd></div>
              <div><dt className="text-xs text-neutral-500">개설 공구</dt><dd className="mt-1">{profile.groupBuyCount}개</dd></div>
            </dl>
            <div className="mt-6 rounded-2xl border border-border bg-secondary/30 p-5">
              <TrustGauge value={profile.trustScore ?? undefined} insufficientData={!profile.trustDataSufficient} />
              <dl className="mt-5 grid grid-cols-2 gap-3 text-sm sm:grid-cols-3">
                <div><dt className="text-xs text-muted-foreground">산정 완료 거래</dt><dd className="mt-1 font-semibold">{profile.completedTransactionCount}건</dd></div>
                <div><dt className="text-xs text-muted-foreground">공개 참여자 리뷰</dt><dd className="mt-1 font-semibold">{profile.publicReviewCount}건</dd></div>
                <div><dt className="text-xs text-muted-foreground">평균 리뷰 평점</dt><dd className="mt-1 font-semibold">{profile.averageReviewRating === null ? "리뷰 없음" : `${profile.averageReviewRating.toFixed(1)} / 5`}</dd></div>
              </dl>
              <details className="mt-5 border-t pt-4 text-sm"><summary className="cursor-pointer font-semibold text-brand-strong">신뢰도 산정 기준</summary><p className="mt-2 leading-6 text-muted-foreground">정상 완료 거래가 5건 이상일 때만 표시합니다. 배송 완료 시각이 확인되는 이행 기록 70%와 공개된 참여자 리뷰 품질 30%를 합산합니다. 공개 리뷰가 없으면 실제 배송 이행 기록만 사용하며, 취소·환불 주문은 귀책을 판단하지 않고 산정에서 제외합니다.</p></details>
            </div>
            <p className="mt-5 border-t pt-4 text-xs text-neutral-500">공개 가능한 프로필 정보와 공개 조건을 충족한 리뷰만 표시합니다.</p>
          </section>
          <section className="mt-9" aria-labelledby="public-reviews-heading">
            <div className="flex items-end justify-between border-b pb-3"><div><p className="text-xs font-semibold tracking-[0.12em] text-brand-strong">PUBLIC REVIEWS</p><h2 id="public-reviews-heading" className="mt-1 text-xl font-semibold">공개된 참여자 리뷰</h2></div><span className="text-xs text-muted-foreground">{profile.reviews.length}개</span></div>
            {profile.reviews.length === 0 ? <p className="mt-4 rounded-2xl border border-dashed p-8 text-center text-sm text-muted-foreground">아직 공개된 참여자 리뷰가 없습니다.</p> : <ul className="mt-4 grid gap-3 sm:grid-cols-2">{profile.reviews.map(review => <li key={review.id}><ReviewCard author={review.authorNickname} rating={review.rating} content={review.content || "작성 내용 없음"} date={formatDate(review.createdAt)} tags={[review.groupBuyTitle]} /></li>)}</ul>}
          </section>
          <section className="mt-9">
            <div className="flex items-end justify-between border-b pb-3">
              <div><p className="text-xs font-semibold tracking-[0.12em] text-neutral-500">PUBLIC GROUP BUYS</p><h2 className="mt-1 text-xl font-semibold">개설한 공구</h2></div>
              <span className="text-xs text-neutral-500">{profile.groupBuys.length}개</span>
            </div>
            {profile.groupBuys.length === 0 ? <p className="mt-4 border border-dashed p-8 text-center text-sm text-neutral-500">공개 중인 공구가 없습니다.</p>
              : <ul className="mt-4 grid gap-3 sm:grid-cols-2">
                {profile.groupBuys.map(group => <li key={group.id} className="border p-4">
                  <Link href={`/group-buys/${encodeURIComponent(group.id)}`} className="group block">
                    <div className="relative mb-4 flex aspect-[16/9] items-center justify-center overflow-hidden bg-neutral-100 text-neutral-400">
                      {group.coverImageUrl ? <Image src={group.coverImageUrl} alt={group.title} fill unoptimized className="object-cover" /> : <ImageIcon size={28} />}
                    </div>
                    <p className="text-[11px] text-neutral-500">{statusLabels[group.status]}</p>
                    <h3 className="mt-1 line-clamp-2 font-semibold group-hover:underline">{group.title}</h3>
                    <p className="mt-2 flex items-center justify-between text-xs text-neutral-500">
                      <span>모집 종료 {formatDate(group.recruitmentEndsAt)}</span><ArrowRight size={14} aria-hidden="true" />
                    </p>
                  </Link>
                </li>)}
              </ul>}
          </section>
        </>}
  </div></main>;
}
