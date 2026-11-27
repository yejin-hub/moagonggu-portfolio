export type GroupBuyPreview = {
  title: string;
  category: string;
  description: string;
  coverImage: string | null;
  starts?: string;
  ends?: string;
  items: { id: number; name: string; price: string; image: string | null; quantity?: string }[];
};

let currentPreview: GroupBuyPreview | null = null;
const previewUrls = new Set<string>();
const files = new Map<string, File>();
const uploaded = new Map<string, { id: string; url: string }>();
let cleanupTimer: ReturnType<typeof setTimeout> | undefined;
export function cancelPreviewCleanup() { if (cleanupTimer) clearTimeout(cleanupTimer); cleanupTimer = undefined; }
export function schedulePreviewCleanup() { cancelPreviewCleanup(); cleanupTimer = setTimeout(clearGroupBuyPreview, 0); }
export function rememberImage(url: string, id: string) { uploaded.set(url, { id, url }); }
export async function uploadGroupImage(url: string | null) {
  if (!url) return undefined;
  const existing = uploaded.get(url);
  if (existing) return existing;
  const file = files.get(url);
  if (!file) throw new Error("이미지를 다시 선택해 주세요.");
  const form = new FormData(); form.set("file", file);
  const { backendMutation } = await import("@/lib/backend-auth");
  const response = await backendMutation("/api/images", { body: form });
  const messages: Record<number, string> = {
    400: "JPG·PNG·WEBP 이미지 파일인지 확인해 주세요.",
    401: "로그인 상태가 만료되었습니다. 다시 로그인해 주세요.",
    403: "세션 또는 요청 보안 토큰을 확인한 뒤 다시 시도해 주세요.",
    413: "이미지는 5MB 이하로 선택해 주세요.",
    502: "Storage 요청이 실패했습니다. 서버 로그의 상태 코드와 오류 유형을 확인해 주세요.",
    503: "서버의 Supabase Storage URL·Secret·Bucket 설정을 확인해 주세요.",
  };
  if (!response.ok) throw new Error(messages[response.status] || "이미지 저장에 실패했습니다. 서버의 DB·Storage 오류 로그를 확인해 주세요.");
  const result: { id: string; url: string } = await response.json();
  uploaded.set(url, result); uploaded.set(result.url, result); return result;
}

export function createPreviewUrl(file: File) {
  const url = URL.createObjectURL(file);
  previewUrls.add(url);
  files.set(url, file);
  return url;
}

export function releasePreviewUrl(url: string | null) {
  if (url && previewUrls.delete(url)) {
    URL.revokeObjectURL(url);
    files.delete(url);
  }
}

export function saveGroupBuyPreview(preview: GroupBuyPreview) {
  currentPreview = preview;
}

export function getGroupBuyPreview() {
  return currentPreview;
}

export function clearGroupBuyPreview() {
  cancelPreviewCleanup();
  previewUrls.forEach((url) => URL.revokeObjectURL(url));
  previewUrls.clear();
  files.clear();
  currentPreview = null;
}
