"use client";

import { useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import Image from "next/image";
import { ArrowRight, Image as ImageIcon } from "lucide-react";
import SiteHeader from "@/components/SiteHeader";
import { backendMutation, backendUrl, getMemberSession } from "@/lib/backend-auth";
import { ExistingOrderCard } from "@/components/ExistingOrderCard";
import type { OrderResponse } from "@/lib/group-buy-api";
import { CategoryLabel } from "@/components/CategorySelector";
import { readGroups, formatDate, statusLabels, progressStatusLabels, type GroupDetail, type PublicProfile } from "@/lib/group-buy-api";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { AnnouncementPanel } from "@/components/AnnouncementPanel";
import { FavoriteButton } from "@/components/FavoriteButton";
import { FollowButton } from "@/components/FollowButton";
import { RecruitmentDeadline } from "@/components/RecruitmentDeadline";

export function GroupBuyDetail({ id }: { id: string }) {
  const router = useRouter();
  const [data, setData] = useState<GroupDetail | null>(null);
  const [profile, setProfile] = useState<PublicProfile | null>(null);
  const [error, setError] = useState("");
  const [profileError, setProfileError] = useState("");
  const [retry, setRetry] = useState(0);
  const [created, setCreated] = useState(false);
  const [quantities, setQuantities] = useState<Record<string, number>>({});
  const [existing, setExisting] = useState<OrderResponse | null>(null);
  const [ownError, setOwnError] = useState("");
  const [canReorder,setCanReorder]=useState(false);

  useEffect(() => {
    if (!data) return;
    const controller=new AbortController(); setExisting(null); setOwnError("");setCanReorder(false);
    fetch(`${backendUrl}/api/group-buys/${encodeURIComponent(id)}/my-order`, { credentials: "include", cache: "no-store", signal: controller.signal })
      .then(async response => {
        if (response.status===401 || response.status===204) return;
        if (!response.ok) throw new Error();
        const value=await response.json(); if (!controller.signal.aborted) setExisting(value);
        if(value.status==="CANCELLED"){
          const policy=await fetch(`${backendUrl}/api/group-buys/${encodeURIComponent(id)}/order-policy`,{credentials:"include",cache:"no-store",signal:controller.signal});
          if(!policy.ok)throw new Error();const result=await policy.json();if(!controller.signal.aborted)setCanReorder(result.canReorder===true);
        }
      }).catch(() => { if (!controller.signal.aborted) setOwnError("내 주문을 확인하지 못했습니다. 마이페이지 주문 목록에서 확인해 주세요."); });
    return () => controller.abort();
  }, [data,id]);

  useEffect(() => {
    if (sessionStorage.getItem("moagonggu:created") === id) {
      setCreated(true);
      sessionStorage.removeItem("moagonggu:created");
    }
  }, [id]);

  useEffect(() => {
    const controller = new AbortController();
    setError("");
    setData(null);
    setProfile(null);
    setProfileError("");
    if (!/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(id)) {
      setError("공구를 찾을 수 없습니다.");
      return () => controller.abort();
    }
    readGroups(`/${id}`, controller.signal).then(response => response.json()).then((value: GroupDetail) => {
      if (controller.signal.aborted) return;
      setData(value);
      setQuantities({});
      fetch(`${backendUrl}/api/profiles/${encodeURIComponent(value.leaderId)}`, {
        cache: "no-store",
        signal: controller.signal,
      }).then(async response => {
        if (!response.ok) throw new Error("공구장 프로필을 불러오지 못했습니다.");
        return response.json() as Promise<PublicProfile>;
      }).then(result => { if (!controller.signal.aborted) setProfile(result); })
        .catch(reason => {
          if (!controller.signal.aborted) setProfileError(reason instanceof Error ? reason.message : "공구장 프로필을 불러오지 못했습니다.");
        });
    }).catch(value => {
      if (!controller.signal.aborted) setError(value instanceof Error ? value.message : "공구 정보를 불러오지 못했습니다.");
    });
    return () => controller.abort();
  }, [id, retry]);

  useEffect(() => {
    if (!data) return;
    getMemberSession().then(session => {
      if (session.authenticated) return backendMutation(`/api/me/recent-group-views/${encodeURIComponent(id)}`);
    }).catch(() => undefined);
  }, [data, id]);

  const now = Date.now();
  const isRecruiting = !!data && data.groupBuy.status === "RECRUITING" && (!data.groupBuy.progressStatus || data.groupBuy.progressStatus === "RECRUITING")
    && now >= new Date(data.groupBuy.recruitmentStartsAt).getTime()
    && now < new Date(data.groupBuy.recruitmentEndsAt).getTime();
  const displayedStatus = !data ? "" : data.groupBuy.progressStatus
    ? progressStatusLabels[data.groupBuy.progressStatus]
    : data.groupBuy.status !== "RECRUITING"
    ? statusLabels[data.groupBuy.status]
    : now < new Date(data.groupBuy.recruitmentStartsAt).getTime()
      ? "모집 예정" : now >= new Date(data.groupBuy.recruitmentEndsAt).getTime() ? "모집 마감" : statusLabels.RECRUITING;
  const selectedItems = useMemo(() => data?.products.flatMap(product => {
    const quantity = quantities[product.id] || 0;
    return quantity > 0 ? [{ productId: product.id, quantity }] : [];
  }) ?? [], [data, quantities]);
  const total = data?.products.reduce((sum, product) => sum
    + product.unitPrice * (quantities[product.id] || 0), 0) ?? 0;

  function changeQuantity(productId: string, quantity: number, available: number) {
    setQuantities(current => ({ ...current, [productId]: Math.min(available, Math.max(0, quantity)) }));
  }
  function goToOrder() {
    if ((existing&&(existing.status!=="CANCELLED"||!canReorder)) || !isRecruiting || selectedItems.length === 0) return;
    const items = selectedItems.map(item => `${item.productId}:${item.quantity}`).join(",");
    router.push(`/group-buys/${encodeURIComponent(id)}/order?items=${encodeURIComponent(items)}`);
  }

  return <main className="min-h-screen bg-background"><SiteHeader active="browse" /><div className="mx-auto max-w-6xl px-4 py-8 pb-28 sm:px-6 sm:py-10 md:pb-10">
    {created && data && <p role="status" className="mb-6 rounded-xl border border-success/20 bg-success/10 p-4 text-sm text-success">공구 등록이 완료되었습니다.</p>}
    <Link href="/#group-buys" className="text-sm font-medium text-muted-foreground hover:text-foreground">← 공구 목록</Link>
    {error ? <div role="alert" className="mt-8"><p>{error}</p><Button onClick={() => setRetry(value => value + 1)} variant="outline" className="mt-4">다시 시도</Button></div>
      : !data ? <div role="status" aria-label="공구 정보를 불러오는 중입니다" className="mt-8 grid gap-8 md:grid-cols-2"><Skeleton className="aspect-square rounded-3xl"/><div className="space-y-4 py-4"><Skeleton className="h-7 w-24"/><Skeleton className="h-10 w-4/5"/><Skeleton className="h-24 w-full"/></div></div>
        : <article className="mt-6 grid gap-8 md:grid-cols-2">
          <div className="relative flex aspect-square overflow-hidden items-center justify-center rounded-3xl border border-border bg-muted text-muted-foreground shadow-sm md:sticky md:top-24 md:self-start">
            {data.groupBuy.coverImageUrl ? <Image src={data.groupBuy.coverImageUrl} alt={data.groupBuy.title} fill unoptimized sizes="(max-width: 768px) 100vw, 50vw" className="object-cover" />
              : <div className="text-center"><ImageIcon size={56} strokeWidth={1} className="mx-auto" /><p className="mt-4 text-sm">등록된 이미지가 없습니다.</p></div>}
          </div>
          <div className="min-w-0 rounded-3xl bg-card p-1 sm:p-3">
            <div className="flex flex-wrap items-center justify-between gap-3"><div className="flex flex-wrap items-center gap-3"><Badge variant={data.groupBuy.progressStatus === "SOLD_OUT" ? "outline" : isRecruiting ? "default" : "secondary"} className={data.groupBuy.progressStatus === "SOLD_OUT" ? "border-red-700 bg-red-700 text-white" : undefined}>{data.groupBuy.progressStatus === "SOLD_OUT" ? "품절 · " : ""}{displayedStatus}</Badge><RecruitmentDeadline group={data.groupBuy}/></div><FavoriteButton groupId={id} /></div>
            <h1 className="mt-5 break-words text-3xl font-bold tracking-tight sm:text-4xl">{data.groupBuy.title}</h1>
            <div className="mt-3"><CategoryLabel id={data.groupBuy.categoryId}/></div>
            {data.groupBuy.purchaseType && <div className="mt-3 flex flex-wrap items-center gap-2">
              <Badge variant="secondary">{data.groupBuy.purchaseType === "OVERSEAS" ? "해외직구" : "국내 구매"}</Badge>
              {data.groupBuy.purchaseCountry && <span className="min-w-0 break-words text-sm text-muted-foreground">구매 국가: {data.groupBuy.purchaseCountry}</span>}
            </div>}
            <p className="mt-5 whitespace-pre-wrap text-sm leading-7 text-muted-foreground">{data.groupBuy.description}</p>
            <dl className="my-6 grid gap-3 rounded-2xl bg-secondary/50 p-4 text-sm sm:grid-cols-2">
              <div><dt className="text-xs text-muted-foreground">모집 시작</dt><dd className="mt-1 font-medium">{formatDate(data.groupBuy.recruitmentStartsAt)}</dd></div>
              <div><dt className="text-xs text-muted-foreground">모집 종료 · 한국 시간</dt><dd className="mt-1 font-medium">{formatDate(data.groupBuy.recruitmentEndsAt)}</dd></div>
            </dl>

            <section aria-label="공구장 프로필" className="rounded-2xl border border-border bg-card p-5 shadow-sm">
              <div className="flex items-start justify-between gap-4">
                <div>
                  <p className="text-[11px] font-semibold tracking-[0.12em] text-brand-strong">GROUP BUY HOST</p>
                  <h2 className="mt-1 text-lg font-semibold">{profile?.nickname ?? (profileError ? "공구장 프로필 정보 없음" : "공구장 정보 확인 중")}</h2>
                  <p className="mt-2 text-xs text-muted-foreground">{profile ? `가입일 ${formatDate(profile.joinedAt)} · 개설 공구 ${profile.groupBuyCount}개` : "공개 가능한 공구장 정보만 표시합니다."}</p>
                  {profileError && <p role="status" className="mt-2 text-xs text-muted-foreground">{profileError}</p>}
                </div>
                <div className="flex shrink-0 flex-col gap-2"><FollowButton hostId={data.leaderId} /><Link href={`/profiles/${encodeURIComponent(data.leaderId)}`} className="inline-flex items-center justify-center gap-1 rounded-lg border border-border px-3 py-2 text-xs font-semibold hover:border-primary/50 hover:bg-accent">
                  공구장 프로필 <ArrowRight size={13} aria-hidden="true" />
                </Link></div>
              </div>
            </section>

            <AnnouncementPanel groupId={id} />

            <h2 className="mt-7 text-lg font-semibold">상품과 가격</h2>
            {existing && <ExistingOrderCard order={existing} />}
            {ownError && <p role="alert" className="mt-3 text-sm">{ownError} <Link href="/mypage/orders" className="underline">내 주문 목록</Link></p>}
            <ul id="order-products" className="mt-4 scroll-mt-24 space-y-3">
              {data.products.map(product => {
                const available = product.availableQuantity ?? Math.max(0, product.stockQuantity - product.reservedQuantity);
                const quantity = quantities[product.id] || 0;
                return <li key={product.id} className="rounded-2xl border border-border bg-card p-4 shadow-sm">
                  <div className="flex gap-4">
                    {product.imageUrl ? <Image src={product.imageUrl} alt={product.name} width={80} height={80} unoptimized className="h-20 w-20 shrink-0 rounded-lg object-cover" />
                      : <div className="flex h-20 w-20 shrink-0 items-center justify-center rounded-lg bg-muted text-muted-foreground"><ImageIcon size={24} /></div>}
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap justify-between gap-2"><h3 className="break-all font-medium">{product.name}</h3><strong className="min-w-0 break-all">{product.unitPrice.toLocaleString("ko-KR", { maximumFractionDigits: 2 })}원</strong></div>
                      <div className="mt-2 flex flex-wrap items-center gap-2">
                        <Badge variant="outline" className={available === 0 ? "border-red-700 bg-red-700 text-white" : undefined}>{available === 0 ? "품절 · " : ""}모집 가능 {available}개 · 입금 확정 {product.confirmedQuantity ?? 0}개</Badge>
                        {product.slotCode && <Badge variant="secondary">분철 슬롯 {product.slotCode}</Badge>}
                      </div>
                      {product.description && <p className="mt-2 text-sm text-muted-foreground">{product.description}</p>}
                    </div>
                  </div>
                  <div className="mt-4 grid min-w-0 grid-cols-[minmax(0,1fr)_auto] items-center gap-3 border-t pt-3">
                    <span className="text-xs text-muted-foreground">상품 금액</span>
                    <div className="col-start-2 row-start-1 grid shrink-0 grid-cols-[32px_40px_32px] items-center gap-2">
                      <button type="button" aria-label={`${product.name} 수량 감소`} disabled={!isRecruiting || available === 0 || quantity === 0} onClick={() => changeQuantity(product.id, quantity - 1, available)} className="h-8 w-8 rounded-lg border border-input bg-card hover:bg-accent disabled:opacity-30">−</button>
                      <span className="min-w-5 text-center text-sm" aria-label={`${product.name} 선택 수량`}>{quantity}</span>
                      <button type="button" aria-label={`${product.name} 수량 증가`} disabled={!isRecruiting || available === 0 || quantity >= available} onClick={() => changeQuantity(product.id, quantity + 1, available)} className="h-8 w-8 rounded-lg border border-input bg-card hover:bg-accent disabled:opacity-30">+</button>
                    </div>
                    <strong className="col-span-2 min-w-0 break-all text-right text-sm">{(product.unitPrice * quantity).toLocaleString("ko-KR")}원</strong>
                  </div>
                </li>;
              })}
            </ul>
            <div className="mt-5 flex items-center justify-between rounded-2xl bg-secondary/60 px-5 py-4">
              <span className="text-sm font-semibold">선택 상품 합계</span>
              <strong className="text-lg">{total.toLocaleString("ko-KR")}원</strong>
            </div>
            <Button type="button" size="lg" disabled={!!existing&&(existing.status!=="CANCELLED"||!canReorder) || !isRecruiting || selectedItems.length === 0} onClick={goToOrder} className="mt-5 w-full md:static fixed inset-x-4 bottom-4 z-20 w-auto shadow-lg md:w-full md:shadow-none">
              주문서 작성하기
            </Button>
            {!isRecruiting && <p className="mt-3 text-center text-xs text-muted-foreground">모집 기간이 아니거나 모집이 마감되었습니다.</p>}
          </div>
        </article>}
  </div></main>;
}
