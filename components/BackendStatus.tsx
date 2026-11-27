import { io } from "next/cache";

export default async function BackendStatus() {
  const baseUrl = process.env.BACKEND_API_URL || "http://localhost:8080";
  let connected = false;

  await io();

  try {
    const response = await fetch(`${baseUrl.replace(/\/$/, "")}/api/health`, {
      cache: "no-store",
      signal: AbortSignal.timeout(3000),
    });

    if (response.ok) {
      const payload: unknown = await response.json();
      connected =
        typeof payload === "object" &&
        payload !== null &&
        "status" in payload &&
        payload.status === "UP";
    }
  } catch (error) {
    console.error("Spring Boot health check failed:", error);
  }

  const message = connected ? "백엔드 연결 성공" : "백엔드 연결 실패";

  return (
    <p
      className={`mb-3 inline-flex items-center gap-2 rounded-full px-3 py-1.5 text-xs font-bold ${
        connected
          ? "bg-secondary text-secondary-foreground"
          : "bg-rose-50 text-rose-700"
      }`}
      role="status"
      aria-live="polite"
    >
      <span
        className={`h-2 w-2 rounded-full ${
          connected ? "bg-neutral-500" : "bg-rose-500"
        }`}
        aria-hidden="true"
      />
      {message}
    </p>
  );
}
