import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  poweredByHeader: false,
  async rewrites() {
    if (process.env.QUINNBANK_SESSION_PILOT !== "true") return [];
    return ["csrf", "login", "me", "logout"].map((endpoint) => ({
      source: `/api/v1/auth/${endpoint}`,
      destination: `http://127.0.0.1:8080/api/v1/auth/${endpoint}`,
    }));
  },
  turbopack: {
    root: process.cwd(),
  },
};

export default nextConfig;
