import { redirect } from "next/navigation";

// New email accounts are active immediately; no confirmation email is sent.
export default function Page() {
  redirect("/mypage");
}
