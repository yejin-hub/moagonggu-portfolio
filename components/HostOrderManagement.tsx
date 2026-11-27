"use client";
import { useEffect, useState } from "react";
import Link from "next/link";
import { backendMutation, backendUrl } from "@/lib/backend-auth";
import { formatDate, progressStatusLabels, type OrderResponse } from "@/lib/group-buy-api";
import { OrderThumbnail } from "@/components/OrderThumbnail";
import { OrderStatusBadge, orderStatusLabels } from "@/components/OrderStatusBadge";
import { LeaderOrderCancellation } from "@/components/LeaderOrderCancellation";
import { CancellationDetails } from "@/components/CancellationDetails";
import { HostRefundQueue } from "@/components/HostRefundQueue";
export function HostOrderManagement({ groupId }: { groupId: string }) {
  const [orders,setOrders]=useState<OrderResponse[]>([]);
  const [status,setStatus]=useState("");
  const [loading,setLoading]=useState(true);
  const [error,setError]=useState("");
  const [retry,setRetry]=useState(0);
  const [busy,setBusy]=useState(false);
  useEffect(() => {
    const controller=new AbortController();setLoading(true);setError("");setOrders([]);
    fetch(`${backendUrl}/api/me/group-buys/${encodeURIComponent(groupId)}/orders`,{credentials:"include",cache:"no-store",signal:controller.signal}).then(async response => {
      if(!response.ok) throw new Error(response.status===403 ? "이 공구의 공구장만 주문을 볼 수 있습니다." : "주문 목록을 불러오지 못했습니다. 로그인과 서버 마이그레이션 상태를 확인해 주세요.");
      const value=await response.json();if(!controller.signal.aborted) setOrders(value);
    }).catch(failure => {if(!controller.signal.aborted)setError(failure.message);}).finally(()=>{if(!controller.signal.aborted)setLoading(false);});
    return()=>controller.abort();
  },[groupId,retry]);
  function updated(order:OrderResponse) {setOrders(current=>current.map(item=>item.id===order.id?order:item));}
  const visible=orders.filter(order=>!status||order.status===status)
    .sort((left,right)=>Number(right.status==="PENDING")-Number(left.status==="PENDING"));
  return <section className="min-w-0"><div className="mb-5 flex flex-wrap items-center justify-between gap-3"><div><h2 className="text-xl font-semibold">{orders[0]?.groupBuyTitle || "공구 주문 관리"}</h2><p className="mt-2 text-sm text-neutral-600">주문·취소 이력을 모두 표시합니다. 국내 입고, 2차금 정산 및 배송 처리를 아래에서 관리합니다.</p></div><div className="flex flex-wrap gap-2"><Link className="rounded-lg border bg-white px-4 py-2 text-sm" href={`/mypage/hosted/${groupId}/bank`}>입금 계좌 설정</Link><Link className="rounded-lg border bg-white px-4 py-2 text-sm" href={`/group-buys/${groupId}/edit`}>재고·기간 수정</Link><button type="button" className="rounded-lg border bg-white px-4 py-2 text-sm" onClick={()=>setRetry(value=>value+1)}>새로고침</button></div></div>
    {orders[0]?.groupProgressStatus && <p className="mb-4 text-sm font-semibold">공구 상태 · {progressStatusLabels[orders[0].groupProgressStatus]}</p>}
    {orders[0]?.groupProgressStatus === "FAILED" && <p className="mb-4 rounded-xl border p-4 text-sm">모집 무산: 입금 확인 주문의 환불 필요 여부를 확인하고 기존 수동 환불 절차로 처리하세요. 미확인 주문의 실제 송금 여부는 은행 내역에서 별도로 확인하세요.</p>}
    <div className="mb-5 rounded-xl border bg-white p-4 text-xs leading-6 text-neutral-600">입금 확인은 공구장이 은행 내역을 직접 확인한 뒤 수동 처리합니다. 기한 없는 기존 주문도 미입금 상태라면 취소할 수 있습니다. 입금 후 취소·확인 취소·오입금 환불은 별도 협의가 필요합니다.</div>
    <HostRefundQueue groupId={groupId}/><nav aria-label="주문 상태 필터" className="mb-5 flex flex-wrap gap-2">{[["","전체"],...Object.entries(orderStatusLabels)].map(([value,label])=><button key={value} type="button" aria-pressed={status===value} onClick={()=>setStatus(value)} className={`rounded-full border px-4 py-2 text-sm ${status===value?"border-black bg-black text-white":"bg-white"}`}>{label} {!loading&&!error ? (value?orders.filter(order=>order.status===value).length:orders.length):""}</button>)}</nav>
    {loading?<p role="status" className="rounded-xl border bg-white p-12 text-center">주문을 불러오는 중입니다.</p>:error?<p role="alert" className="rounded-xl border bg-white p-6">{error}</p>:visible.length===0?<p className="rounded-xl border bg-white p-12 text-center text-sm text-neutral-600">해당 상태의 주문이 없습니다.</p>:<ul className="space-y-4">{visible.map(order=><li key={order.id} className="min-w-0 rounded-2xl border border-neutral-200 bg-white p-5 sm:p-6"><div className="grid min-w-0 gap-5 lg:grid-cols-[minmax(0,1fr)_minmax(180px,.45fr)]"><div className="min-w-0"><div className="flex flex-wrap items-center gap-3"><h3 className="font-semibold">{order.participantNickname || "주문자"}</h3><OrderStatusBadge status={order.status}/></div><p className="mt-3 break-all font-mono text-xs text-neutral-600">{order.id}</p><p className="mt-1 text-xs text-neutral-600">{formatDate(order.createdAt)}</p><ul className="mt-4 space-y-3">{order.items.map(item=><li key={item.productId} className="flex min-w-0 items-center gap-3"><OrderThumbnail src={item.imageUrl} name={item.name}/><p className="min-w-0 break-words text-sm">{item.name} · {item.quantity}개</p></li>)}</ul></div><div className="min-w-0 lg:text-right"><p className="break-all text-xl font-semibold">{order.totalAmount.toLocaleString("ko-KR")}원</p><p className="mt-2 text-xs text-neutral-600">입금 기한 · {order.payment?formatDate(order.payment.deadline):"기존 주문: 기한 없음"}</p><Link href={`/mypage/hosted/${groupId}/orders/${order.id}`} className="mt-4 inline-flex rounded-lg border px-4 py-2 text-sm font-semibold">주문 상세</Link><div className="mt-2 flex flex-wrap gap-2 lg:justify-end">{order.status==="PENDING"&&order.payment&&<button type="button" disabled={busy||Date.now()>=Date.parse(order.payment.deadline)} className="mt-2 rounded-lg bg-black px-3 py-2 text-sm text-white disabled:opacity-40" onClick={async()=>{
      if(!window.confirm("은행 내역에서 해당 주문의 실제 입금을 확인했습니까? 확인 취소는 지원하지 않습니다."))return;
      setBusy(true);try{const response=await backendMutation(`/api/me/orders/${order.id}/confirm-payment`,{});if(!response.ok)throw new Error();updated(await response.json());}catch{setError("처리할 수 없는 주문입니다. 기한과 최신 상태를 새로 확인해 주세요.");}finally{setBusy(false);}
    }}>입금 확인</button>}<LeaderOrderCancellation order={order} onCancelled={updated}/></div></div></div><CancellationDetails order={order}/></li>)}</ul>}
  </section>;
}
