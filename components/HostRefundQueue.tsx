"use client";
import { useEffect,useState } from "react";
import Link from "next/link";
import { backendUrl } from "@/lib/backend-auth";
import { refundLabels,type RefundSummary } from "@/lib/refunds-api";
export function HostRefundQueue({groupId}:{groupId:string}){
  const [requests,setRequests]=useState<RefundSummary[]|null>(null);const [error,setError]=useState(false);const [retry,setRetry]=useState(0);
  useEffect(()=>{const controller=new AbortController();setRequests(null);setError(false);fetch(`${backendUrl}/api/me/group-buys/${groupId}/refunds`,{credentials:"include",cache:"no-store",signal:controller.signal}).then(async response=>{if(!response.ok)throw new Error();const value=await response.json();if(!controller.signal.aborted)setRequests(value);}).catch(()=>{if(!controller.signal.aborted)setError(true);});return()=>controller.abort();},[groupId,retry]);
  return <section className="mb-6 rounded-xl border bg-white p-5"><div className="flex flex-wrap items-center justify-between gap-3"><h2 className="font-semibold">환불 요청 · {requests?requests.filter(item=>item.status==="REQUESTED"||item.status==="REVIEWING").length:error?"조회 실패":"조회 중"}</h2><button className="text-xs underline" type="button" onClick={()=>setRetry(value=>value+1)}>환불 목록 새로고침</button></div>{error&&<p role="alert" className="mt-3 text-sm">환불 목록을 조회하지 못했습니다.</p>}{requests&&<ul className="mt-3 space-y-2">{requests.map(item=><li key={item.orderId} className="flex min-w-0 flex-wrap items-center justify-between gap-2 border-t pt-3 text-sm"><span>{item.participantNickname} · {refundLabels[item.status]}</span><Link className="break-all underline" href={`/mypage/hosted/${groupId}/orders/${item.orderId}`}>주문 상세·환불 처리</Link></li>)}{requests.length===0&&<li className="text-xs text-neutral-600">환불 요청이 없습니다.</li>}</ul>}</section>;
}
