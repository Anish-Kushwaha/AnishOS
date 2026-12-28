export type Goal = { id: string; title: string; priority: "High" | "Medium" | "Low"; progress: number };
export type Habit = { id: string; title: string; streak: number; doneToday: boolean };
export type TaskItem = { id: string; title: string; done: boolean };
export type ProjectItem = { id: string; name: string; status: "ACTIVE" | "SHIPPED" | "PAUSED"; summary: string };
export type NoteItem = { id: string; title: string; body: string; updatedAt: string };
export type FinanceItem = { id: string; label: string; amount: number; type: "INCOME" | "EXPENSE" };

export type SovereignState = {
  dailyMission: string;
  goals: Goal[];
  habits: Habit[];
  tasks: TaskItem[];
  projects: ProjectItem[];
  notes: NoteItem[];
  reflections: string[];
  finances: FinanceItem[];
};

export const DEFAULT_SOVEREIGN_STATE: SovereignState = {
  dailyMission: "",
  goals: [
    { id: "g1", title: "ANISH_v2.2", priority: "Medium", progress: 68 },
    { id: "g2", title: "Security Research Lab", priority: "High", progress: 45 }
  ],
  habits: [
    { id: "h1", title: "Deep Work (2h)", streak: 4, doneToday: false },
    { id: "h2", title: "Security Practice", streak: 7, doneToday: true },
    { id: "h3", title: "Ship Daily Build", streak: 3, doneToday: false }
  ],
  tasks: [],
  projects: [
    { id: "p1", name: "AnishOS", status: "ACTIVE", summary: "Dual-device Wear OS + Android + Web Sovereign OS" },
    { id: "p2", name: "ANISH ENTERPRISES", status: "ACTIVE", summary: "Cybersecurity, Automation & Systems" },
    { id: "p3", name: "PRAXIS", status: "SHIPPED", summary: "Career document operating system" },
    { id: "p4", name: "Noesis", status: "ACTIVE", summary: "Local-first personal knowledge OS" }
  ],
  notes: [
    {
      id: "n1",
      title: "Security Baseline",
      body: "1. Enforce HTTPS + HSTS + CSP\n2. Keep secrets in Keystore / env\n3. Verify AuditChain integrity regularly",
      updatedAt: "2026-12-28"
    }
  ],
  reflections: ["System initialized. Ready to build and ship."],
  finances: [{ id: "f1", label: "Cloud Hosting", amount: 0, type: "EXPENSE" }]
};

export async function sha256Hex(input: string): Promise<string> {
  const bytes = new TextEncoder().encode(input);
  const hash = await crypto.subtle.digest("SHA-256", bytes);
  return Array.from(new Uint8Array(hash))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

export function calcCidr(cidr: string): string {
  const parts = cidr.trim().split("/");
  if (parts.length !== 2) return "Usage: 192.168.1.0/24";
  const octs = parts[0].split(".").map((n) => Number(n));
  const prefix = Number(parts[1]);
  if (
    octs.length !== 4 ||
    octs.some((o) => !Number.isInteger(o) || o < 0 || o > 255) ||
    !Number.isInteger(prefix) ||
    prefix < 0 ||
    prefix > 32
  ) {
    return `Invalid IPv4 CIDR: ${cidr}`;
  }
  const ip = ((octs[0] << 24) | (octs[1] << 16) | (octs[2] << 8) | octs[3]) >>> 0;
  const mask = prefix === 0 ? 0 : (0xffffffff << (32 - prefix)) >>> 0;
  const net = (ip & mask) >>> 0;
  const bcast = (net | (~mask >>> 0)) >>> 0;
  const total = Math.pow(2, 32 - prefix);
  const usable = prefix === 32 ? 1 : prefix === 31 ? 2 : Math.max(0, total - 2);
  const fmt = (v: number) => `${(v >>> 24) & 255}.${(v >>> 16) & 255}.${(v >>> 8) & 255}.${v & 255}`;
  return `CIDR      : ${fmt(net)}/${prefix}\nNetmask   : ${fmt(mask)}\nNetwork   : ${fmt(net)}\nBroadcast : ${fmt(bcast)}\nHosts     : ${usable} usable (${total} total)`;
}

export function inspectJwt(token: string): string {
  const parts = token.trim().split(".");
  if (parts.length < 2) return "Invalid JWT: expected header.payload[.signature]";
  try {
    const dec = (s: string) => atob(s.replace(/-/g, "+").replace(/_/g, "/").padEnd(Math.ceil(s.length / 4) * 4, "="));
    const header = dec(parts[0]);
    const payload = dec(parts[1]);
    const warns: string[] = [];
    if (/"alg"\s*:\s*"none"/i.test(header)) warns.push("CRITICAL: alg=none bypass risk");
    if (!parts[2]) warns.push("WARN: Missing signature segment");
    if (!/"exp"\s*:/.test(payload)) warns.push("WARN: Missing exp claim");
    return `HEADER : ${header}\nPAYLOAD: ${payload}\nCHECKS : ${warns.length ? warns.join(" | ") : "No obvious structural issues"}`;
  } catch {
    return "JWT decode failed.";
  }
}

export function estimateEntropy(secret: string): string {
  if (!secret) return "0.0 bits (EMPTY)";
  let pool = 0;
  if (/[a-z]/.test(secret)) pool += 26;
  if (/[A-Z]/.test(secret)) pool += 26;
  if (/\d/.test(secret)) pool += 10;
  if (/[^a-zA-Z0-9]/.test(secret)) pool += 32;
  const bits = pool > 0 ? secret.length * Math.log2(pool) : 0;
  const rating = bits < 40 ? "WEAK" : bits < 60 ? "FAIR" : bits < 80 ? "STRONG" : "EXCELLENT";
  return `Len=${secret.length} | Pool=${bits.toFixed(1)} bits | Rating=${rating}`;
}
