"use client";

let ctx: AudioContext | null = null;
let stopCurrent: (() => void) | null = null;

export function toggleNeuralAudio(track: string, active: string | null): string | null {
  if (stopCurrent) {
    stopCurrent();
    stopCurrent = null;
  }
  if (active === track) return null;
  try {
    const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
    if (!ctx) ctx = new AudioCtx();
    if (ctx.state === "suspended") void ctx.resume();

    const master = ctx.createGain();
    master.gain.value = 0.08;
    master.connect(ctx.destination);

    const nodes: AudioNode[] = [master];
    if (track === "CYBER_RAIN" || track === "LOFI_VOID") {
      const bufferSize = ctx.sampleRate * 2;
      const buffer = ctx.createBuffer(1, bufferSize, ctx.sampleRate);
      const data = buffer.getChannelData(0);
      let last = 0;
      for (let i = 0; i < bufferSize; i++) {
        const white = Math.random() * 2 - 1;
        data[i] = (last + 0.02 * white) / 1.02;
        last = data[i];
        data[i] *= 3.0;
      }
      const noise = ctx.createBufferSource();
      noise.buffer = buffer;
      noise.loop = true;
      const filter = ctx.createBiquadFilter();
      filter.type = "lowpass";
      filter.frequency.value = track === "CYBER_RAIN" ? 1200 : 420;
      noise.connect(filter);
      filter.connect(master);
      noise.start();
      nodes.push(noise, filter);
    }
    if (track === "DEEP_SPACE" || track === "DATA_STREAM" || track === "LOFI_VOID") {
      const osc = ctx.createOscillator();
      osc.type = track === "DATA_STREAM" ? "triangle" : "sine";
      osc.frequency.value = track === "DEEP_SPACE" ? 65.4 : track === "DATA_STREAM" ? 110 : 98;
      const g = ctx.createGain();
      g.gain.value = track === "DATA_STREAM" ? 0.25 : 0.45;
      osc.connect(g);
      g.connect(master);
      osc.start();
      nodes.push(osc, g);
    }

    stopCurrent = () => {
      nodes.forEach((n) => {
        try {
          if ("stop" in n && typeof (n as OscillatorNode).stop === "function") (n as OscillatorNode).stop();
          n.disconnect();
        } catch {
          // ignore already stopped
        }
      });
    };
    return track;
  } catch {
    return null;
  }
}

export function stopNeuralAudio() {
  if (stopCurrent) {
    stopCurrent();
    stopCurrent = null;
  }
}
