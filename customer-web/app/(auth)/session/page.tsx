"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { currentCustomer, signOut } from "@/api/auth";
import { Button } from "@/components/ui/button";

export default function SessionPage() {
  const router = useRouter();
  const [customer, setCustomer] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let active = true;
    currentCustomer().then((me) => {
      if (!active) return;
      if (me) setCustomer(me.publicUserId);
      else router.replace("/login");
    }).catch(() => { if (active) setError("Cannot verify your session. Reload to retry."); });
    return () => { active = false; };
  }, [router]);

  async function logout() {
    setBusy(true);
    setError("");
    try {
      await signOut();
      setCustomer("");
      router.replace("/login");
    } catch {
      setError("Sign-out could not be confirmed. Please retry.");
      setBusy(false);
    }
  }

  return (
    <main className="mx-auto max-w-md space-y-4 px-4 py-12">
      <h1 className="text-2xl font-semibold">{customer ? "You are signed in" : "Checking your session"}</h1>
      {customer && <p>Your identity reference: {customer}</p>}
      {error && <p role="alert">{error}</p>}
      {customer && <Button disabled={busy} onClick={logout}>Sign out</Button>}
    </main>
  );
}
