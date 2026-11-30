import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import type { RomInfo, FramePacket, AudioPacket, MemoryPacket, AppSettings, OpenResponse } from '../../shared/types';
import { api } from './useApi';
import { fitScale } from '../../shared/display';

/** 同时排队的音频缓冲上限：超过就丢弃新块，避免长时间落后后堆积播放 */
const MAX_QUEUED = 24;
/** 播放头落后超过这么多秒就重新对齐 */
const MAX_DRIFT_S = 0.4;
/** 预排时间：先垫一小段，播放才不会被渲染抖动打断 */
const LEAD_S = 0.05;

/**
 * 音频播放器（Int16 立体声 PCM → AudioContext，含重采样）。
 * 所有缓冲都从固定大小的池里复用：原来每个音频块都 createBuffer + 新建 Int16Array，
 * 一秒几十次分配，是渲染进程 GC 抖动的主要来源。
 */
class AudioPlayer {
  private ctx: AudioContext | null = null;
  private gain: GainNode | null = null;
  private nextTime = 0;
  private volume = 0.7;
  private queued = 0;
  /** 复用的音频缓冲池，按「采样率:帧数」分桶 */
  private pool = new Map<string, AudioBuffer>();

  ensure(): void {
    if (this.ctx) return;
    const AC = window.AudioContext ?? (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (!AC) return;
    this.ctx = new AC({ latencyHint: 'interactive' });
    this.gain = this.ctx.createGain();
    this.gain.gain.value = this.volume;
    this.gain.connect(this.ctx.destination);
    this.nextTime = this.ctx.currentTime + LEAD_S;
  }

  async unlock(): Promise<void> {
    this.ensure();
    if (this.ctx?.state === 'suspended') await this.ctx.resume();
  }

  setVolume(v: number): void {
    this.volume = v;
    if (!this.gain || !this.ctx) return;
    // 音量滑块连续变化时直接赋值会产生咔哒声，用短斜坡过渡
    const now = this.ctx.currentTime;
    this.gain.gain.cancelScheduledValues(now);
    this.gain.gain.setTargetAtTime(v, now, 0.02);
  }

  reset(): void {
    this.nextTime = 0;
    this.queued = 0;
  }

  /** 从池里取一个缓冲；键是「采样率 + 帧数」，池为空时才新建 */
  private take(key: string, frames: number, rate: number): AudioBuffer | null {
    const ctx = this.ctx;
    if (!ctx) return null;
    const hit = this.pool.get(key);
    if (hit) { this.pool.delete(key); return hit; }
    return ctx.createBuffer(2, frames, rate);
  }

  play(packet: AudioPacket): void {
    const ctx = this.ctx;
    if (!ctx || ctx.state !== 'running' || this.queued >= MAX_QUEUED) return;
    const raw = packet.buffer;
    const bytes = raw instanceof Uint8Array ? raw : new Uint8Array(raw as ArrayBuffer);
    if (bytes.byteLength < 2) return;
    const samples = new Int16Array(bytes.buffer, bytes.byteOffset, Math.floor(bytes.byteLength / 2));
    const srcRate = packet.sampleRate || 131072;
    const frames = Math.floor(samples.length / 2);
    if (!frames) return;

    // 直接用源采样率建 AudioBuffer，重采样交给 AudioContext 的播放器：
    // 原来手写逐样本插值，每秒几十次浮点循环，是渲染进程 GC 抖动的主要来源。
    const key = `${srcRate}:${frames}`;
    const buf = this.take(key, frames, srcRate);
    if (!buf) return;
    const left = buf.getChannelData(0);
    const right = buf.getChannelData(1);
    for (let i = 0; i < frames; i++) {
      left[i] = samples[i * 2] / 32768;
      right[i] = samples[i * 2 + 1] / 32768;
    }

    const now = ctx.currentTime;
    let when = this.nextTime;
    if (when < now || when > now + MAX_DRIFT_S) when = now + 0.03;
    const source = ctx.createBufferSource();
    source.buffer = buf;
    source.connect(this.gain as GainNode);
    source.onended = () => {
      // 播完还回池子；池子太大时不再回收，交给 GC
      source.disconnect();
      this.queued = Math.max(0, this.queued - 1);
      if (this.pool.size < 8) this.pool.set(key, buf);
    };
    this.queued++;
    source.start(when);
    this.nextTime = when + buf.duration;
  }
}

export const audioPlayer = new AudioPlayer();
const BASE_WIDTH = 240;
const BASE_HEIGHT = 160;
/** 帧数 / fps 刷新到界面的间隔：整棵组件树会跟着重渲染，没必要每帧一次 */
const UI_REFRESH_MS = 100;

/** 仿真核心状态：帧、游戏信息、运行/速度/音频状态、内存监视 */
export function useEmulator(settings: AppSettings | null, immersive = false) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [romInfo, setRomInfo] = useState<RomInfo | null>(null);
  const [running, setRunning] = useState(false);
  const [speed, setSpeedState] = useState(1);
  const [audioOn, setAudioOn] = useState(true);
  const [memory, setMemory] = useState<MemoryPacket | null>(null);
  /**
   * fps 直接写到 DOM，不走 React state。
   * 这个值每秒刷新 10 次，放进 state 会让 App 及其下所有面板跟着重渲染。
   */
  const statsRef = useRef<{ fps: HTMLElement | null }>({ fps: null });
  const [playbackError, setPlaybackError] = useState<string | null>(null);

  const ctxRef = useRef<CanvasRenderingContext2D | null>(null);
  const imageRef = useRef<ImageData | null>(null);
  /** 画布当前的原始帧尺寸：GBA 是 240×160，GB/GBC 是 160×144 */
  const sizeRef = useRef({ width: BASE_WIDTH, height: BASE_HEIGHT });
  /** fit 为真时忽略设置里的倍数，按窗口大小把画面放到最大（全屏用） */
  const displayRef = useRef({ zoom: 2, smooth: false, fit: false });
  displayRef.current = {
    zoom: settings?.zoom ?? 2,
    smooth: settings?.filter === 'smooth',
    fit: immersive,
  };
  const fpsSamples = useRef<number[]>([]);
  const lastTs = useRef(0);
  const lastFrame = useRef(0);
  const lastUi = useRef(0);
  const runningRef = useRef(false);

  /** 把 fps 写进界面上的数字节点（没有节点时忽略） */
  const writeStats = useCallback((fps: number) => {
    const { fps: fpsEl } = statsRef.current;
    if (fpsEl) fpsEl.textContent = fps ? String(fps) : '—';
  }, []);

  useEffect(() => { audioPlayer.setVolume(settings?.volume ?? 0.7); }, [settings?.volume]);

  // 设置是挂载后才读回来的，速度和音频的初值等设置到了再对齐
  useEffect(() => { setSpeedState(settings?.speed ?? 1); }, [settings?.speed]);
  useEffect(() => { setAudioOn(!(settings?.muted ?? false)); }, [settings?.muted]);

  // 画布始终保持原始分辨率，缩放和滤镜只通过 CSS 生效：
  // 放大交给合成器完成，"平滑"是浏览器的双线性插值，"像素化"是最近邻。
  const applyDisplay = useCallback(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const { width, height } = sizeRef.current;
    const { zoom, smooth, fit } = displayRef.current;
    const scale = fit ? fitScale(width, height, window.innerWidth, window.innerHeight) : zoom;
    canvas.style.width = `${width * scale}px`;
    canvas.style.height = `${height * scale}px`;
    canvas.style.imageRendering = smooth ? 'auto' : 'pixelated';
  }, []);
  useLayoutEffect(() => { applyDisplay(); }, [settings?.zoom, settings?.filter, immersive, applyDisplay]);

  // 全屏时画面跟着窗口走：进出全屏和拖窗口大小都要重算倍数
  useEffect(() => {
    if (!immersive) return;
    window.addEventListener('resize', applyDisplay);
    return () => window.removeEventListener('resize', applyDisplay);
  }, [immersive, applyDisplay]);

  // 帧渲染
  useEffect(() => api.onFrame((f: FramePacket) => {
    const canvas = canvasRef.current;
    if (!canvas || f.width <= 0 || f.height <= 0) return;
    const bytes = f.buffer instanceof Uint8Array ? f.buffer : new Uint8Array(f.buffer as ArrayBuffer);
    if (bytes.byteLength < f.width * f.height * 4) return;

    if (sizeRef.current.width !== f.width || sizeRef.current.height !== f.height) {
      sizeRef.current = { width: f.width, height: f.height };
      canvas.width = f.width;
      canvas.height = f.height;
      imageRef.current = null;
      applyDisplay();
    }
    if (!imageRef.current) {
      ctxRef.current = canvas.getContext('2d');
      imageRef.current = ctxRef.current?.createImageData(f.width, f.height) ?? null;
    }
    const ctx = ctxRef.current;
    const image = imageRef.current;
    if (!ctx || !image) return;
    image.data.set(bytes.subarray(0, image.data.length));
    ctx.putImageData(image, 0, 0);

    // fps 按模拟帧数算（而不是按收到的画面数），快进时才是真实的游戏帧率
    const now = performance.now();
    const frames = f.frameCounter - lastFrame.current;
    lastFrame.current = f.frameCounter;
    const samples = fpsSamples.current;
    if (lastTs.current && frames >= 0) {
      samples.push((frames * 1000) / (now - lastTs.current));
      if (samples.length > 30) samples.shift();
    }
    lastTs.current = now;
    // 暂停后单帧步进时每一帧都要立即显示，不节流
    if (!runningRef.current || !lastUi.current || now - lastUi.current >= UI_REFRESH_MS) {
      lastUi.current = now;
      writeStats(samples.length
        ? Math.round(samples.reduce((a, b) => a + b, 0) / samples.length)
        : 0);
    }
  }), [applyDisplay, writeStats]);

  // 音频
  useEffect(() => api.onAudio((p: AudioPacket) => audioPlayer.play(p)), []);

  // 事件订阅
  useEffect(() => {
    const offs = [
      api.onRomOpened((info) => {
        setRomInfo(info);
        runningRef.current = true;
        setRunning(true);
        writeStats(0);
        fpsSamples.current = [];
        lastTs.current = 0;
        lastFrame.current = 0;
        void audioPlayer.unlock();
      }),
      api.onEmuClosed(() => {
        setRomInfo(null);
        runningRef.current = false;
        setRunning(false);
        writeStats(0);
        setMemory(null);
        setPlaybackError(null);
        audioPlayer.reset();
      }),
      api.onSpeed((p) => setSpeedState(p.speed)),
      api.onAudioState((p) => setAudioOn(p.enabled)),
      api.onPlaybackError((msg) => { setPlaybackError(msg); runningRef.current = false; setRunning(false); }),
      api.onMemory((p) => setMemory(p)),
    ];
    return () => offs.forEach((off) => off());
  }, [writeStats]);

  const openPath = async (romPath: string): Promise<OpenResponse> => {
    setPlaybackError(null);
    return api.openPath(romPath);
  };

  const togglePlay = async (): Promise<void> => {
    if (runningRef.current) {
      // 暂停返回的帧数是「在途那一帧已经落地」的帧数：界面直接对齐它，
      // 免得最后一帧的画面还在 IPC 路上时，界面数字比主进程慢一拍
      const frame = await api.pauseFrame();
      runningRef.current = false;
      setRunning(false);
      if (frame !== null) lastFrame.current = frame;
      writeStats(0);
      return;
    }
    const isRunning = await api.pause();
    runningRef.current = isRunning;
    setRunning(isRunning);
  };

  const doStep = async (): Promise<boolean> => {
    const n = await api.stepFrame();
    return n !== null;
  };

  const toggleAudio = async (): Promise<void> => {
    const ok = await api.setAudio(!audioOn);
    setAudioOn(ok);
    if (ok) void audioPlayer.unlock();
  };

  const doReset = async (): Promise<boolean> => {
    const ok = await api.reset();
    if (ok) { audioPlayer.reset(); writeStats(0); }
    return ok;
  };

  const setSpeed = async (v: number): Promise<void> => {
    const s = await api.setSpeed(v);
    setSpeedState(s);
  };

  /** 临时改速度（不写设置）：长按空格提速传倍速值，松开传 0 恢复原倍率 */
  const setSpeedTemp = async (v: number): Promise<void> => {
    const s = await api.setSpeedTemp(v);
    setSpeedState(s);
  };

  return {
    canvasRef, romInfo, running, speed, audioOn, statsRef, memory, playbackError,
    openPath, togglePlay, doStep, toggleAudio, doReset, setSpeed, setSpeedTemp, applyDisplay,
  };
}
