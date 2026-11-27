import type { CreateGroupBuyRequest } from "@/lib/backend-auth";
export const draftKey = "moagonggu:group-submission";
export type PendingSubmission = { ownerId: string; request: CreateGroupBuyRequest; coverUrl?: string; productUrls: (string | undefined)[] };
function withoutBank(request: CreateGroupBuyRequest): CreateGroupBuyRequest {
  const safeRequest = { ...request };
  delete safeRequest.bankName;
  delete safeRequest.accountNumber;
  delete safeRequest.accountHolder;
  return safeRequest;
}
export function pendingSubmission(ownerId: string): PendingSubmission | null {
  try {
    const value = JSON.parse(sessionStorage.getItem(draftKey) || "null");
    return value?.ownerId === ownerId ? { ...value, request: withoutBank(value.request) } : null;
  } catch { return null; }
}
export function keepSubmission(ownerId: string, request: CreateGroupBuyRequest, coverUrl: string | undefined, productUrls: (string | undefined)[]): CreateGroupBuyRequest {
  const previous = pendingSubmission(ownerId);
  const { submissionKey: previousKey, ...previousBody } = previous?.request || {};
  const safeRequest = withoutBank(request);
  const purchaseChanged = previousKey && (previous?.request.purchaseType !== safeRequest.purchaseType
    || previous?.request.purchaseCountry !== safeRequest.purchaseCountry);
  const key = previousKey && (JSON.stringify(previousBody) === JSON.stringify(safeRequest) || purchaseChanged)
    ? previousKey : crypto.randomUUID();
  const complete = { ...request, submissionKey: key };
  // Keep the retry key and non-sensitive draft; bank details stay in the current form only.
  sessionStorage.setItem(draftKey, JSON.stringify({ ownerId, request: { ...safeRequest, submissionKey: key }, coverUrl, productUrls }));
  return complete;
}
