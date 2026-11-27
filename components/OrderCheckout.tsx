"use client";

import { type FormEvent, useEffect, useMemo, useRef, useState } from "react";
import { TradeWarning } from "@/components/PaymentNotice";
import Link from "next/link";
import Image from "next/image";
import { useRouter } from "next/navigation";
import { backendUrl, getMemberSession, type MemberSession } from "@/lib/backend-auth";
import { createGroupBuyOrder, formatDate, type GroupDetail, type OrderItemRequest } from "@/lib/group-buy-api";
import SiteHeader from "@/components/SiteHeader";
import { ExistingOrderCard } from "@/components/ExistingOrderCard";
import type { OrderResponse } from "@/lib/group-buy-api";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";

type SelectionParse = { valid: true; items: OrderItemRequest[] } | { valid: false; items: [] };

function parseSelection(value: string): SelectionParse {
  if (!value || value.length > 4000) return { valid: false, items: [] };
  const items: OrderItemRequest[] = [];
  for (const part of value.split(",")) {
    const match = /^([0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}):([1-9]\d*)$/i.exec(part);
    if (!match) return { valid: false, items: [] };
    const quantity = Number(match[2]);
    if (!Number.isSafeInteger(quantity)) return { valid: false, items: [] };
    items.push({ productId: match[1], quantity });
  }
  return items.length ? { valid: true, items } : { valid: false, items: [] };
}

export function OrderCheckout({ groupBuyId, selection }: { groupBuyId: string; selection: string }) {
  const router = useRouter();
  const parsed = useMemo(() => parseSelection(selection), [selection]);
  const [group, setGroup] = useState<GroupDetail | null>(null);
  const [member, setMember] = useState<MemberSession | null>(null);
  const [loadError, setLoadError] = useState("");
  const [error, setError] = useState("");
  const [retry, setRetry] = useState(0);
  const [confirming, setConfirming] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [policy, setPolicy] = useState<{ acceptingOrders: boolean; paymentHours: number } | null>(null);
  const [existing, setExisting] = useState<OrderResponse | null>(null);
  const [checkedExisting, setCheckedExisting] = useState(false);
  const attempt=useRef<{key:string;payload:string}|null>(null);

  useEffect(() => {
    const controller = new AbortController();
    setLoadError("");
    setCheckedExisting(false); setExisting(null);
    Promise.all([
      fetch(`${backendUrl}/api/group-buys/${encodeURIComponent(groupBuyId)}`, { cache: "no-store", signal: controller.signal }),
      getMemberSession(),
    ]).then(async ([response, session]) => {
      if (!response.ok) throw new Error("공구 정보를 불러오지 못했습니다.");
      const value = await response.json() as GroupDetail;
      if (controller.signal.aborted) return;
      setGroup(value);
      setMember(session);
      if (session.authenticated) {
        const existingResponse = await fetch(`${backendUrl}/api/group-buys/${encodeURIComponent(groupBuyId)}/my-order`, { credentials: "include", cache: "no-store", signal: controller.signal });
        if (!existingResponse.ok) throw new Error("기존 주문을 확인하지 못했습니다. 내 주문 목록에서 확인하거나 다시 시도해 주세요.");
        if (existingResponse.status !== 204) {
          const order = await existingResponse.json() as OrderResponse;
          if (!controller.signal.aborted) { setExisting(order); setCheckedExisting(true); }
          if(order.status!=="CANCELLED"||!parsed.valid)return;
        }
        if (!parsed.valid) throw new Error("상품 선택 정보가 올바르지 않습니다. 공구 상세에서 다시 선택해 주세요.");
        const policyResponse = await fetch(`${backendUrl}/api/group-buys/${encodeURIComponent(groupBuyId)}/order-policy`, { credentials: "include", cache: "no-store", signal: controller.signal });
        if (!policyResponse.ok) throw new Error("입금 정책을 불러오지 못했습니다.");
        const policyValue = await policyResponse.json();
        if (!controller.signal.aborted) setPolicy(policyValue);
      }
      if (!controller.signal.aborted) setCheckedExisting(true);
      const products = new Map(value.products.map(product => [product.id, product]));
      if (parsed.valid && parsed.items.some(item => {
        const product = products.get(item.productId);
        return !product || item.quantity > product.stockQuantity - product.reservedQuantity;
      })) {
        setError("선택한 수량이 최신 잔여 재고보다 많습니다. 공구 상세에서 수량을 다시 선택해 주세요.");
      }
    }).catch(value => {
      if (!controller.signal.aborted) setLoadError(value instanceof Error ? value.message : "주문 정보를 불러오지 못했습니다.");
    });
    return () => controller.abort();
  }, [groupBuyId, parsed, retry]);

  const chosen = group?.products.flatMap(product => {
    const selectionItem = parsed.valid ? parsed.items.find(item => item.productId === product.id) : undefined;
    return selectionItem ? [{ product, quantity: selectionItem.quantity }] : [];
  }) ?? [];
  const total = chosen.reduce((sum, item) => sum + item.product.unitPrice * item.quantity, 0);
  const selectionValid = parsed.valid && group !== null && parsed.items.length === chosen.length;
  const recruitmentOpen = !!policy?.acceptingOrders && !!group && group.groupBuy.status === "RECRUITING"
    && Date.now() >= new Date(group.groupBuy.recruitmentStartsAt).getTime()
    && Date.now() < new Date(group.groupBuy.recruitmentEndsAt).getTime();
  const stockAvailable = selectionValid && chosen.every(({ product, quantity }) => quantity <= product.stockQuantity - product.reservedQuantity);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting || (existing&&existing.status!=="CANCELLED") || !checkedExisting || !parsed.valid || !group || !member?.authenticated || !recruitmentOpen || chosen.length === 0 || !stockAvailable) return;
    if (!confirming) { setConfirming(true); return; }
    setSubmitting(true);
    setError("");
    try {
      const payload=JSON.stringify({groupBuyId,items:parsed.items});
      if(!attempt.current||attempt.current.payload!==payload)attempt.current={key:crypto.randomUUID(),payload};
      const response = await createGroupBuyOrder(groupBuyId, parsed.items,attempt.current.key);
      if (response.ok) {
        const order = await response.json() as { id: string };
        router.push(`/mypage/orders/${encodeURIComponent(order.id)}?completed=1`);
        return;
      }
      if (response.status === 401) throw new Error("로그인 세션이 만료되었습니다. 다시 로그인해 주세요.");
      if (response.status === 403) throw new Error("요청 보안 토큰(CSRF)을 확인하지 못했습니다. 페이지를 새로고침한 뒤 다시 시도해 주세요.");
      if (response.status === 409) {
        let detail = "공구 모집 상태 또는 재고가 변경되었습니다. 최신 정보를 확인해 주세요.";
        try {
          const payload = await response.json() as { detail?: string; availableQuantity?: number };
          if (typeof payload.availableQuantity === "number") detail = `재고가 부족합니다. 현재 남은 수량은 ${payload.availableQuantity}개입니다.`;
          else if (payload.detail) detail = payload.detail;
        } catch {
          detail = "공구 모집 상태 또는 재고가 변경되었습니다. 최신 정보를 확인해 주세요.";
        }
        const own = await fetch(`${backendUrl}/api/group-buys/${encodeURIComponent(groupBuyId)}/my-order`, { credentials: "include", cache: "no-store" });
        if (own.ok && own.status !== 204) { setExisting(await own.json()); return; }
        setError(detail);
        setRetry(value => value + 1);
        return;
      }
      if (response.status === 400) throw new Error("상품 선택 정보를 확인해 주세요.");
      throw new Error("주문 접수에 실패했습니다. 잠시 후 다시 시도해 주세요.");
    } catch (value) {
      setError(value instanceof Error ? value.message : "주문 접수 중 연결 오류가 발생했습니다.");
    } finally {
      setSubmitting(false);
    }
  }

  return <main className="min-h-screen bg-background"><SiteHeader active="mypage" /><div className="mx-auto max-w-3xl px-4 py-8 sm:px-6 sm:py-10">
    <Link href={`/group-buys/${encodeURIComponent(groupBuyId)}`} className="text-sm font-medium text-muted-foreground hover:text-foreground">← 공구 상세</Link>
    <p className="mt-6 text-xs font-bold tracking-widest text-brand-strong">ORDER CHECKOUT</p>
    <h1 className="mt-2 text-3xl font-bold tracking-tight">선택한 상품을 확인해 주세요</h1>
    <p className="mt-3 text-sm leading-6 text-muted-foreground">주문 접수 전 상품 금액과 입금 안내를 한 번 더 확인합니다.</p>
    {loadError ? <div role="alert" className="mt-6 border p-5"><p>{loadError}</p><Link className="mt-3 inline-block underline" href={`/group-buys/${encodeURIComponent(groupBuyId)}`}>공구 상세로 돌아가기</Link></div>
      : !group || !member ? <div role="status" aria-label="주문 정보를 불러오는 중입니다" className="mt-8 space-y-4"><Skeleton className="h-40 w-full"/><Skeleton className="h-56 w-full"/></div>
        : !member.authenticated ? <Card className="mt-6"><CardContent className="p-6"><p className="font-semibold">주문하려면 로그인이 필요합니다.</p><Button asChild className="mt-4"><Link href={`/auth/login?returnTo=${encodeURIComponent(`/group-buys/${groupBuyId}/order?items=${selection}`)}`}>로그인하기</Link></Button></CardContent></Card>
          : !checkedExisting ? <p role="status" className="py-12 text-sm">기존 주문을 확인하고 있습니다.</p>
            : existing && (existing.status!=="CANCELLED"||!parsed.valid||!policy?.acceptingOrders) ? <ExistingOrderCard order={existing} /> : <>
            {existing?.status==="CANCELLED"&&<p className="mt-4 rounded-xl border border-warning/30 bg-warning/10 p-4 text-sm">이전 취소 이력은 유지하며 새로운 주문으로 접수합니다.</p>}
            <section className="mt-6 rounded-2xl border border-border bg-card p-5 shadow-sm sm:p-6">
              <p className="text-xs font-semibold text-brand-strong">선택 공구</p>
              <h2 className="mt-1 text-xl font-bold">{group.groupBuy.title}</h2>
              <p className="mt-1 text-xs text-muted-foreground">모집 종료 {formatDate(group.groupBuy.recruitmentEndsAt)}</p>
              {policy && <p className="mt-3 rounded-xl bg-secondary/60 p-3 text-sm">{policy.acceptingOrders ? `무통장입금 · 주문 접수 후 ${policy.paymentHours}시간 이내 입금` : "공구장이 입금 계좌를 설정하지 않아 주문할 수 없습니다."}</p>}
              {chosen.length === 0 ? <p role="alert" className="mt-4 text-sm">선택 상품을 확인할 수 없습니다. 공구 상세에서 다시 선택해 주세요.</p> :
                <ul className="mt-5 divide-y border-y">
                  {chosen.map(({ product, quantity }) => <li key={product.id} className="grid min-w-0 grid-cols-[64px_minmax(0,1fr)] items-center gap-3 py-4 sm:grid-cols-[64px_minmax(0,1fr)_minmax(0,auto)]">
                    {product.imageUrl ? <Image src={product.imageUrl} alt={product.name} width={64} height={64} unoptimized className="h-16 w-16 rounded-xl object-cover" /> : <div className="h-16 w-16 rounded-xl bg-muted" />}
                    <div className="min-w-0 flex-1">
                      <h3 className="break-words text-sm font-medium">{product.name}</h3>
                      <p className="mt-1 text-xs text-muted-foreground">{product.unitPrice.toLocaleString("ko-KR")}원 × {quantity}개</p>
                      <p className={`mt-1 text-xs ${product.stockQuantity - product.reservedQuantity < quantity ? "font-semibold text-warning" : "text-muted-foreground"}`}>
                        현재 남은 수량 {Math.max(0, product.stockQuantity - product.reservedQuantity)}개
                      </p>
                    </div>
                    <strong className="col-start-2 min-w-0 break-all text-sm sm:col-start-3">{(product.unitPrice * quantity).toLocaleString("ko-KR")}원</strong>
                  </li>)}
                </ul>}
              <div className="mt-4 flex justify-between rounded-xl bg-secondary/60 p-4 text-sm"><span>최종 상품 금액</span><strong className="text-lg">{total.toLocaleString("ko-KR")}원</strong></div>
              <p className="mt-2 text-xs text-muted-foreground">배송비는 현재 정해지지 않아 상품 금액에 포함하지 않습니다.</p>
            </section>

            <form onSubmit={submit} className="mt-7">
              <h2 className="text-lg font-semibold">1차금 주문</h2>
              <p className="mt-2 text-sm leading-6 text-muted-foreground">지금은 상품 금액만 주문합니다. 배송 방법과 수령 정보는 공구 국내 입고 후 이 주문 상세에서 제출할 수 있습니다.</p>
              {error && <p role="alert" className="mt-4 border border-neutral-300 bg-neutral-50 p-3 text-sm">{error}</p>}
              {!stockAvailable && <p role="alert" className="mt-4 text-sm">선택 수량이 현재 잔여 재고를 초과합니다. <Link className="underline" href={`/group-buys/${encodeURIComponent(groupBuyId)}`}>공구 상세에서 다시 선택해 주세요.</Link></p>}
              {!recruitmentOpen && <p role="alert" className="mt-4 text-sm">모집 기간이 아니거나 모집이 마감되었습니다.</p>}
              {confirming && <div className="mt-5 rounded-2xl border-2 border-primary bg-primary/5 p-5">
                <h3 className="font-semibold">주문 내용을 확인해 주세요</h3>
                <p className="mt-2 text-xs leading-6">입금 기한은 접수 후 {policy?.paymentHours}시간입니다. 접수 후 입금 안내에서 정확한 기한을 확인하세요.</p>
                <TradeWarning leaderId={group.leaderId} />
                <p className="mt-2 text-sm font-semibold">상품 금액 {total.toLocaleString("ko-KR")}원 · 결제는 진행되지 않습니다.</p>
                <Button type="submit" size="lg" disabled={submitting || !recruitmentOpen || chosen.length === 0 || !stockAvailable} className="mt-4 w-full">
                  {submitting ? "주문 접수 중..." : "확인하고 주문 접수하기"}
                </Button>
              </div>}
              {!confirming && <Button type="button" size="lg" onClick={() => { setError(""); setConfirming(true); }} disabled={!recruitmentOpen || chosen.length === 0 || !stockAvailable} className="mt-5 w-full">주문 내용 확인</Button>}
            </form>
          </>}
  </div></main>;
}
