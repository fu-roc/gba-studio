import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { DEFAULT_SETTINGS, type RomInfo, type FramePacket, type MemoryPacket, type AppSettings, type OpenResponse } from '../../shared/types';
import { api } from './useApi';
import { AudioPlayer } from './AudioPlayer';
import { fitScale } from '../../shared/display';

const audioPlayer = new AudioPlayer();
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
  useEffect(() => {
    audioPlayer.setFastForwardAudio(
      settings?.fastForwardVolume ?? DEFAULT_SETTINGS.fastForwardVolume,
      settings?.muteHighSpeed ?? DEFAULT_SETTINGS.muteHighSpeed,
    );
  }, [settings?.fastForwardVolume, settings?.muteHighSpeed]);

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
  useEffect(() => {
    const offAudio = api.onAudio((packet) => audioPlayer.play(packet));
    const offReset = api.onAudioReset(() => audioPlayer.reset());
    return () => { offAudio(); offReset(); audioPlayer.reset(); };
  }, []);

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
      }),
      api.onSpeed((p) => { audioPlayer.setSpeed(p.speed); setSpeedState(p.speed); }),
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
    if (ok) writeStats(0);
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
