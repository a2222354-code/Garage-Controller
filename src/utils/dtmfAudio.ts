// Standard ITU-T Q.23 dual-tone multi-frequency (DTMF) pairs in Hz
const DTMF_FREQUENCIES: Record<string, [number, number]> = {
  '1': [697, 1209],
  '2': [697, 1336],
  '3': [697, 1477],
  '4': [770, 1209],
  '5': [770, 1336],
  '6': [770, 1477],
  '7': [852, 1209],
  '8': [852, 1336],
  '9': [852, 1477],
  '*': [941, 1209],
  '0': [941, 1336],
  '#': [941, 1477],
};

let audioCtx: AudioContext | null = null;

function getAudioContext(): AudioContext | null {
  if (typeof window === 'undefined') return null;
  if (!audioCtx) {
    const AudioContextClass =
      window.AudioContext ||
      (window as unknown as { webkitAudioContext?: typeof AudioContext })
        .webkitAudioContext;
    if (!AudioContextClass) return null;
    audioCtx = new AudioContextClass();
  }
  if (audioCtx.state === 'suspended') {
    audioCtx.resume().catch(() => {
      // Ignore autoplay errors until user gesture
    });
  }
  return audioCtx;
}

export function getDtmfPair(digit: string): [number, number] | null {
  return DTMF_FREQUENCIES[digit] ?? null;
}

export function playDtmfTone(digit: string, durationMs = 1250): void {
  const pair = DTMF_FREQUENCIES[digit];
  if (!pair) return;

  const ctx = getAudioContext();
  if (!ctx) return;

  const now = ctx.currentTime;
  const durationSec = durationMs / 1000;

  const oscLow = ctx.createOscillator();
  const oscHigh = ctx.createOscillator();
  const gain = ctx.createGain();

  oscLow.type = 'sine';
  oscHigh.type = 'sine';
  oscLow.frequency.setValueAtTime(pair[0], now);
  oscHigh.frequency.setValueAtTime(pair[1], now);

  gain.gain.setValueAtTime(0.001, now);
  gain.gain.linearRampToValueAtTime(0.11, now + 0.01);
  gain.gain.setValueAtTime(0.11, now + Math.max(durationSec - 0.015, 0.02));
  gain.gain.exponentialRampToValueAtTime(0.0001, now + durationSec);

  oscLow.connect(gain);
  oscHigh.connect(gain);
  gain.connect(ctx.destination);

  oscLow.start(now);
  oscHigh.start(now);
  oscLow.stop(now + durationSec + 0.01);
  oscHigh.stop(now + durationSec + 0.01);
}

export function playRingbackPulse(): void {
  const ctx = getAudioContext();
  if (!ctx) return;

  const now = ctx.currentTime;
  const osc = ctx.createOscillator();
  const gain = ctx.createGain();

  // Russian/European GSM ringback tone: 425 Hz
  osc.type = 'sine';
  osc.frequency.setValueAtTime(425, now);

  gain.gain.setValueAtTime(0.001, now);
  gain.gain.linearRampToValueAtTime(0.04, now + 0.03);
  gain.gain.setValueAtTime(0.04, now + 0.55);
  gain.gain.exponentialRampToValueAtTime(0.0001, now + 0.62);

  osc.connect(gain);
  gain.connect(ctx.destination);

  osc.start(now);
  osc.stop(now + 0.65);
}

export function speakRussianHint(text: string): void {
  if (typeof window === 'undefined' || !('speechSynthesis' in window)) return;
  try {
    window.speechSynthesis.cancel();
    const utterance = new SpeechSynthesisUtterance(text);
    utterance.lang = 'ru-RU';
    utterance.rate = 1.0;
    utterance.pitch = 1.0;
    utterance.volume = 0.7;
    window.speechSynthesis.speak(utterance);
  } catch {
    // Silently ignore if speech synthesis is unavailable
  }
}

export function stopRussianHint(): void {
  if (typeof window === 'undefined' || !('speechSynthesis' in window)) return;
  try {
    window.speechSynthesis.cancel();
  } catch {
    // Ignore
  }
}
