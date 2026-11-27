export const backendUrl = (process.env.NEXT_PUBLIC_BACKEND_API_URL || "http://localhost:8080").replace(/\/$/, "");

export type MemberSession = {
  loginProvider?: "kakao" | "naver" | "email" | null;
  authenticated: boolean;
  user: { id: string; displayName: string; nicknameConfigured?: boolean } | null;
};

export async function getMemberSession(): Promise<MemberSession> {
  const response = await fetch(`${backendUrl}/api/auth/me`, { credentials: "include", cache: "no-store" });
  if (!response.ok) throw new Error("로그인 상태를 확인할 수 없습니다.");
  return response.json();
}

/** Fetch a fresh session-bound token: login/logout rotate the CSRF token. Never cache it. */
export async function backendMutation(path: string, init: RequestInit = {}): Promise<Response> {
  if (!path.startsWith("/api/") || path.includes("?") || path.includes("#") || path.includes("\\")) {
    throw new Error("잘못된 API 경로입니다.");
  }
  const tokenResponse = await fetch(`${backendUrl}/api/auth/csrf`, { credentials: "include", cache: "no-store" });
  if (!tokenResponse.ok) throw new Error("요청 보안 토큰을 가져올 수 없습니다.");
  const csrf: { headerName: string; token: string } = await tokenResponse.json();
  const headers = new Headers(init.headers);
  headers.set(csrf.headerName, csrf.token);
  return fetch(`${backendUrl}${path}`, { ...init, method: init.method || "POST", headers, credentials: "include" });
}

export async function logoutMember(): Promise<void> {
  const response = await backendMutation("/api/auth/logout");
  if (!response.ok) throw new Error("로그아웃에 실패했습니다. 다시 시도해 주세요.");
  if (typeof sessionStorage !== "undefined") {
    sessionStorage.removeItem("moagonggu:group-submission"); sessionStorage.removeItem("moagonggu:created");
  }
}

export type CreateGroupBuyRequest = {
  categoryId?: string;
  coverImageId?: string;
  submissionKey?: string;
  bankName?: string;
  accountNumber?: string;
  accountHolder?: string;
  purchaseType?: "DOMESTIC" | "OVERSEAS";
  purchaseCountry?: string | null;
  title: string;
  description?: string;
  type: "ORDER";
  recruitmentStartsAt: string;
  recruitmentEndsAt: string;
  products: { name: string; description?: string; unitPrice: string; stockQuantity: number; imageId?: string }[];
};

export type UpdateGroupBuyRequest = {
  categoryId?: string;
  coverImageId?: string;
  removeCoverImage?: boolean;
  purchaseType?: "DOMESTIC" | "OVERSEAS";
  purchaseCountry?: string | null;
  title: string;
  description?: string;
  type: "ORDER" | "SLOT";
  recruitmentStartsAt: string;
  recruitmentEndsAt: string;
  products: {
    id?: string;
    name: string;
    description?: string;
    unitPrice: string;
    stockQuantity: number;
    slotCode?: string;
    imageId?: string;
    removeImage?: boolean;
  }[];
};

export function createGroupBuy(request: CreateGroupBuyRequest): Promise<Response> {
  return backendMutation("/api/group-buys", {
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(request),
  });
}

export function updateGroupBuy(id: string, request: UpdateGroupBuyRequest): Promise<Response> {
  return backendMutation(`/api/group-buys/${encodeURIComponent(id)}`, {
    method: "PUT",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(request),
  });
}

export function deleteGroupBuy(id: string): Promise<Response> {
  return backendMutation(`/api/group-buys/${encodeURIComponent(id)}`, { method: "DELETE" });
}
