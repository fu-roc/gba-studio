import { afterEach, expect, it, vi } from 'vitest';
import { AudioPlayer } from '../../src/renderer/hooks/AudioPlayer';
import { TempoStream } from '../../src/renderer/hooks/TempoStream';

afterEach(() => vi.unstubAllGlobals());

it('停止已排程的音源，并以干净队列开始下一段', async () => {
  const sources: FakeSource[] = [];
  class FakeSource {
    buffer = null;
    onended: (() => void) | null = null;
    connect = vi.fn();
    disconnect = vi.fn();
    start = vi.fn();
    stop = vi.fn();
  }
  class FakeContext {
    state = 'running';
    currentTime = 1;
    createGain() {
      return { gain: { value: 1, cancelScheduledValues: vi.fn(), setTargetAtTime: vi.fn() }, connect: vi.fn() };
    }
    createBuffer(_channels: number, frames: number, rate: number) {
      const data = [new Float32Array(frames), new Float32Array(frames)];
      return { duration: frames / rate, getChannelData: (channel: number) => data[channel] };
    }
    createBufferSource() {
      const source = new FakeSource();
      sources.push(source);
      return source;
    }
  }
  vi.stubGlobal('window', { AudioContext: FakeContext });
  const player = new AudioPlayer();
  await player.unlock();
  const packet = { buffer: new Uint8Array(480 * 4), sampleRate: 48000, sampleFrames: 480, frameIndex: 0, pts: 0 };
  player.play(packet);
  player.play(packet);
  const oldCallback = sources[0].onended;
  player.reset();
  for (const source of sources) {
    expect(source.stop).toHaveBeenCalledOnce();
    expect(source.disconnect).toHaveBeenCalledOnce();
    expect(source.onended).toBeNull();
  }
  player.play(packet);
  oldCallback?.();
  expect(sources[0].disconnect).toHaveBeenCalledOnce();
  expect(sources[2].start).toHaveBeenCalledWith(1.05);
  expect(sources[2].stop).not.toHaveBeenCalled();
  player.setSpeed(4);
  expect(sources[2].stop).toHaveBeenCalledOnce();
  player.play(packet);
  expect(sources).toHaveLength(3);
  player.setSpeed(1);
  player.play(packet);
  expect(sources[3].start).toHaveBeenCalledWith(1.05);
});

it.each([48000, 131072])('快进压缩 %i Hz PCM 的时长并保持音调', (rate) => {
  const tempo = new TempoStream(rate, 2);
  const output: number[] = [];
  for (let offset = 0; offset < rate; offset += 521) {
    const frames = Math.min(521, rate - offset);
    const input = new Int16Array(frames * 2);
    for (let frame = 0; frame < frames; frame++) {
      const sample = Math.round(12000 * Math.sin((offset + frame) * 2 * Math.PI * 440 / rate));
      input[frame * 2] = sample;
      input[frame * 2 + 1] = -sample;
    }
    const pcm = tempo.push(input);
    for (let n = 0; n < pcm.length; n += 2) {
      expect(Math.abs(pcm[n] + pcm[n + 1])).toBeLessThanOrEqual(1);
      output.push(pcm[n]);
    }
  }
  expect(output.length / rate).toBeGreaterThan(0.46);
  expect(output.length / rate).toBeLessThan(0.51);
  const crossings = output.filter((sample, i) => i > 0 && output[i - 1] <= 0 && sample > 0).length;
  expect(crossings * rate / output.length).toBeGreaterThan(425);
  expect(crossings * rate / output.length).toBeLessThan(455);
});
