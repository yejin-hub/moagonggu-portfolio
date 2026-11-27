"use client";
import { useEffect,useState } from "react";
import Link from "next/link";
import Image from "next/image";
import { backendUrl,deleteGroupBuy,getMemberSession,type MemberSession } from "@/lib/backend-auth";
import { type OrderResponse,formatDate,statusLabels,progressStatusLabels,type PublicProfile,type PublishedReview,type ReviewStatus } from "@/lib/group-buy-api";
import { OrderStatusBadge,orderStatusLabels } from "@/components/OrderStatusBadge";
import { ReviewCard } from "@/components/ui/review-card";
import { TrustGauge } from "@/components/ui/trust-gauge";
import { UserRound } from "lucide-react";
type Hosted={id:string;title:string;description:string|null;status:keyof typeof statusLabels;progressStatus?:keyof typeof progressStatusLabels;recruitmentEndsAt:string;coverImageUrl?:string|null;productCount:number;orderCount:number;pendingOrderCount:number};
type ReceivedReview=PublishedReview&{groupBuyTitle:string};
type Data={session:MemberSession|null;created:Hosted[];orders:OrderResponse[];profile:PublicProfile|null;receivedReviews:ReceivedReview[];reviewsError:string|null;profileError:string|null;loading:boolean;error:string|null;ordersError?:string|null;createdError?:string|null};
const initial:Data={session:null,created:[],orders:[],profile:null,receivedReviews:[],reviewsError:null,profileError:null,loading:true,error:null};
export function MyPageData({view="dashboard"}:{view?:"dashboard"|"orders"|"hosted"}={}) {
  const [data,setData]=useState(initial);const [deletingId,setDeletingId]=useState<string|null>(null);const [deleteError,setDeleteError]=useState("");
  const [filter,setFilter]=useState("");const [groupFilter,setGroupFilter]=useState("");const [retry,setRetry]=useState(0);
  useEffect(()=>{let active=true;setData(initial);async function load(){try{const session=await getMemberSession();if(!session.authenticated){if(active)setData({...initial,session,loading:false});return;}
    async function read<T>(path:string):Promise<T>{const response=await fetch(`${backendUrl}${path}`,{credentials:"include",cache:"no-store"});if(!response.ok)throw new Error();return response.json();}
    const profileRequest=view==="dashboard"
      ? read<PublicProfile>(`/api/profiles/${encodeURIComponent(session.user!.id)}`)
      : Promise.resolve(null);
    const [created,orders,profile]=await Promise.allSettled([
      view==="orders"?Promise.resolve([] as Hosted[]):read<Hosted[]>("/api/me/group-buys/created"),
      view==="hosted"?Promise.resolve([] as OrderResponse[]):read<OrderResponse[]>("/api/me/orders"),
      profileRequest,
    ]);
    let receivedReviews:ReceivedReview[]=[];
    let reviewsError:string|null=null;
    if(view==="dashboard"&&orders.status==="fulfilled"){
      const reviewResults=await Promise.allSettled(orders.value.filter(order=>order.status==="COMPLETED").map(async order=>{
        const response=await fetch(`${backendUrl}/api/me/orders/${encodeURIComponent(order.id)}/reviews`,{credentials:"include",cache:"no-store"});
        if(response.status===409)return [];
        if(!response.ok)throw new Error();
        const status=await response.json() as ReviewStatus;
        return status.myDirection==="PARTICIPANT_TO_LEADER"
          ? status.publishedReviews.filter(review=>review.direction==="LEADER_TO_PARTICIPANT")
            .map(review=>({...review,groupBuyTitle:order.groupBuyTitle}))
          : [];
      }));
      receivedReviews=reviewResults.flatMap(result=>result.status==="fulfilled"?result.value:[]);
      receivedReviews.sort((left,right)=>right.createdAt.localeCompare(left.createdAt));
      if(reviewResults.some(result=>result.status==="rejected"))reviewsError="일부 주문의 공개 후기를 불러오지 못했습니다.";
    }else if(view==="dashboard")reviewsError="참여 주문을 확인할 수 없어 받은 후기를 모두 불러오지 못했습니다.";
    if(active)setData({
      session,created:created.status==="fulfilled"?created.value:[],orders:orders.status==="fulfilled"?orders.value:[],
      profile:profile.status==="fulfilled"?profile.value:null,receivedReviews,reviewsError,
      profileError:view==="dashboard"&&profile.status==="rejected"?"프로필 신뢰도와 공구장 후기를 불러오지 못했습니다.":null,
      loading:false,error:null,
      createdError:created.status==="rejected"?"개설 공구를 불러오지 못했습니다.":null,
      ordersError:orders.status==="rejected"?"주문 조회에 실패했습니다. 잠시 후 다시 조회해 주세요.":null,
    });
  }catch{if(active)setData({...initial,loading:false,error:"회원 정보를 확인하지 못했습니다. 다시 조회해 주세요."});}}void load();return()=>{active=false;};},[view,retry]);
  const visible=data.orders.filter(order=>(!filter||order.status===filter)&&(!groupFilter||order.groupBuyId===groupFilter));
  const userReviews=[...(data.receivedReviews??[]).map(review=>({...review,source:"participant" as const})),
    ...(data.profile?.reviews??[]).map(review=>({...review,direction:"PARTICIPANT_TO_LEADER" as const,source:"leader" as const}))]
    .sort((left,right)=>right.createdAt.localeCompare(left.createdAt));
  const reviewDataIncomplete=!!data.reviewsError||!!data.profileError;
  const orders=view==="dashboard"?visible.slice(0,3):visible;const created=view==="dashboard"?data.created.slice(0,3):data.created;
  const action="inline-flex min-h-10 items-center justify-center rounded-lg border border-border bg-card px-4 py-2.5 text-xs font-semibold shadow-sm hover:border-primary/40 hover:bg-accent focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring";
  async function remove(group:Hosted){if(deletingId||!window.confirm(`“${group.title}” 공구를 삭제하시겠습니까? 주문·예약이 있으면 삭제할 수 없으며 이미지는 보존됩니다.`))return;setDeletingId(group.id);setDeleteError("");try{const response=await deleteGroupBuy(group.id);if(!response.ok)throw new Error(response.status===409?"주문 또는 예약 재고가 있는 공구는 삭제할 수 없습니다.":"삭제하지 못했습니다. 권한과 최신 상태를 확인해 주세요.");setData(current=>({...current,created:current.created.filter(item=>item.id!==group.id)}));}catch(failure){setDeleteError(failure instanceof Error?failure.message:"삭제에 실패했습니다.");}finally{setDeletingId(null);}}
  return <div className="space-y-8"><div className="flex flex-wrap items-center justify-between gap-3">{data.session?.authenticated&&<p className="text-sm text-muted-foreground"><strong className="text-foreground">{data.session.user?.displayName}</strong>님의 활동</p>}<button type="button" onClick={()=>setRetry(value=>value+1)} className={action}>최신 내역 조회</button></div>
    {data.loading&&<p role="status" className="rounded-2xl border bg-white p-8 text-center">회원과 활동 내역을 불러오는 중입니다.</p>}{data.error&&<p role="alert" className="rounded-xl border bg-white p-5">{data.error}</p>}{!data.loading&&!data.error&&!data.session?.authenticated&&<Link href="/auth/login?returnTo=%2Fmypage" className={action}>로그인 후 내역 확인</Link>}
    {view==="dashboard"&&data.session?.authenticated&&<>
      <section aria-labelledby="mypage-profile-heading" className="rounded-3xl border border-primary/20 bg-gradient-to-br from-white via-white to-secondary/45 p-5 shadow-sm sm:p-8">
        <div className="grid gap-6 lg:grid-cols-[minmax(0,1.15fr)_minmax(0,1fr)] lg:items-center">
          <div className="flex min-w-0 items-center gap-4 sm:gap-5">
            <div aria-hidden="true" className="flex h-16 w-16 shrink-0 items-center justify-center rounded-full border border-primary/20 bg-gradient-to-br from-secondary to-white text-brand-strong shadow-sm sm:h-20 sm:w-20">
              <UserRound size={32} strokeWidth={1.6}/>
            </div>
            <div className="min-w-0"><p className="text-xs font-bold tracking-widest text-brand-strong">MY MOAGONGGU</p>
              <h2 id="mypage-profile-heading" className="mt-1 truncate text-2xl font-bold tracking-tight sm:text-3xl">{data.profile?.nickname||data.session.user?.displayName}님</h2>
              <p className="mt-1 text-sm text-muted-foreground">{({email:"이메일",kakao:"카카오",naver:"네이버"})[data.session.loginProvider||"email"]} 로그인</p>
            </div>
          </div>
          <div className="rounded-2xl border border-primary/15 bg-white/80 p-4 sm:p-5">
            {data.profileError?<p role="status" className="text-sm text-muted-foreground">{data.profileError}</p>
              : <TrustGauge value={data.profile?.trustScore??undefined} insufficientData={!data.profile||!data.profile.trustDataSufficient}/>}
          </div>
        </div>
        <dl className="mt-6 grid grid-cols-2 gap-3 border-t border-primary/15 pt-5 sm:grid-cols-4">
          <div className="rounded-2xl bg-white/75 p-4"><dt className="text-xs leading-5 text-muted-foreground">받은 공개 후기</dt><dd className="mt-1 text-2xl font-bold text-brand-strong">{reviewDataIncomplete?"확인 중":userReviews.length}<span className="ml-1 text-sm font-medium">건</span></dd></div>
          <div className="rounded-2xl bg-white/75 p-4"><dt className="text-xs leading-5 text-muted-foreground">공구장 평균 평점</dt><dd className="mt-1 text-2xl font-bold text-brand-strong">{data.profile?.averageReviewRating==null?"-":data.profile.averageReviewRating.toFixed(1)}<span className="ml-1 text-sm font-medium">{data.profile?.averageReviewRating==null?"":" / 5"}</span></dd></div>
          <div className="rounded-2xl bg-white/75 p-4"><dt className="text-xs leading-5 text-muted-foreground">참여 주문</dt><dd className="mt-1 text-2xl font-bold text-brand-strong">{data.ordersError?"-":data.orders.length}<span className="ml-1 text-sm font-medium">건</span></dd></div>
          <div className="rounded-2xl bg-white/75 p-4"><dt className="text-xs leading-5 text-muted-foreground">운영 공구</dt><dd className="mt-1 text-2xl font-bold text-brand-strong">{data.createdError?"-":data.created.length}<span className="ml-1 text-sm font-medium">개</span></dd></div>
        </dl>
        <p className="mt-4 text-xs leading-5 text-muted-foreground">신뢰도와 평균 평점은 공구장으로 받은 공개 리뷰 및 완료 거래 기준입니다.</p>
        <div className="mt-4 flex justify-end"><Link href="/mypage/account" className={action}>계정 정보 보기</Link></div>
      </section>
      <section aria-labelledby="received-reviews-heading" className="rounded-3xl border border-primary/15 bg-white p-5 shadow-sm sm:p-7">
        <div className="flex flex-wrap items-end justify-between gap-3 border-b border-primary/15 pb-4">
          <div><p className="text-xs font-bold tracking-widest text-brand-strong">REVIEWS FOR YOU</p><h2 id="received-reviews-heading" className="mt-1 text-xl font-bold">내가 받은 후기</h2></div>
          <span className="text-sm text-muted-foreground">{reviewDataIncomplete?"일부 확인":`${userReviews.length}건`}</span>
        </div>
        {data.profileError&&<p role="status" className="mt-4 rounded-xl bg-secondary/50 p-3 text-sm text-muted-foreground">{data.profileError}</p>}
        {data.reviewsError&&<p role="status" className="mt-4 rounded-xl bg-secondary/50 p-3 text-sm text-muted-foreground">{data.reviewsError}</p>}
        {!reviewDataIncomplete&&userReviews.length===0
          ? <p className="mt-4 rounded-2xl border border-dashed border-primary/20 bg-secondary/20 p-8 text-center text-sm text-muted-foreground">아직 공개된 후기가 없습니다. 거래가 완료되고 리뷰가 공개되면 이곳에서 확인할 수 있어요.</p>
          : userReviews.length>0&&<ul className="mt-4 grid gap-3 lg:grid-cols-2">
            {userReviews.map(review=><li key={review.id}><ReviewCard author={review.authorNickname} rating={review.rating}
                content={review.content||"작성 내용 없음"} date={formatDate(review.createdAt)}
                tags={[review.groupBuyTitle,review.source==="leader"?"공구장으로 받은 후기":"참여자로 받은 후기"]}/></li>)}
          </ul>}
      </section>
      <div className="grid gap-4 sm:grid-cols-3">{[["진행 중인 내 주문",data.orders.filter(order=>order.status==="PENDING"||order.status==="CONFIRMED").length,"/mypage/orders",data.ordersError],["참여한 공구",new Set(data.orders.map(order=>order.groupBuyId)).size,"/mypage/orders",data.ordersError],["내가 개설한 공구",data.created.length,"/mypage/hosted",data.createdError]].map(([label,count,href,error])=><Link key={String(label)} href={String(href)} className="rounded-2xl border bg-white p-6"><p className="text-sm text-neutral-600">{label}</p><p className="mt-3 text-3xl font-semibold">{error?"조회 실패":count}</p></Link>)}</div>
    </>}
    {view!=="hosted"&&<section id="orders" aria-label="내 주문"><div className="flex flex-wrap items-center justify-between gap-3 border-b pb-4"><h2 className="text-xl font-semibold">내가 참여한 공구 / 내 주문</h2>{view==="dashboard"&&<Link href="/mypage/orders" className="text-sm underline">전체 주문 더 보기</Link>}</div>{view==="orders"&&data.session?.authenticated&&<div className="my-4 grid gap-3 sm:grid-cols-2"><label className="text-xs font-medium">주문 상태<select aria-label="내 주문 상태" value={filter} onChange={event=>setFilter(event.target.value)} className="mt-2 w-full rounded-lg border bg-white p-3 text-sm"><option value="">전체</option>{Object.entries(orderStatusLabels).map(([value,label])=><option key={value} value={value}>{label}</option>)}</select></label><label className="min-w-0 text-xs font-medium">참여 공구<select aria-label="참여 공구" value={groupFilter} onChange={event=>setGroupFilter(event.target.value)} className="mt-2 w-full min-w-0 rounded-lg border bg-white p-3 text-sm"><option value="">전체 공구</option>{Array.from(new Map(data.orders.map(order=>[order.groupBuyId,order.groupBuyTitle]))).map(([id,title])=><option key={id} value={id}>{title}</option>)}</select></label></div>}
    {data.ordersError?<p role="alert" className="mt-4 rounded-xl border bg-white p-6">{data.ordersError}</p>:data.session?.authenticated&&!data.loading?<ul className="mt-4 space-y-3">{orders.map(order=><li key={order.id} className="min-w-0 rounded-2xl border border-neutral-200 bg-white p-5"><div className="flex min-w-0 gap-4">{order.coverImageUrl&&<Image src={order.coverImageUrl} alt="" width={80} height={80} unoptimized className="h-20 w-20 shrink-0 rounded-lg object-cover"/>}<div className="min-w-0 flex-1"><div className="flex flex-wrap items-start justify-between gap-3"><Link href={`/mypage/orders/${encodeURIComponent(order.id)}`} className="min-w-0 break-words font-semibold">{order.groupBuyTitle}</Link><div className="text-right"><OrderStatusBadge status={order.status}/>{order.groupProgressStatus && <p className="mt-1 text-xs text-neutral-600">{progressStatusLabels[order.groupProgressStatus]}</p>}</div></div><p className="mt-2 break-words text-xs leading-6 text-neutral-600">{order.items.map(item=>`${item.name} ${item.quantity}개`).join(" · ")}</p><p className="mt-2 text-xs text-neutral-600">{formatDate(order.createdAt)}</p><p className="mt-3 break-all font-semibold">{order.totalAmount.toLocaleString("ko-KR")}원</p></div></div><Link href={`/mypage/orders/${encodeURIComponent(order.id)}`} className={`${action} mt-4`}>내 주문 보기</Link></li>)}{orders.length===0&&<li className="rounded-xl border bg-white p-8 text-center text-sm text-neutral-600">선택한 조건의 주문이 없습니다.</li>}</ul>:null}</section>}
    {view!=="orders"&&<section id="created" aria-label="내가 개설한 공구"><div className="flex flex-wrap items-center justify-between gap-3 border-b pb-4"><h2 className="text-xl font-semibold">내가 개설한 공구</h2><div className="flex gap-4"><Link href="/group-buys/new" className="text-sm underline">새 공구 만들기</Link>{view==="dashboard"&&<Link href="/mypage/hosted" className="text-sm underline">개설 공구 더 보기</Link>}</div></div>{data.createdError?<p role="alert" className="mt-4 rounded-xl border bg-white p-6">{data.createdError}</p>:data.session?.authenticated&&!data.loading?<ul className="mt-4 space-y-4">{created.map(group=><li key={group.id} className="min-w-0 rounded-2xl border border-neutral-200 bg-white p-5 sm:p-6"><div className="grid min-w-0 gap-4 sm:grid-cols-[120px_minmax(0,1fr)]">{group.coverImageUrl?<Image src={group.coverImageUrl} alt="" width={120} height={96} unoptimized className="h-24 w-32 rounded-lg object-cover"/>:<div className="flex h-24 w-32 items-center justify-center rounded-lg bg-neutral-100 text-xs text-neutral-500">이미지 없음</div>}<div className="min-w-0"><div className="flex flex-wrap items-center gap-3"><h3 className="break-words text-lg font-semibold">{group.title}</h3><span className="rounded-full border px-3 py-1 text-xs">{group.progressStatus ? progressStatusLabels[group.progressStatus] : statusLabels[group.status]}</span></div><p className="mt-2 line-clamp-2 break-words text-sm leading-6 text-neutral-600">{group.description}</p><p className="mt-3 text-xs leading-6 text-neutral-600">모집 종료 {formatDate(group.recruitmentEndsAt)} · 상품 {group.productCount}개 · 주문 {group.orderCount??"확인 필요"}건 · 입금 대기 {group.pendingOrderCount??"확인 필요"}건</p></div></div><div className="mt-5 grid gap-2 border-t pt-4 sm:flex sm:flex-wrap"><Link href={`/group-buys/${group.id}`} className={action}>공구 상세</Link><Link href={`/group-buys/${group.id}/edit`} className={action}>수정</Link><Link href={`/mypage/hosted/${group.id}/orders`} className="inline-flex items-center justify-center rounded-lg bg-black px-4 py-2.5 text-xs font-semibold text-white">주문 관리</Link><Link href={`/mypage/hosted/${group.id}/bank`} className={action}>입금 계좌 설정</Link><button type="button" disabled={deletingId!==null} onClick={()=>void remove(group)} className={`${action} sm:ml-auto disabled:opacity-50`}>{deletingId===group.id?"삭제 중…":"삭제"}</button></div></li>)}{created.length===0&&<li className="rounded-xl border bg-white p-8 text-center text-sm text-neutral-600">개설한 공구가 없습니다.</li>}</ul>:null}{deleteError&&<p role="alert" className="mt-3 border p-4 text-sm">{deleteError}</p>}</section>}
  </div>;
}
