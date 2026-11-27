import { redirect } from "next/navigation";

// Keep old starter links safe without exposing a second auth system.
export default function Page() {
  redirect("/mypage");
}
