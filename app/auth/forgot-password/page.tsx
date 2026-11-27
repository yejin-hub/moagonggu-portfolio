import { redirect } from "next/navigation";

export default function Page() {
  redirect("/auth/login?auth=password-reset-unavailable");
}
