import {cookies} from "next/headers";
import { redirect } from "next/navigation";

export default async function HomePage() {
  redirect((await cookies()).has("SESSION") ? "/session" : "/login");
}
 