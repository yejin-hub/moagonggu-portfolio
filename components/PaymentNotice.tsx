"use client";
import Link from "next/link";
import { useState } from "react";
import { formatDate, type OrderResponse } from "@/lib/group-buy-api";
export function TradeWarning({ leaderId }: { leaderId: string }) {
  return <aside className="mt-4 border bg-neutral-50 p-4 text-xs leading-6"><p>개인 간 공동구매는 거래 위험이 있을 수 있습니다. 입금 전 공구장 정보와 계좌 정보를 확인하세요. 피해 신고 이력 조회만으로 거래 안전이 보장되지는 않습니다.</p><Link className="mr-4 underline" href={`/profiles/${encodeURIComponent(leaderId)}`}>공구장 공개 프로필</Link><a className="underline" href="https://thecheat.co.kr/" target="_blank" rel="noopener noreferrer">더치트에서 직접 조회</a></aside>;
}
export function PaymentNotice({ order }: { order: OrderResponse }) {
  const [message, setMessage] = useState("");
  if(order.status==="CANCELLED")return null;
  return <section className="border-y py-5 text-sm"><h2 className="font-semibold">무통장입금 안내</h2>
    {order.payment ? <>{order.status!=="PENDING"&&<p className="mt-3 font-semibold">입금 확인된 주문입니다. 추가 입금하지 마세요.</p>}<dl className="mt-3 grid min-w-0 gap-2"><div>은행 · {order.payment.bankName}</div><div className="break-all">계좌번호 · {order.payment.accountNumber}</div><div>예금주 · {order.payment.accountHolder}</div><div className="break-all">입금 금액 · {order.totalAmount.toLocaleString("ko-KR")}원</div><div>입금 기한 · {formatDate(order.payment.deadline)}</div></dl>{order.status==="PENDING"&&<button type="button" className="mt-3 border px-3 py-2" onClick={async () => { try { await navigator.clipboard.writeText(order.payment!.accountNumber); setMessage("계좌번호를 복사했습니다."); } catch { setMessage("복사하지 못했습니다. 계좌번호를 직접 선택해 주세요."); } }}>계좌번호 복사</button>}<p role="status" className="mt-2 text-xs">{message}</p></> : <p className="mt-3">기존 주문에는 입금 계좌·기한 기록이 없습니다. 공구장에게 안내를 요청하세요.</p>}
    <p className="mt-3 text-xs leading-6">공구장이 수동으로 입금을 확인합니다. 자동 송금·입금 확인은 제공하지 않습니다. 취소되었거나 기한이 지난 주문에는 입금하지 마세요. 이미 입금했거나 늦게 입금한 경우 공구장과 환불·처리를 직접 협의해야 하며 자동 환불되지 않습니다.</p><TradeWarning leaderId={order.leaderId} /></section>;
}
