# AnishOS Mother Phone Master Control Plane

Native Android APK acting as the master controller and hypervisor companion for the **AnishOS Wear OS Guest OS**.

## Capabilities
- Exchanges a fresh 256-bit **HMAC-SHA256** pairing secret on watch link acceptance (stored encrypted via Android Keystore AES-GCM).
- Live Watch Digital Twin (battery, RAM, PIDs, runlevel, host Linux kernel, IP, disk, tamper-evident audit head hash).
- Signed remote RPC controls: Ping, Lock/Unlock, FocusRoom control, AOD toggle, RunLevels, Live Theme Engine, Alert Overlays, Process Killer, Reboot, and Panic Lockdown.
- Dynamic `.aapp` package repository (`NetDiag`, `Noesis`, `EntOps`, `AuditMon`, plus custom script app builder).
- Dual-target `watchctl` shell (`PHONE` local or `WATCH` remote over signed IPC).
- Authorized defensive **SecOps Workbench** (HTTP headers, TLS certs, DNS, single TCP check, SHA-256/MD5/SHA-1/SHA-512, CIDR, JWT analyzer, password entropy, audit chain verification, OWASP/Linux playbooks).
- Supabase email/password account auth with encrypted Keystore session storage.
