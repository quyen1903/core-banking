import assert from "node:assert/strict";
import { afterEach, mock, test } from "node:test";
import config from "../next.config.ts";
import { authenticateCustomer, currentCustomer, signOut } from "../api/auth.ts";

afterEach(() => mock.restoreAll());

test("session proxy is opt-in and exposes only four fixed loopback routes", async () => {
  const original = process.env.QUINNBANK_SESSION_PILOT;
  try {
    delete process.env.QUINNBANK_SESSION_PILOT;
    assert.deepEqual(await config.rewrites(), []);
    process.env.QUINNBANK_SESSION_PILOT = "true";
    assert.deepEqual(await config.rewrites(), ["csrf", "login", "me", "logout"].map((endpoint) => ({
      source: `/api/v1/auth/${endpoint}`,
      destination: `http://127.0.0.1:8080/api/v1/auth/${endpoint}`,
    })));
  } finally {
    if (original === undefined) delete process.env.QUINNBANK_SESSION_PILOT;
    else process.env.QUINNBANK_SESSION_PILOT = original;
  }
});

test("failed CSRF bootstrap never sends credentials", async () => {
  const fetch = mock.method(globalThis, "fetch", async () => new Response(null, { status: 404 }));
  await assert.rejects(authenticateCustomer({ username: "synthetic.customer", password: "local-only" }));
  assert.equal(fetch.mock.calls.length, 1);
  assert.equal(fetch.mock.calls[0].arguments[0], "/api/v1/auth/csrf");
});

test("unexpected CSRF header is rejected before sending credentials", async () => {
  const fetch = mock.method(globalThis, "fetch", async () => Response.json({ headerName: "Authorization", token: "local-only" }));
  await assert.rejects(authenticateCustomer({ username: "synthetic.customer", password: "local-only" }));
  assert.equal(fetch.mock.calls.length, 1);
});

test("login and logout bootstrap fresh CSRF and preserve same-origin cookie handling", async () => {
  const requests = [];
  let bootstraps = 0;
  mock.method(globalThis, "fetch", async (url, init) => {
    requests.push({ url, init });
    if (url.endsWith("/csrf")) {
      bootstraps++;
      return Response.json({ headerName: "X-CSRF-TOKEN", token: `local-only-${bootstraps}` });
    }
    return new Response(null, { status: 204 });
  });
  await authenticateCustomer({ username: "synthetic.customer", password: "local-only" });
  await signOut();
  assert.equal(bootstraps, 2);
  for (const { init } of requests) {
    assert.equal(init.credentials, "same-origin");
    assert.equal(init.redirect, "error");
    assert.equal(init.cache, "no-store");
  }
  assert.equal(requests[1].init.headers["X-CSRF-TOKEN"], "local-only-1");
  assert.equal(requests[3].init.headers["X-CSRF-TOKEN"], "local-only-2");
});

test("an unavailable session service is not treated as an anonymous session", async () => {
  mock.method(globalThis, "fetch", async () => new Response(null, { status: 503 }));
  await assert.rejects(currentCustomer());
});
