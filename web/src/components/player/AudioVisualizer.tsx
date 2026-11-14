import React, { useEffect, useRef, useState } from 'react';
import { usePlayback } from '../../services/player/PlaybackContext';

export interface AudioVisualizerProps {
  barCount?: number;
  height?: number;
  className?: string;
}

export const AudioVisualizer: React.FC<AudioVisualizerProps> = ({
  barCount = 18,
  height = 24,
  className = ''
}) => {
  const { controller, state } = usePlayback();
  const { isPlaying } = state;

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const animFrameRef = useRef<number | null>(null);
  const [prefersReducedMotion, setPrefersReducedMotion] = useState(false);

  // Check for reduced motion preference
  useEffect(() => {
    if (typeof window === 'undefined') return;
    const mediaQuery = window.matchMedia('(prefers-reduced-motion: reduce)');
    setPrefersReducedMotion(mediaQuery.matches);

    const listener = (e: MediaQueryListEvent) => setPrefersReducedMotion(e.matches);
    mediaQuery.addEventListener('change', listener);
    return () => mediaQuery.removeEventListener('change', listener);
  }, []);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;

    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    // Buffer to receive raw 0-255 frequency data (32 bins from fftSize=64)
    const frequencyData = new Uint8Array(32);
    let phase = 0;

    const draw = () => {
      if (!canvas || !ctx) return;

      const width = canvas.width;
      const h = canvas.height;
      ctx.clearRect(0, 0, width, h);

      if (prefersReducedMotion) {
        // Subtle non-flashing static crimson bars
        const barWidth = Math.max(2, Math.floor((width - (barCount - 1) * 2) / barCount));
        const gap = 2;
        for (let i = 0; i < barCount; i++) {
          const x = i * (barWidth + gap);
          const barH = isPlaying ? Math.floor(h * 0.45) : Math.floor(h * 0.2);
          const y = h - barH;
          ctx.fillStyle = '#C2183A';
          ctx.beginPath();
          ctx.roundRect(x, y, barWidth, barH, [2, 2, 0, 0]);
          ctx.fill();
        }
        return;
      }

      // Sample real frequency data from audio engine
      controller.getFrequencyData(frequencyData);

      // Check if real frequency data is non-zero
      let sum = 0;
      for (let i = 0; i < frequencyData.length; i++) {
        sum += frequencyData[i];
      }
      const hasRealAudio = sum > 0;

      phase += 0.08;
      const barWidth = Math.max(2, Math.floor((width - (barCount - 1) * 2) / barCount));
      const gap = 2;

      for (let i = 0; i < barCount; i++) {
        const x = i * (barWidth + gap);
        let normalized = 0;

        if (isPlaying && hasRealAudio) {
          // Map bar index to frequency bin
          const binIndex = Math.min(
            frequencyData.length - 1,
            Math.floor((i / barCount) * frequencyData.length)
          );
          normalized = frequencyData[binIndex] / 255;
        } else if (isPlaying) {
          // Graceful fallback waveform if cross-origin stream has zero frequency bytes
          const wave = Math.sin(phase + i * 0.45);
          normalized = 0.3 + 0.45 * Math.abs(wave);
        } else {
          // Idle low state
          normalized = 0.12;
        }

        const barH = Math.max(3, Math.floor(normalized * h));
        const y = h - barH;

        // Gradient matching Arclune visualizer tokens: #22060B -> #6B0E1E -> #C2183A -> #FF758F
        const grad = ctx.createLinearGradient(0, h, 0, y);
        grad.addColorStop(0, '#22060B');
        grad.addColorStop(0.35, '#6B0E1E');
        grad.addColorStop(0.75, '#C2183A');
        grad.addColorStop(1, '#FF758F');

        ctx.fillStyle = grad;
        ctx.beginPath();
        if (typeof ctx.roundRect === 'function') {
          ctx.roundRect(x, y, barWidth, barH, [2, 2, 0, 0]);
        } else {
          ctx.rect(x, y, barWidth, barH);
        }
        ctx.fill();
      }

      if (isPlaying) {
        animFrameRef.current = requestAnimationFrame(draw);
      }
    };

    if (isPlaying) {
      animFrameRef.current = requestAnimationFrame(draw);
    } else {
      draw();
    }

    return () => {
      if (animFrameRef.current) {
        cancelAnimationFrame(animFrameRef.current);
        animFrameRef.current = null;
      }
    };
  }, [isPlaying, barCount, controller, prefersReducedMotion]);

  const canvasWidth = barCount * 5;

  return (
    <div
      style={{ height }}
      className={`flex items-center px-2 py-1 select-none overflow-hidden ${className}`}
      aria-label="Real-time Audio Visualizer"
    >
      <canvas
        ref={canvasRef}
        width={canvasWidth}
        height={height}
        className="block"
      />
    </div>
  );
};
