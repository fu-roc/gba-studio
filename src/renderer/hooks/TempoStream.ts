/** Stereo PCM overlap-add with a short search for the best waveform alignment. */
export class TempoStream {
  private input = new Int16Array(0);
  private tail: Int16Array | null = null;
  private position = 0;
  private readonly hop: number;
  private readonly search: number;
  private readonly stride: number;

  constructor(readonly sampleRate: number, private readonly speed: number) {
    this.hop = Math.max(4, Math.round(sampleRate * 0.016));
    this.search = Math.max(1, Math.round(sampleRate * 0.006));
    this.stride = Math.max(1, Math.floor(sampleRate / 8000));
  }

  push(samples: Int16Array): Int16Array {
    const input = new Int16Array(this.input.length + samples.length);
    input.set(this.input);
    input.set(samples, this.input.length);
    const frames = input.length / 2;
    const output: number[] = [];
    while (Math.round(this.position) + (this.tail ? this.search : 0) + 2 * this.hop <= frames) {
      const center = Math.round(this.position);
      const start = this.tail ? this.align(input, center, this.tail) : center;
      for (let frame = 0; frame < this.hop; frame++) {
        const mix = (frame + 1) / this.hop;
        for (let channel = 0; channel < 2; channel++) {
          const sample = input[(start + frame) * 2 + channel];
          const previous = this.tail?.[frame * 2 + channel] ?? sample;
          output.push(previous * (1 - mix) + sample * mix);
        }
      }
      this.tail = input.slice((start + this.hop) * 2, (start + this.hop * 2) * 2);
      this.position += this.hop * this.speed;
    }
    const discard = Math.max(0, Math.min(frames, Math.round(this.position) - this.search));
    this.input = input.slice(discard * 2);
    this.position -= discard;
    return Int16Array.from(output);
  }

  private align(input: Int16Array, center: number, tail: Int16Array): number {
    let best = center;
    let bestScore = 0;
    const compare = (start: number): void => {
      if (start < 0 || start + this.hop * 2 > input.length / 2) return;
      let dot = 0;
      let energy = 1;
      for (let frame = 0; frame < this.hop; frame += this.stride) {
        for (let channel = 0; channel < 2; channel++) {
          const sample = input[(start + frame) * 2 + channel];
          dot += sample * tail[frame * 2 + channel];
          energy += sample * sample;
        }
      }
      const score = dot / Math.sqrt(energy);
      if (score > bestScore) { best = start; bestScore = score; }
    };
    compare(center);
    for (let offset = this.stride; offset <= this.search; offset += this.stride) {
      compare(center - offset);
      compare(center + offset);
    }
    const coarse = best;
    for (let offset = 1; offset < this.stride; offset++) {
      if (coarse - offset >= center - this.search) compare(coarse - offset);
      if (coarse + offset <= center + this.search) compare(coarse + offset);
    }
    return best;
  }
}
