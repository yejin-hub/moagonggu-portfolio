"use client";
import { useEffect,useState } from "react";
import Link from "next/link";
import { backendUrl } from "@/lib/backend-auth";
export function ReorderLink({groupId}:{groupId:string}){
  const [allowed,setAllowed]=useState<boolean|null>(null);const [failed,setFailed]=useState(false);
  useEffect(()=>{const controller=new AbortController();setAllowed(null);setFailed(false);fetch(`${backendUrl}/api/group-buys/${encodeURIComponent(groupId)}/order-policy`,{credentials:"include",cache:"no-store",signal:controller.signal}).then(async response=>{if(!response.ok)throw new Error();const value=await response.json();if(!controller.signal.aborted)setAllowed(value.canReorder===true);}).catch(()=>{if(!controller.signal.aborted)setFailed(true);});return()=>controller.abort();},[groupId]);
  return <div className="mt-4 text-sm leading-6"><p>이전 취소 기록은 보존됩니다. 새 주문은 새 주문번호와 당시 가격·입금 기한으로 접수됩니다.</p>{allowed?<Link href={`/group-buys/${encodeURIComponent(groupId)}#order-products`} className="mt-3 inline-flex rounded-lg bg-black px-4 py-3 font-semibold text-white">다시 주문하기</Link>:<p className="mt-2 text-neutral-600">{failed?"재주문 가능 여부를 확인하지 못했습니다. 공구 상세에서 다시 확인해 주세요.":allowed===null?"재주문 가능 여부 확인 중…":"현재 활성 주문이 있거나 모집·재고·계좌 조건을 충족하지 않아 재주문할 수 없습니다."}</p>}</div>;
}
