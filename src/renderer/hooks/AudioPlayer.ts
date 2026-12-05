import type { AudioPacket } from '../../shared/types';
import { TempoStream } from './TempoStream';

const MAX_QUEUED = 24;
const MAX_LEAD_S = 0.4;
const LEAD_S = 0.05;

/** 将 Int16 立体声块交给 Web Audio 重采样和播放。 */
export class AudioPlayer {
  private ctx: AudioContext | null = null;
  private gain: GainNode | null = null;
  private nextTime = 0;
  private volume = 0.7;
  private fastForwardVolume = 0.5;
  private muteHighSpeed = true;
  private speed = 1;
  private tempo: TempoStream | null = null;
  private sources = new Set<AudioBufferSourceNode>();
  private pool = new Map<string, AudioBuffer>();

  async unlock(): Promise<void> {
    if (!this.ctx) {
      const Audio = window.AudioContext;
      if (!Audio) return;
      this.ctx = new Audio({ latencyHint: 'interactive' });
      this.gain = this.ctx.createGain();
      this.gain.gain.value = this.outputVolume;
      this.gain.connect(this.ctx.destination);
    }
    if (this.ctx.state === 'suspended') await this.ctx.resume();
  }

  setVolume(volume: number): void {
    this.volume = volume;
    this.applyGain();
  }

  setSpeed(speed: number): void {
    if (speed === this.speed) return;
    this.speed = speed;
    this.reset();
    this.applyGain();
  }

  setFastForwardAudio(volume: number, muteHighSpeed: boolean): void {
    const audible = this.outputVolume > 0;
    this.fastForwardVolume = volume;
    this.muteHighSpeed = muteHighSpeed;
    if (audible !== (this.outputVolume > 0)) this.reset();
    this.applyGain();
  }

  private get outputVolume(): number {
    if (this.speed === 1) return this.volume;
    if (this.speed >= 4 && this.muteHighSpeed) return 0;
    return this.volume * this.fastForwardVolume;
  }

  private applyGain(): void {
    if (!this.gain || !this.ctx) return;
    const now = this.ctx.currentTime;
    this.gain.gain.cancelScheduledValues(now);
    this.gain.gain.setTargetAtTime(this.outputVolume, now, 0.02);
  }

  reset(): void {
    for (const source of this.sources) {
      source.onended = null;
      source.stop();
      source.disconnect();
    }
    this.sources.clear();
    this.nextTime = 0;
    this.tempo = null;
  }

  play(packet: AudioPacket): void {
    const { ctx, gain } = this;
    if (!ctx || !gain || ctx.state !== 'running' || !this.outputVolume) return;
    const now = ctx.currentTime;
    const bytes = packet.buffer;
    const inputFrames = Math.floor(bytes.byteLength / 4);
    if (!inputFrames) return;
    let samples = new Int16Array(bytes.buffer, bytes.byteOffset, inputFrames * 2);
    const rate = packet.sampleRate || 131072;
    if (this.speed > 1) {
      if (!this.tempo || this.tempo.sampleRate !== rate) this.tempo = new TempoStream(rate, this.speed);
      samples = this.tempo.push(samples);
    }
    const frames = samples.length / 2;
    if (!frames || this.sources.size >= MAX_QUEUED || this.nextTime > now + MAX_LEAD_S) return;
    const key = `${rate}:${frames}`;
    const buffer = this.pool.get(key) ?? ctx.createBuffer(2, frames, rate);
    this.pool.delete(key);
    const left = buffer.getChannelData(0);
    const right = buffer.getChannelData(1);
    for (let i = 0; i < frames; i++) {
      const fade = this.nextTime === 0 ? Math.min(1, i / (rate * 0.004)) : 1;
      left[i] = samples[i * 2] * fade / 32768;
      right[i] = samples[i * 2 + 1] * fade / 32768;
    }

    const when = this.nextTime > now ? this.nextTime : now + LEAD_S;
    const source = ctx.createBufferSource();
    source.buffer = buffer;
    source.connect(gain);
    source.onended = () => {
      if (!this.sources.delete(source)) return;
      source.disconnect();
      if (this.pool.size < 8) this.pool.set(key, buffer);
    };
    source.start(when);
    this.sources.add(source);
    this.nextTime = when + buffer.duration;
  }
}
