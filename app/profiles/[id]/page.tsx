import { PublicProfilePage } from "@/components/PublicProfile";
export const instant = false;

export default async function ProfilePage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  return <PublicProfilePage userId={id} />;
}
