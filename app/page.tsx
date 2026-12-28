"use client";

import { FormEvent, useEffect, useMemo, useState } from "react";
import { createClient, isSupabaseConfigured } from "../lib/supabase/client";
import { stopNeuralAudio, toggleNeuralAudio } from "../lib/sovereign/audio";
import {
  DEFAULT_SOVEREIGN_STATE,
  SovereignState,
  calcCidr,
  estimateEntropy,
  inspectJwt,
  sha256Hex
} from "../lib/sovereign/types";

type Screen =
  | "dashboard"
  | "cockpit"
  | "habits"
  | "goals"
  | "missions"
  | "projects"
  | "knowledge"
  | "reflections"
  | "notes"
  | "finances"
  | "analytics"
  | "watches"
  | "cryptolab"
  | "account";

type PairedDevice = {
  id: string;
  device_name: string;
  device_model: string | null;
  status: string;
  created_at: string;
};

type AuthUser = { id: string; email?: string | null };

const STORAGE_KEY = "anishos_sovereign_v2_state";

const SOVEREIGN_NAV: Array<{ id: Screen; label: string; icon: string }> = [
  { id: "dashboard", label: "Dashboard", icon: "⊞" },
  { id: "cockpit", label: "Cockpit", icon: "◫" },
  { id: "habits", label: "Habits", icon: "∿" },
  { id: "goals", label: "Goals", icon: "◎" },
  { id: "missions", label: "Missions", icon: "⚡" },
  { id: "projects", label: "Projects", icon: "▣" },
  { id: "knowledge", label: "Knowledge", icon: "◧" },
  { id: "reflections", label: "Reflections", icon: "◑" },
  { id: "notes", label: "Notes", icon: "▤" },
  { id: "finances", label: "Finances", icon: "▤" },
  { id: "analytics", label: "Analytics", icon: "▮" }
];

const SYSTEM_NAV: Array<{ id: Screen; label: string; icon: string }> = [
  { id: "watches", label: "Watch Devices", icon: "⌚" },
  { id: "cryptolab", label: "CryptoLab", icon: "⛨" },
  { id: "account", label: "Account", icon: "◉" }
];

const QUICK_LINKS = [
  { label: "B12_SITE", url: "https://anishkushwaha.co.in", icon: "◎" },
  { label: "PORTFOLIO", url: "https://anish-kushwaha.online", icon: "</>" },
  { label: "GITHUB", url: "https://github.com/Anish-Kushwaha", icon: "✦" },
  { label: "LEETCODE", url: "https://leetcode.com/u/Anish-Kushwaha/", icon: "⚡" },
  { label: "CHESS", url: "https://www.chess.com/member/anish-kushwaha", icon: "♛" }
];

export default function HomePage() {
  const [screen, setScreen] = useState<Screen>("dashboard");
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [state, setState] = useState<SovereignState>(DEFAULT_SOVEREIGN_STATE);
  const [hydrated, setHydrated] = useState(false);
  const [now, setNow] = useState(() => new Date());

  // Cockpit focus timer + audio
  const [focusSec, setFocusSec] = useState(25 * 60);
  const [focusRunning, setFocusRunning] = useState(false);
  const [activeAudio, setActiveAudio] = useState<string | null>(null);
  const [scanQuery, setScanQuery] = useState("");

  // Form states
  const [editingMission, setEditingMission] = useState(false);
  const [missionDraft, setMissionDraft] = useState("");
  const [taskDraft, setTaskDraft] = useState("");
  const [habitDraft, setHabitDraft] = useState("");
  const [goalDraft, setGoalDraft] = useState("");
  const [goalPriority, setGoalPriority] = useState<"High" | "Medium" | "Low">("High");
  const [projName, setProjName] = useState("");
  const [projSum, setProjSum] = useState("");
  const [noteTitle, setNoteTitle] = useState("");
  const [noteBody, setNoteBody] = useState("");
  const [reflectionDraft, setReflectionDraft] = useState("");
  const [finLabel, setFinLabel] = useState("");
  const [finAmount, setFinAmount] = useState("");

  // CryptoLab state
  const [secInput, setSecInput] = useState("");
  const [secOut, setSecOut] = useState("Offline SHA-256, Base64, JWT inspector, entropy estimator & IPv4 CIDR calculator.");

  // Supabase Auth + Sync state
  const supabaseReady = useMemo(() => isSupabaseConfigured(), []);
  const supabase = useMemo(() => (supabaseReady ? createClient() : null), [supabaseReady]);
  const [user, setUser] = useState<AuthUser | null>(null);
  const [devices, setDevices] = useState<PairedDevice[]>([]);
  const [deviceName, setDeviceName] = useState("Galaxy Watch4");
  const [authMode, setAuthMode] = useState<"signin" | "signup">("signin");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [authMsg, setAuthMsg] = useState("");
  const [authErr, setAuthErr] = useState("");
  const [syncBadge, setSyncBadge] = useState("LOCAL");

  // Load local state first
  useEffect(() => {
    try {
      const saved = window.localStorage.getItem(STORAGE_KEY);
      if (saved) setState({ ...DEFAULT_SOVEREIGN_STATE, ...(JSON.parse(saved) as Partial<SovereignState>) });
    } catch {
      // ignore corrupted storage
    }
    setHydrated(true);
    return () => stopNeuralAudio();
  }, []);

  // Live clock
  useEffect(() => {
    const id = window.setInterval(() => setNow(new Date()), 1000);
    return () => window.clearInterval(id);
  }, []);

  // Focus timer countdown
  useEffect(() => {
    if (!focusRunning) return;
    const id = window.setInterval(() => {
      setFocusSec((prev) => {
        if (prev <= 1) {
          setFocusRunning(false);
          return 0;
        }
        return prev - 1;
      });
    }, 1000);
    return () => window.clearInterval(id);
  }, [focusRunning]);

  // Supabase auth session watcher
  useEffect(() => {
    if (!supabase) return;
    supabase.auth.getUser().then((res: { data: { user: AuthUser | null } }) => {
      setUser(res.data.user ?? null);
    });
    const { data } = supabase.auth.onAuthStateChange((_ev: string, session: { user: AuthUser } | null) => {
      setUser(session?.user ?? null);
    });
    return () => data.subscription.unsubscribe();
  }, [supabase]);

  // Fetch cloud watches + sovereign_state on login
  useEffect(() => {
    if (!supabase || !user) {
      setSyncBadge("LOCAL");
      setDevices([]);
      return;
    }
    let active = true;
    (async () => {
      const { data: devs } = await supabase
        .from("paired_devices")
        .select("id,device_name,device_model,status,created_at")
        .order("created_at", { ascending: false });
      if (active && devs) setDevices(devs as PairedDevice[]);

      const { data: cloud } = await supabase
        .from("sovereign_state")
        .select("state_json")
        .eq("user_id", user.id)
        .maybeSingle();
      if (active && cloud?.state_json) {
        setState((prev) => ({ ...prev, ...(cloud.state_json as Partial<SovereignState>) }));
        setSyncBadge("SYNCED");
      } else if (active) {
        setSyncBadge("CLOUD READY");
      }
    })();
    return () => {
      active = false;
    };
  }, [supabase, user]);

  // Persist local-first + debounced Supabase sync
  useEffect(() => {
    if (!hydrated) return;
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    } catch {
      // storage full/blocked
    }
    if (!supabase || !user) return;
    const t = window.setTimeout(async () => {
      const { error } = await supabase.from("sovereign_state").upsert({
        user_id: user.id,
        state_json: state,
        updated_at: new Date().toISOString()
      });
      setSyncBadge(error ? "LOCAL ONLY" : "SYNCED");
    }, 650);
    return () => window.clearTimeout(t);
  }, [state, hydrated, supabase, user]);

  function openScreen(next: Screen) {
    setScreen(next);
    setDrawerOpen(false);
    setEditingMission(false);
  }

  function formatTimer(s: number) {
    const mm = String(Math.floor(s / 60)).padStart(2, "0");
    const ss = String(s % 60).padStart(2, "0");
    return `${mm}:${ss}`;
  }

  async function handleAuth(e: FormEvent) {
    e.preventDefault();
    if (!supabase) {
      setAuthErr("Supabase environment variables are not configured in this deployment.");
      return;
    }
    setAuthErr("");
    setAuthMsg("");
    try {
      if (authMode === "signup") {
        const { error } = await supabase.auth.signUp({ email, password });
        if (error) throw error;
        setAuthMsg("Account created. Check email if confirmation is enabled.");
      } else {
        const { error } = await supabase.auth.signInWithPassword({ email, password });
        if (error) throw error;
        setAuthMsg("Signed in successfully.");
      }
      setPassword("");
    } catch (err) {
      setAuthErr(err instanceof Error ? err.message : "Authentication failed.");
    }
  }

  async function registerWatch(e: FormEvent) {
    e.preventDefault();
    if (!supabase || !user || !deviceName.trim()) return;
    const { data, error } = await supabase
      .from("paired_devices")
      .insert({
        user_id: user.id,
        device_name: deviceName.trim(),
        device_model: "Wear OS",
        device_type: "wear_os",
        status: "pending"
      })
      .select("id,device_name,device_model,status,created_at")
      .single();
    if (!error && data) {
      setDevices((cur) => [data as PairedDevice, ...cur]);
      setDeviceName("");
    }
  }

  const netBalance = state.finances.reduce((acc, f) => acc + (f.type === "INCOME" ? f.amount : -f.amount), 0);
  const habitsDone = state.habits.filter((h) => h.doneToday).length;
  const avgGoal = state.goals.length ? Math.round(state.goals.reduce((s, g) => s + g.progress, 0) / state.goals.length) : 0;

  return (
    <div className="os-shell">
      <div className={`drawer-backdrop ${drawerOpen ? "open" : ""}`} onClick={() => setDrawerOpen(false)} />

      <aside className={`sidebar ${drawerOpen ? "open" : ""}`}>
        <div className="brand-row">
          <div className="brand-badge">A</div>
          <div>
            <div className="brand-name">ANISH_OS</div>
            <div className="brand-ver mono">v2.2.1 :: STABLE</div>
          </div>
        </div>

        <div className="nav-section">Sovereign Modules</div>
        {SOVEREIGN_NAV.map((item) => (
          <button
            key={item.id}
            type="button"
            className={`nav-btn ${screen === item.id ? "active" : ""}`}
            onClick={() => openScreen(item.id)}
          >
            <span style={{ width: 18, textAlign: "center" }}>{item.icon}</span>
            <span>{item.label}</span>
          </button>
        ))}

        <div className="nav-section" style={{ marginTop: 14 }}>System &amp; SecOps</div>
        {SYSTEM_NAV.map((item) => (
          <button
            key={item.id}
            type="button"
            className={`nav-btn ${screen === item.id ? "active" : ""}`}
            onClick={() => openScreen(item.id)}
          >
            <span style={{ width: 18, textAlign: "center" }}>{item.icon}</span>
            <span>{item.label}</span>
          </button>
        ))}

        <div className="sidebar-foot mono">REPROGRAMMER ID: 09-BX-BH</div>
      </aside>

      <div>
        <header className="mobile-bar">
          <button type="button" className="btn" onClick={() => setDrawerOpen(true)} aria-label="Open menu">
            ≡
          </button>
          <strong style={{ letterSpacing: "0.06em" }}>ANISH_OS</strong>
          <span className="pill">{syncBadge}</span>
        </header>

        <main className="main-area">
          {screen === "dashboard" && (
            <>
              <div className="hero-row">
                <div>
                  <h1 className="hero-title">Welcome, Anish.</h1>
                  <div className="hero-sub">
                    <span className="dot-live" />
                    <span>System status: Optimal</span>
                    <span className="pill mono" style={{ marginLeft: 6 }}>{syncBadge}</span>
                  </div>
                </div>
                <div className="date-meta">
                  {now.toLocaleDateString("en-US", { weekday: "long", month: "long", day: "numeric", year: "numeric" })}
                </div>
              </div>

              <div className="warn-banner" role="status">
                <div className="warn-icon">△</div>
                <div>
                  <div className="warn-title">SYSTEM WARNING</div>
                  <div className="warn-body">
                    {!state.dailyMission
                      ? "System drifting toward entropy. Take immediate action to restore order."
                      : user
                      ? "Active mission engaged. Cloud sync & watch RLS active."
                      : "Active mission engaged. Sign in under Account to enable cloud sync."}
                  </div>
                </div>
              </div>

              <div className="grid-dash">
                <section className="card card-glow">
                  <div className="card-head">
                    <div className="card-title">
                      <span style={{ color: "var(--accent)" }}>◫</span> Daily Mission
                    </div>
                    <button
                      type="button"
                      className="btn"
                      onClick={() => {
                        setMissionDraft(state.dailyMission);
                        setEditingMission(!editingMission);
                      }}
                    >
                      Configure
                    </button>
                  </div>

                  {editingMission ? (
                    <form
                      onSubmit={(e) => {
                        e.preventDefault();
                        setState((s) => ({ ...s, dailyMission: missionDraft.trim() }));
                        setEditingMission(false);
                      }}
                      style={{ display: "grid", gap: 10 }}
                    >
                      <input
                        className="field"
                        value={missionDraft}
                        onChange={(e) => setMissionDraft(e.target.value)}
                        placeholder="Define your primary mission for today..."
                      />
                      <div>
                        <button type="submit" className="btn btn-primary">Save Mission</button>
                      </div>
                    </form>
                  ) : state.dailyMission ? (
                    <div style={{ padding: "12px 0" }}>
                      <div style={{ fontSize: 18, fontWeight: 600, marginBottom: 14 }}>{state.dailyMission}</div>
                      <button type="button" className="btn" onClick={() => openScreen("cockpit")}>
                        Open Cockpit →
                      </button>
                    </div>
                  ) : (
                    <div style={{ textAlign: "center", padding: "22px 0" }}>
                      <div style={{ color: "var(--muted)", marginBottom: 16 }}>No mission defined for today.</div>
                      <button
                        type="button"
                        className="btn btn-primary"
                        onClick={() => {
                          setMissionDraft("");
                          setEditingMission(true);
                        }}
                      >
                        Initialize Mission
                      </button>
                    </div>
                  )}
                </section>

                <section className="card">
                  <div className="card-head">
                    <div className="card-title">
                      <span style={{ color: "var(--accent)" }}>◎</span> Active Goals
                    </div>
                    <button type="button" className="btn" onClick={() => openScreen("goals")}>
                      Manage
                    </button>
                  </div>
                  <div style={{ display: "grid", gap: 14 }}>
                    {state.goals.slice(0, 3).map((g) => (
                      <div key={g.id}>
                        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: 6 }}>
                          <strong style={{ fontSize: 13 }}>{g.title}</strong>
                          <span className="pill">{g.priority}</span>
                        </div>
                        <div className="progress-track">
                          <div className="progress-fill" style={{ width: `${g.progress}%` }} />
                        </div>
                      </div>
                    ))}
                  </div>
                </section>
              </div>

              <div className="quote-card">&ldquo;I don&apos;t follow the universe — I reprogram it.&rdquo;</div>
            </>
          )}

          {screen === "cockpit" && (
            <>
              <div className="hero-row">
                <div>
                  <h1 className="hero-title mono">COCKPIT_V2.2</h1>
                  <div className="card-kicker mono" style={{ marginTop: 4, marginBottom: 0 }}>
                    ADVANCED WORKSPACE ENVIRONMENT
                  </div>
                </div>
                <div style={{ textAlign: "right" }}>
                  <div className="mono" style={{ fontSize: 22, fontWeight: 700, color: "var(--accent)" }}>
                    {now.toLocaleTimeString("en-US", { hour: "2-digit", minute: "2-digit", second: "2-digit" })}
                  </div>
                  <div className="date-meta mono" style={{ fontSize: 10.5 }}>
                    {now.toLocaleDateString("en-US", { weekday: "long", month: "long", day: "numeric", year: "numeric" }).toUpperCase()}
                  </div>
                </div>
              </div>

              <div className="grid-cockpit-top">
                <section className="card">
                  <div className="card-kicker mono">Atmosphere</div>
                  <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 12, fontSize: 15, fontWeight: 600 }}>
                    <div>24°C</div>
                    <div style={{ color: "var(--muted)" }}>12 km/h</div>
                    <div style={{ fontSize: 12.5, color: "var(--muted)" }}>45% HUM</div>
                    <div style={{ fontSize: 12.5 }}>Clear</div>
                  </div>
                </section>

                <section className="card" style={{ textAlign: "center" }}>
                  <div className="card-kicker mono">Focus Engine</div>
                  <div className="mono" style={{ fontSize: 38, fontWeight: 700, color: "var(--accent)", margin: "6px 0 12px" }}>
                    {formatTimer(focusSec)}
                  </div>
                  <div style={{ display: "flex", justifyContent: "center", gap: 10 }}>
                    <button type="button" className="btn" onClick={() => setFocusRunning((r) => !r)}>
                      {focusRunning ? "PAUSE" : "ENGAGE"}
                    </button>
                    <button
                      type="button"
                      className="btn"
                      onClick={() => {
                        setFocusRunning(false);
                        setFocusSec(25 * 60);
                      }}
                    >
                      RESET
                    </button>
                  </div>
                </section>

                <section className="card">
                  <div className="card-kicker mono">Task Relay</div>
                  <form
                    onSubmit={(e) => {
                      e.preventDefault();
                      if (!taskDraft.trim()) return;
                      setState((s) => ({
                        ...s,
                        tasks: [{ id: `t${Date.now()}`, title: taskDraft.trim(), done: false }, ...s.tasks]
                      }));
                      setTaskDraft("");
                    }}
                    style={{ display: "flex", gap: 8, marginBottom: 10 }}
                  >
                    <input
                      className="field"
                      value={taskDraft}
                      onChange={(e) => setTaskDraft(e.target.value)}
                      placeholder="Queue task..."
                    />
                    <button type="submit" className="btn btn-primary">+</button>
                  </form>
                  <div style={{ display: "grid", gap: 6 }}>
                    {state.tasks.slice(0, 4).map((t) => (
                      <label key={t.id} style={{ display: "flex", alignItems: "center", gap: 8, fontSize: 12.5, color: t.done ? "var(--muted)" : "var(--fg)" }}>
                        <input
                          type="checkbox"
                          checked={t.done}
                          onChange={() =>
                            setState((s) => ({
                              ...s,
                              tasks: s.tasks.map((x) => (x.id === t.id ? { ...x, done: !x.done } : x))
                            }))
                          }
                        />
                        <span style={{ textDecoration: t.done ? "line-through" : "none", flex: 1 }}>{t.title}</span>
                      </label>
                    ))}
                  </div>
                </section>
              </div>

              <div className="grid-cockpit-mid">
                <section className="card">
                  <div className="card-kicker mono">Neural Audio</div>
                  <div className="audio-grid">
                    {["CYBER_RAIN", "DATA_STREAM", "DEEP_SPACE", "LOFI_VOID"].map((track) => (
                      <button
                        key={track}
                        type="button"
                        className={`audio-btn mono ${activeAudio === track ? "active" : ""}`}
                        onClick={() => setActiveAudio(toggleNeuralAudio(track, activeAudio))}
                      >
                        {activeAudio === track ? "■ " : "♪ "}
                        {track}
                      </button>
                    ))}
                  </div>
                </section>

                <section className="card">
                  <div className="card-kicker mono">Knowledge Scan</div>
                  <form
                    onSubmit={(e) => {
                      e.preventDefault();
                      if (!scanQuery.trim()) return;
                      window.open(`https://duckduckgo.com/?q=${encodeURIComponent(scanQuery.trim())}`, "_blank", "noopener,noreferrer");
                    }}
                    style={{ display: "flex", gap: 8, marginBottom: 12 }}
                  >
                    <input
                      className="field"
                      value={scanQuery}
                      onChange={(e) => setScanQuery(e.target.value)}
                      placeholder="Search global data..."
                    />
                    <button type="submit" className="btn btn-primary" aria-label="Search">⌕</button>
                  </form>
                  <div style={{ display: "flex", flexWrap: "wrap", gap: 6 }}>
                    {["Physics", "Cosmology", "PenTesting", "AI", "Quantum"].map((topic) => (
                      <button
                        key={topic}
                        type="button"
                        className="chip"
                        onClick={() => window.open(`https://duckduckgo.com/?q=${encodeURIComponent(topic)}`, "_blank", "noopener,noreferrer")}
                      >
                        {topic}
                      </button>
                    ))}
                  </div>
                </section>
              </div>

              <div className="grid-links">
                {QUICK_LINKS.map((l) => (
                  <a key={l.label} className="quick-link mono" href={l.url} target="_blank" rel="noopener noreferrer">
                    <span style={{ color: "var(--accent)", fontSize: 18 }}>{l.icon}</span>
                    <span>{l.label}</span>
                  </a>
                ))}
              </div>
            </>
          )}

          {screen === "habits" && (
            <section className="card">
              <div className="card-title" style={{ marginBottom: 14 }}>Habits</div>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  if (!habitDraft.trim()) return;
                  setState((s) => ({ ...s, habits: [...s.habits, { id: `h${Date.now()}`, title: habitDraft.trim(), streak: 0, doneToday: false }] }));
                  setHabitDraft("");
                }}
                style={{ display: "flex", gap: 8, marginBottom: 14 }}
              >
                <input className="field" value={habitDraft} onChange={(e) => setHabitDraft(e.target.value)} placeholder="New habit..." />
                <button type="submit" className="btn btn-primary">Add</button>
              </form>
              <div style={{ display: "grid", gap: 8 }}>
                {state.habits.map((h) => (
                  <div key={h.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: 12, borderRadius: 10, background: "var(--surface)", border: "1px solid var(--border)" }}>
                    <label style={{ display: "flex", alignItems: "center", gap: 10, cursor: "pointer" }}>
                      <input
                        type="checkbox"
                        checked={h.doneToday}
                        onChange={() =>
                          setState((s) => ({
                            ...s,
                            habits: s.habits.map((x) =>
                              x.id === h.id
                                ? { ...x, doneToday: !x.doneToday, streak: !x.doneToday ? x.streak + 1 : Math.max(0, x.streak - 1) }
                                : x
                            )
                          }))
                        }
                      />
                      <span>{h.title}</span>
                    </label>
                    <span className="pill mono">{h.streak}d</span>
                  </div>
                ))}
              </div>
            </section>
          )}

          {screen === "goals" && (
            <section className="card">
              <div className="card-title" style={{ marginBottom: 14 }}>Active Goals</div>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  if (!goalDraft.trim()) return;
                  setState((s) => ({
                    ...s,
                    goals: [...s.goals, { id: `g${Date.now()}`, title: goalDraft.trim(), priority: goalPriority, progress: 10 }]
                  }));
                  setGoalDraft("");
                }}
                style={{ display: "flex", flexWrap: "wrap", gap: 8, marginBottom: 14 }}
              >
                <input className="field" style={{ flex: 1, minWidth: 180 }} value={goalDraft} onChange={(e) => setGoalDraft(e.target.value)} placeholder="Goal title..." />
                <select className="field" style={{ width: 120 }} value={goalPriority} onChange={(e) => setGoalPriority(e.target.value as "High" | "Medium" | "Low")}>
                  <option value="High">High</option>
                  <option value="Medium">Medium</option>
                  <option value="Low">Low</option>
                </select>
                <button type="submit" className="btn btn-primary">Add</button>
              </form>
              <div style={{ display: "grid", gap: 12 }}>
                {state.goals.map((g) => (
                  <div key={g.id} style={{ padding: 14, borderRadius: 10, background: "var(--surface)", border: "1px solid var(--border)" }}>
                    <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 8 }}>
                      <strong>{g.title} ({g.progress}%)</strong>
                      <span className="pill">{g.priority}</span>
                    </div>
                    <div className="progress-track" style={{ marginBottom: 10 }}>
                      <div className="progress-fill" style={{ width: `${g.progress}%` }} />
                    </div>
                    <div style={{ display: "flex", gap: 8 }}>
                      <button type="button" className="btn" onClick={() => setState((s) => ({ ...s, goals: s.goals.map((x) => (x.id === g.id ? { ...x, progress: Math.min(100, x.progress + 10) } : x)) }))}>+10%</button>
                      <button type="button" className="btn btn-danger" onClick={() => setState((s) => ({ ...s, goals: s.goals.filter((x) => x.id !== g.id) }))}>Remove</button>
                    </div>
                  </div>
                ))}
              </div>
            </section>
          )}

          {screen === "missions" && (
            <section className="card">
              <div className="card-title" style={{ marginBottom: 14 }}>Missions</div>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  if (!taskDraft.trim()) return;
                  setState((s) => ({ ...s, tasks: [{ id: `t${Date.now()}`, title: taskDraft.trim(), done: false }, ...s.tasks] }));
                  setTaskDraft("");
                }}
                style={{ display: "flex", gap: 8, marginBottom: 14 }}
              >
                <input className="field" value={taskDraft} onChange={(e) => setTaskDraft(e.target.value)} placeholder="New mission task..." />
                <button type="submit" className="btn btn-primary">Add</button>
              </form>
              <div style={{ display: "grid", gap: 8 }}>
                {state.tasks.length === 0 && <div style={{ color: "var(--muted)" }}>No queued mission tasks yet.</div>}
                {state.tasks.map((t) => (
                  <div key={t.id} style={{ display: "flex", justifyContent: "space-between", alignItems: "center", padding: 10, borderRadius: 8, background: "var(--surface)", border: "1px solid var(--border)" }}>
                    <label style={{ display: "flex", gap: 8, alignItems: "center" }}>
                      <input type="checkbox" checked={t.done} onChange={() => setState((s) => ({ ...s, tasks: s.tasks.map((x) => (x.id === t.id ? { ...x, done: !x.done } : x)) }))} />
                      <span>{t.title}</span>
                    </label>
                    <button type="button" className="btn btn-danger" onClick={() => setState((s) => ({ ...s, tasks: s.tasks.filter((x) => x.id !== t.id) }))}>×</button>
                  </div>
                ))}
              </div>
            </section>
          )}

          {screen === "projects" && (
            <section className="card">
              <div className="card-title" style={{ marginBottom: 14 }}>Projects</div>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  if (!projName.trim()) return;
                  setState((s) => ({ ...s, projects: [...s.projects, { id: `p${Date.now()}`, name: projName.trim(), status: "ACTIVE", summary: projSum.trim() }] }));
                  setProjName("");
                  setProjSum("");
                }}
                style={{ display: "grid", gap: 8, marginBottom: 14 }}
              >
                <input className="field" value={projName} onChange={(e) => setProjName(e.target.value)} placeholder="Project name" />
                <input className="field" value={projSum} onChange={(e) => setProjSum(e.target.value)} placeholder="Summary" />
                <div><button type="submit" className="btn btn-primary">Add Project</button></div>
              </form>
              <div style={{ display: "grid", gap: 10 }}>
                {state.projects.map((p) => (
                  <div key={p.id} style={{ padding: 14, borderRadius: 10, background: "var(--surface)", border: "1px solid var(--border)" }}>
                    <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 4 }}>
                      <strong>{p.name}</strong>
                      <span className="pill mono">{p.status}</span>
                    </div>
                    <div style={{ color: "var(--muted)", fontSize: 13 }}>{p.summary}</div>
                  </div>
                ))}
              </div>
            </section>
          )}

          {(screen === "knowledge" || screen === "notes") && (
            <section className="card">
              <div className="card-title" style={{ marginBottom: 14 }}>{screen === "knowledge" ? "Knowledge Vault" : "Notes"}</div>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  if (!noteTitle.trim()) return;
                  setState((s) => ({
                    ...s,
                    notes: [{ id: `n${Date.now()}`, title: noteTitle.trim(), body: noteBody, updatedAt: new Date().toISOString().slice(0, 10) }, ...s.notes]
                  }));
                  setNoteTitle("");
                  setNoteBody("");
                }}
                style={{ display: "grid", gap: 8, marginBottom: 16 }}
              >
                <input className="field" value={noteTitle} onChange={(e) => setNoteTitle(e.target.value)} placeholder="Title" />
                <textarea className="field" rows={4} value={noteBody} onChange={(e) => setNoteBody(e.target.value)} placeholder="Write markdown notes..." />
                <div><button type="submit" className="btn btn-primary">Save Note</button></div>
              </form>
              <div style={{ display: "grid", gap: 10 }}>
                {state.notes.map((n) => (
                  <div key={n.id} style={{ padding: 14, borderRadius: 10, background: "var(--surface)", border: "1px solid var(--border)" }}>
                    <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 6 }}>
                      <strong>{n.title}</strong>
                      <span className="mono" style={{ fontSize: 11, color: "var(--muted)" }}>{n.updatedAt}</span>
                    </div>
                    <pre className="code-out mono">{n.body}</pre>
                  </div>
                ))}
              </div>
            </section>
          )}

          {screen === "reflections" && (
            <section className="card">
              <div className="card-title" style={{ marginBottom: 14 }}>Reflections</div>
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  if (!reflectionDraft.trim()) return;
                  const stamp = new Date().toISOString().slice(0, 16).replace("T", " ");
                  setState((s) => ({ ...s, reflections: [`[${stamp}] ${reflectionDraft.trim()}`, ...s.reflections] }));
                  setReflectionDraft("");
                }}
                style={{ display: "flex", gap: 8, marginBottom: 14 }}
              >
                <input className="field" value={reflectionDraft} onChange={(e) => setReflectionDraft(e.target.value)} placeholder="Log reflection..." />
                <button type="submit" className="btn btn-primary">Log</button>
              </form>
              <pre className="code-out mono">{state.reflections.join("\n")}</pre>
            </section>
          )}

          {screen === "finances" && (
            <section className="card">
              <div className="card-title" style={{ marginBottom: 6 }}>Finances</div>
              <div style={{ fontSize: 24, fontWeight: 700, color: "var(--accent)", marginBottom: 14 }}>
                Net Balance: ₹{netBalance.toFixed(2)}
              </div>
              <div style={{ display: "flex", flexWrap: "wrap", gap: 8, marginBottom: 14 }}>
                <input className="field" style={{ flex: 1, minWidth: 160 }} value={finLabel} onChange={(e) => setFinLabel(e.target.value)} placeholder="Label" />
                <input className="field" style={{ width: 130 }} type="number" step="0.01" value={finAmount} onChange={(e) => setFinAmount(e.target.value)} placeholder="Amount" />
                <button
                  type="button"
                  className="btn btn-primary"
                  onClick={() => {
                    if (!finLabel.trim()) return;
                    setState((s) => ({ ...s, finances: [{ id: `f${Date.now()}`, label: finLabel.trim(), amount: Number(finAmount) || 0, type: "INCOME" }, ...s.finances] }));
                    setFinLabel(""); setFinAmount("");
                  }}
                >
                  + Income
                </button>
                <button
                  type="button"
                  className="btn btn-danger"
                  onClick={() => {
                    if (!finLabel.trim()) return;
                    setState((s) => ({ ...s, finances: [{ id: `f${Date.now()}`, label: finLabel.trim(), amount: Number(finAmount) || 0, type: "EXPENSE" }, ...s.finances] }));
                    setFinLabel(""); setFinAmount("");
                  }}
                >
                  - Expense
                </button>
              </div>
              <div style={{ display: "grid", gap: 8 }}>
                {state.finances.map((f) => (
                  <div key={f.id} style={{ display: "flex", justifyContent: "space-between", padding: 10, borderRadius: 8, background: "var(--surface)", border: "1px solid var(--border)" }}>
                    <span>{f.label}</span>
                    <span className="mono" style={{ color: f.type === "INCOME" ? "var(--accent)" : "var(--warn-fg)" }}>
                      {f.type === "INCOME" ? "+" : "-"}₹{f.amount.toFixed(2)}
                    </span>
                  </div>
                ))}
              </div>
            </section>
          )}

          {screen === "analytics" && (
            <section className="card">
              <div className="card-title" style={{ marginBottom: 14 }}>Analytics</div>
              <div style={{ display: "grid", gap: 16 }}>
                <div>
                  <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 6 }}>
                    <span>Habit Completion Today</span>
                    <span className="mono">{habitsDone}/{state.habits.length}</span>
                  </div>
                  <div className="progress-track">
                    <div className="progress-fill" style={{ width: `${state.habits.length ? Math.round((habitsDone / state.habits.length) * 100) : 0}%` }} />
                  </div>
                </div>
                <div>
                  <div style={{ display: "flex", justifyContent: "space-between", marginBottom: 6 }}>
                    <span>Average Goal Progress</span>
                    <span className="mono">{avgGoal}%</span>
                  </div>
                  <div className="progress-track">
                    <div className="progress-fill" style={{ width: `${avgGoal}%` }} />
                  </div>
                </div>
              </div>
            </section>
          )}

          {screen === "watches" && (
            <section className="card">
              <div className="card-title" style={{ marginBottom: 10 }}>Watch Devices</div>
              {!user ? (
                <div style={{ color: "var(--muted)" }}>
                  Sign in under <button type="button" className="btn" onClick={() => openScreen("account")}>Account</button> to manage registered Wear OS devices protected by Supabase RLS.
                </div>
              ) : (
                <>
                  <form onSubmit={registerWatch} style={{ display: "flex", gap: 8, marginBottom: 14 }}>
                    <input className="field" value={deviceName} onChange={(e) => setDeviceName(e.target.value)} placeholder="Watch name" />
                    <button type="submit" className="btn btn-primary">Register</button>
                  </form>
                  <div style={{ display: "grid", gap: 8 }}>
                    {devices.length === 0 && <div style={{ color: "var(--muted)" }}>No watch records yet.</div>}
                    {devices.map((d) => (
                      <div key={d.id} style={{ display: "flex", justifyContent: "space-between", padding: 12, borderRadius: 10, background: "var(--surface)", border: "1px solid var(--border)" }}>
                        <div>
                          <strong>{d.device_name}</strong>
                          <div style={{ fontSize: 12, color: "var(--muted)" }}>{d.device_model ?? "Wear OS"}</div>
                        </div>
                        <span className="pill mono">{d.status.toUpperCase()}</span>
                      </div>
                    ))}
                  </div>
                </>
              )}
            </section>
          )}

          {screen === "cryptolab" && (
            <section className="card">
              <div className="card-title" style={{ marginBottom: 14 }}>CryptoLab (Client-side Offline)</div>
              <input className="field" style={{ marginBottom: 10 }} value={secInput} onChange={(e) => setSecInput(e.target.value)} placeholder="Text, JWT, password, or IPv4 CIDR (e.g. 192.168.1.0/24)" />
              <div style={{ display: "flex", flexWrap: "wrap", gap: 8, marginBottom: 12 }}>
                <button type="button" className="btn btn-primary" onClick={async () => setSecOut(await sha256Hex(secInput))}>SHA-256</button>
                <button type="button" className="btn" onClick={() => setSecOut(calcCidr(secInput))}>CIDR</button>
                <button type="button" className="btn" onClick={() => setSecOut(inspectJwt(secInput))}>JWT Inspect</button>
                <button type="button" className="btn" onClick={() => setSecOut(estimateEntropy(secInput))}>Entropy</button>
                <button type="button" className="btn" onClick={() => { try { setSecOut(btoa(secInput)); } catch { setSecOut("Encode failed"); } }}>Base64 Enc</button>
              </div>
              <pre className="code-out mono">{secOut}</pre>
            </section>
          )}

          {screen === "account" && (
            <section className="card" style={{ maxWidth: 460 }}>
              <div className="card-title" style={{ marginBottom: 12 }}>Account &amp; Cloud Sync</div>
              {!supabaseReady ? (
                <div style={{ color: "var(--muted)" }}>Supabase environment variables are not configured. Running in local-first mode.</div>
              ) : user ? (
                <div style={{ display: "grid", gap: 12 }}>
                  <div>Signed in as <strong>{user.email}</strong></div>
                  <div className="pill" style={{ width: "fit-content" }}>RLS SYNC: {syncBadge}</div>
                  <button type="button" className="btn btn-danger" onClick={() => supabase?.auth.signOut()}>Sign Out</button>
                </div>
              ) : (
                <form onSubmit={handleAuth} style={{ display: "grid", gap: 10 }}>
                  <input className="field" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="Email address" />
                  <input className="field" type="password" minLength={8} required value={password} onChange={(e) => setPassword(e.target.value)} placeholder="Password (min 8 chars)" />
                  <div style={{ display: "flex", gap: 8 }}>
                    <button type="submit" className="btn btn-primary">{authMode === "signin" ? "Sign In" : "Create Account"}</button>
                    <button type="button" className="btn" onClick={() => setAuthMode(authMode === "signin" ? "signup" : "signin")}>
                      {authMode === "signin" ? "Need account?" : "Have account?"}
                    </button>
                  </div>
                  {authMsg && <div style={{ color: "var(--accent)", fontSize: 12.5 }}>{authMsg}</div>}
                  {authErr && <div style={{ color: "var(--danger)", fontSize: 12.5 }}>{authErr}</div>}
                </form>
              )}
            </section>
          )}
        </main>
      </div>
    </div>
  );
}
