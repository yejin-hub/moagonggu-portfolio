import { backendMutation, backendUrl } from "@/lib/backend-auth";

export type GroupSummary = {
  categoryId?: string | null;
  coverImageUrl?: string | null;
  purchaseType?: "DOMESTIC" | "OVERSEAS" | null;
  purchaseCountry?: string | null;
  id: string; title: string; description: string | null; type: "SLOT" | "ORDER";
  status: "RECRUITING" | "FULL" | "CLOSED" | "CANCELLED";
  progressStatus?: "SCHEDULED" | "RECRUITING" | "SOLD_OUT" | "RECRUITMENT_CLOSED" | "RECRUITMENT_SUCCESS" | "FAILED" | "IN_PROGRESS" | "COMPLETED" | "CANCELLED";
  availableQuantity?: number;
  recruitmentStartsAt: string; recruitmentEndsAt: string; createdAt: string;
};
export type GroupDetail = { leaderId: string; groupBuy: GroupSummary; products: {
  imageUrl?: string | null;
  id: string; name: string; description: string | null; unitPrice: number;
  stockQuantity: number; reservedQuantity: number; slotCode: string | null;
  availableQuantity: number; temporaryQuantity: number; confirmedQuantity: number;
}[] };
export type GroupPage = { content: GroupSummary[]; page: number; size: number; totalElements: number; totalPages: number };
export type SavedGroup = { groupBuy: GroupSummary; savedAt: string };
export type ViewedGroup = { groupBuy: GroupSummary; viewedAt: string };
export type FollowedHost = { id: string; nickname: string; groupBuys: GroupSummary[]; followedAt: string };
export const statusLabels = { RECRUITING: "모집 중", FULL: "수량 마감", CLOSED: "마감 공구", CANCELLED: "취소" };
export const typeLabels = { SLOT: "슬롯형", ORDER: "주문형" };
export const progressStatusLabels = { SCHEDULED: "모집 예정", RECRUITING: "모집 중", SOLD_OUT: "입금 확인 대기",
  RECRUITMENT_CLOSED: "입금 확인 유예", RECRUITMENT_SUCCESS: "모집 성공", FAILED: "모집 무산",
  IN_PROGRESS: "공구 진행 중", COMPLETED: "공구 완료", CANCELLED: "취소" };

export function formatDate(value: string) {
  return new Intl.DateTimeFormat("ko-KR", { timeZone: "Asia/Seoul", dateStyle: "medium", timeStyle: "short" }).format(new Date(value));
}
export async function readGroups(path: string, signal?: AbortSignal) {
  const response = await fetch(`${backendUrl}/api/group-buys${path}`, { cache: "no-store", signal });
  if (!response.ok) throw new Error(response.status === 404 ? "공구를 찾을 수 없습니다." : "공구 정보를 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.");
  return response;
}

export type OrderItemRequest = { productId: string; quantity: number };
export type OrderAddress = {
  recipientName: string;
  recipientPhone: string;
  postalCode: string;
  addressLine1: string;
  addressLine2: string;
};
export type OrderResponse = {
  shipmentStatus?: "PREPARING"|"SHIPPED"|"IN_TRANSIT"|"DELIVERED"|"RETURNED"|"CANCELLED"|null;
  participantNickname: string | null;
  id: string;
  groupBuyId: string;
  groupBuyTitle: string;
  groupProgressStatus?: GroupSummary["progressStatus"];
  status: "PENDING" | "CONFIRMED" | "CANCELLED" | "COMPLETED";
  totalAmount: number;
  createdAt: string;
  items: { productId: string; name: string; imageUrl: string | null; quantity: number; unitPrice: number; totalAmount: number }[];
  shippingAddress: OrderAddress | null;
  cancellationReason: string | null;
  cancelledAt: string | null;
  leaderId: string;
  coverImageUrl: string | null;
  payment: { bankName: string; accountNumber: string; accountHolder: string; deadline: string } | null;
};
export type ShipmentResponse = {
  orderId: string;
  groupBuyId: string;
  groupBuyTitle: string;
  orderStatus: OrderResponse["status"];
  participantNickname: string;
  status: "PREPARING" | "SHIPPED" | "DELIVERED" | "RETURNED" | "CANCELLED" | null;
  carrier: string | null;
  trackingNumber: string | null;
  preparingAt: string | null;
  shippedAt: string | null;
  deliveredAt: string | null;
  receiptConfirmedAt: string | null;
  updatedAt: string | null;
  items: { productId: string; name: string; quantity: number }[];
  canPrepare: boolean;
  canShip: boolean;
  canEditTracking: boolean;
  canDeliver: boolean;
  canCompleteTransaction: boolean;
  blockedReason: string | null;
  deliveryMethod: DeliveryMethod | null;
  recipientName: string | null;
  recipientPhone: string | null;
  postalCode: string | null;
  addressLine1: string | null;
  addressLine2: string | null;
  storeName: string | null;
  storeAddress: string | null;
  secondPaymentEligible: boolean;
};
export type DeliveryMethod = "HOME" | "CU_HALF" | "GS_HALF";
export type LogisticsStatus = "NOT_STARTED" | "EXTERNAL_ORDERED" | "INTERNATIONAL_SHIPPING" | "ARRIVED";
export type AllocationMethod = "EQUAL" | "QUANTITY_WEIGHTED" | "MANUAL";
export type SecondPaymentStatus = "PENDING" | "CONFIRMED" | "NO_PAYMENT";
export type RecipientInformation = {
  deliveryMethod: DeliveryMethod | null;
  recipientName: string | null;
  recipientPhone: string | null;
  postalCode: string | null;
  addressLine1: string | null;
  addressLine2: string | null;
  storeName: string | null;
  storeAddress: string | null;
  storeId: string | null;
};
export type SecondPaymentRow = RecipientInformation & {
  orderId: string;
  batchId: string | null;
  orderStatus: OrderResponse["status"];
  participantNickname: string;
  totalQuantity: number;
  internationalTotal: number;
  participantCount: number;
  allocationMethod: AllocationMethod | null;
  internationalShare: number;
  domesticFee: number;
  additionalFee: number;
  totalAmount: number;
  status: SecondPaymentStatus | null;
  paymentDeadline: string | null;
  bankName: string | null;
  bankAccount: string | null;
  bankHolder: string | null;
  confirmedAt: string | null;
  paymentReportedAt: string | null;
  shippedAt: string | null;
  deliveredAt: string | null;
  adjustments: { label: string; amount: number; description: string | null }[];
  overdue: boolean;
  billingEligible: boolean;
  eligible: boolean;
  exclusionReason: string | null;
};
export type ParticipantSecondPayment = {
  logistics: { status: LogisticsStatus; arrivedAt: string | null; arrivedBy: string | null; recipientDeadline: string | null };
  recipient: RecipientInformation | null;
  payment: SecondPaymentRow | null;
  refundBlocked: boolean;
  orderStatus: OrderResponse["status"];
  recipientSubmissionAllowed: boolean;
};
export type HostSecondPayments = {
  logistics: { status: LogisticsStatus; arrivedAt: string | null; arrivedBy: string | null; recipientDeadline: string | null };
  payments: SecondPaymentRow[];
  eligibleParticipants: number;
  internationalTotal: number | null;
  allocationMethod: AllocationMethod | null;
  currentBatchId: string | null;
};
export type PublicProfile = {
  id: string;
  nickname: string;
  joinedAt: string;
  groupBuyCount: number;
  groupBuys: GroupSummary[];
  trustScore: number | null;
  trustDataSufficient: boolean;
  completedTransactionCount: number;
  deliveryEvidenceCount: number;
  publicReviewCount: number;
  averageReviewRating: number | null;
  reviews: {
    id: string;
    groupBuyTitle: string;
    authorNickname: string;
    rating: number;
    content: string | null;
    createdAt: string;
  }[];
};

export type ReviewDirection = "PARTICIPANT_TO_LEADER" | "LEADER_TO_PARTICIPANT";
export type PublishedReview = {
  id: string;
  direction: ReviewDirection;
  authorNickname: string;
  rating: number;
  content: string | null;
  createdAt: string;
};
export type ReviewStatus = {
  orderId: string;
  myDirection: ReviewDirection;
  state: "NOT_ELIGIBLE" | "AVAILABLE" | "WAITING_FOR_OTHER" | "PUBLISHED" | "DEADLINE_EXPIRED";
  submitted: boolean;
  canSubmit: boolean;
  transactionCompletedAt: string | null;
  submissionDeadlineAt: string | null;
  publishedReviews: PublishedReview[];
};

export function createGroupBuyOrder(groupBuyId: string, items: OrderItemRequest[],requestKey?:string) {
  return backendMutation(`/api/group-buys/${encodeURIComponent(groupBuyId)}/orders`, {
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ items,requestKey }),
  });
}
