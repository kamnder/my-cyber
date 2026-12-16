let audioContext: AudioContext | null = null;

export async function prepareSessionAlarm() {
  if (typeof window === "undefined") return false;
  const AudioContextConstructor = window.AudioContext;
  if (!AudioContextConstructor) return false;
  audioContext ??= new AudioContextConstructor();
  if (audioContext.state === "suspended") await audioContext.resume();
  return audioContext.state === "running";
}

export function playSessionAlarm() {
  if (typeof window === "undefined" || !audioContext || audioContext.state !== "running") return false;
  const start = audioContext.currentTime;
  [0, 0.28, 0.56].forEach(offset => {
    const oscillator = audioContext!.createOscillator();
    const gain = audioContext!.createGain();
    oscillator.type = "sine";
    oscillator.frequency.setValueAtTime(880, start + offset);
    gain.gain.setValueAtTime(0.0001, start + offset);
    gain.gain.exponentialRampToValueAtTime(0.22, start + offset + 0.02);
    gain.gain.exponentialRampToValueAtTime(0.0001, start + offset + 0.18);
    oscillator.connect(gain);
    gain.connect(audioContext!.destination);
    oscillator.start(start + offset);
    oscillator.stop(start + offset + 0.2);
  });
  return true;
}
