export interface LoginRequest {
  username: string;
  password: string;
}

async function sessionRequest(path: string, init?: RequestInit) {
  return fetch(`/api/v1/auth/${path}`, {
    ...init, credentials: "same-origin", cache: "no-store", redirect: "error",
  });
}

async function post(path: string, body?: LoginRequest) {
  const csrf = await sessionRequest("csrf");
  if (!csrf.ok) throw new Error("Sign-in service is unavailable.");
  const { headerName, token } = await csrf.json();
  if (headerName !== "X-CSRF-TOKEN" || typeof token !== "string") {
    throw new Error("Sign-in service is unavailable.");
  }
  return sessionRequest(path, {
    method: "POST",
    headers: { [headerName]: token, ...(body ? { "Content-Type": "application/json" } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
}

export async function authenticateCustomer(request: LoginRequest): Promise<void> {
  const response = await post("login", request);
  if (response.ok) return;
  if (response.status === 401) throw new Error("Sign-in could not be completed with those details.");
  if (response.status === 403) {
    const code = (await response.json().catch(() => null))?.code;
    if (code === "MFA_REQUIRED") throw new Error("Staff sign-in requires MFA and is unavailable in this portal.");
    if (code === "PASSWORD_CHANGE_REQUIRED") throw new Error("Change your password through your account administrator before signing in.");
  }
  throw new Error("Sign-in service is unavailable. Please try again.");
}

export async function currentCustomer(): Promise<{ publicUserId: string } | null> {
  const response = await sessionRequest("me");
  if (response.status === 401) return null;
  if (!response.ok) throw new Error("Cannot verify your session.");
  return response.json();
}

export async function signOut(): Promise<void> {
  const response = await post("logout");
  if (!response.ok && response.status !== 401) throw new Error("Sign-out could not be confirmed. Please retry.");
}
