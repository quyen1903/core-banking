import { cookies } from "next/headers";
import { redirect } from "next/navigation";

export default async function HomePage() {
  // This only chooses the landing page. /session still asks the backend who is signed in.
  redirect((await cookies()).has("SESSION") ? "/session" : "/login");
}
