export type CarrierCode = "CJ_LOGISTICS" | "HANJIN" | "LOTTE" | "KOREA_POST" | "LOGEN" | "OTHER" | "CU_POST" | "GS_POSTBOX";

export const carrierLabels: Record<CarrierCode, string> = {
  CJ_LOGISTICS: "CJ대한통운", HANJIN: "한진택배", LOTTE: "롯데택배", KOREA_POST: "우체국택배",
  LOGEN: "로젠택배", OTHER: "기타", CU_POST: "CU POST", GS_POSTBOX: "GS Postbox",
};

const legacyCodes: Record<string, CarrierCode> = Object.fromEntries(
  Object.entries(carrierLabels).map(([code, label]) => [label, code as CarrierCode]),
);

export function carrierCode(value: string | null): CarrierCode | null {
  if (!value) return null;
  return value in carrierLabels ? value as CarrierCode : legacyCodes[value] ?? null;
}

const officialPages: Record<CarrierCode, string> = {
  CJ_LOGISTICS: "https://www.cjlogistics.com/ko/tool/parcel/tracking",
  HANJIN: "https://www.hanjin.com/kor/CMS/DeliveryMgr/WaybillResult.do",
  LOTTE: "https://lotteglogis.com/home/reservation/tracking/index",
  KOREA_POST: "https://trace.epost.go.kr/xtts/servlet/kpl.tts.common.svl.SttSVL",
  LOGEN: "https://www.ilogen.com/web/personal/trace",
  OTHER: "",
  CU_POST: "https://www.cupost.co.kr/postbox/partnership/deliveryCheck.cupost",
  GS_POSTBOX: "https://www.cvsnet.co.kr/main/index.do",
};

export function trackingLink(carrier: string | null, trackingNumber: string | null) {
  const code = carrierCode(carrier);
  const number = trackingNumber?.trim() ?? "";
  if (!code || !officialPages[code] || !/^[A-Za-z0-9-]{3,100}$/.test(number)) return null;
  if (code === "CJ_LOGISTICS") {
    return { url: `https://www.cjlogistics.com/ko/tool/parcel/newTracking?gnbInvcNo=${encodeURIComponent(number)}`, automatic: true };
  }
  return { url: officialPages[code], automatic: false };
}

export function carriersFor(method: "HOME" | "CU_HALF" | "GS_HALF" | null) {
  if (method === "CU_HALF") return ["CU_POST"] as CarrierCode[];
  if (method === "GS_HALF") return ["GS_POSTBOX"] as CarrierCode[];
  return ["CJ_LOGISTICS", "HANJIN", "LOTTE", "KOREA_POST", "LOGEN", "OTHER"] as CarrierCode[];
}
