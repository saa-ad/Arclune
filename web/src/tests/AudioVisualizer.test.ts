import { describe, it, expect, vi } from 'vitest';
import { AudioEngine } from '../services/player/AudioEngine';

describe('AudioVisualizer & Web Audio Analyser Integration', () => {
  it('provides zeroed fallback frequency buffer when AnalyserNode is inactive', () => {
    const engine = new AudioEngine();
    const buffer = new Uint8Array(32);
    buffer.fill(128); // Pre-fill with non-zero

    engine.getFrequencyData(buffer);
    // Since AudioContext is not active in this test, it should fill with 0
    expect(buffer.every(val => val === 0)).toBe(true);
    engine.destroy();
  });

  it('calculates FFT bin size 64 yielding 32 frequency buckets', () => {
    const mockAnalyser = {
      fftSize: 64,
      frequencyBinCount: 32,
      smoothingTimeConstant: 0.8,
      getByteFrequencyData: vi.fn((arr: Uint8Array) => {
        arr.fill(140);
      }),
      connect: vi.fn(),
      disconnect: vi.fn()
    };

    const mockCtx = {
      state: 'running',
      createAnalyser: vi.fn(() => mockAnalyser),
      createMediaElementSource: vi.fn(() => ({ connect: vi.fn(), disconnect: vi.fn() })),
      destination: {},
      resume: vi.fn().mockResolvedValue(undefined),
      close: vi.fn().mockResolvedValue(undefined)
    };

    const MockAudioContext = vi.fn(function () {
      return mockCtx;
    });
    vi.stubGlobal('AudioContext', MockAudioContext);
    const engine = new AudioEngine();
    engine.ensureAudioContextActive();

    const buffer = new Uint8Array(32);
    engine.getFrequencyData(buffer);

    expect(mockAnalyser.getByteFrequencyData).toHaveBeenCalled();
    expect(buffer[0]).toBe(140);
    engine.destroy();
    vi.restoreAllMocks();
  });
});
