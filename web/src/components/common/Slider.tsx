import React, { useRef, useState, useCallback, useEffect } from 'react';

export interface SliderProps {
  value: number; // 0.0 to 1.0 (or custom min/max)
  min?: number;
  max?: number;
  step?: number;
  onChange: (value: number) => void;
  onChangeEnd?: (value: number) => void;
  label?: string;
  className?: string;
  showHandleAlways?: boolean;
}

export const Slider: React.FC<SliderProps> = ({
  value,
  min = 0,
  max = 1,
  onChange,
  onChangeEnd,
  label = 'Slider',
  className = '',
  showHandleAlways = false
}) => {
  const trackRef = useRef<HTMLDivElement>(null);
  const [isDragging, setIsDragging] = useState(false);
  const [isHovered, setIsHovered] = useState(false);

  const normalized = Math.min(Math.max((value - min) / (max - min || 1), 0), 1);
  const percentage = normalized * 100;

  const calculateValueFromPointer = useCallback((clientX: number): number => {
    if (!trackRef.current) return value;
    const rect = trackRef.current.getBoundingClientRect();
    const pos = (clientX - rect.left) / rect.width;
    const clamped = Math.min(Math.max(pos, 0), 1);
    return min + clamped * (max - min);
  }, [min, max, value]);

  const handlePointerDown = (e: React.PointerEvent) => {
    setIsDragging(true);
    e.currentTarget.setPointerCapture(e.pointerId);
    const newVal = calculateValueFromPointer(e.clientX);
    onChange(newVal);
  };

  const handlePointerMove = (e: React.PointerEvent) => {
    if (!isDragging) return;
    const newVal = calculateValueFromPointer(e.clientX);
    onChange(newVal);
  };

  const handlePointerUp = (e: React.PointerEvent) => {
    if (!isDragging) return;
    setIsDragging(false);
    const newVal = calculateValueFromPointer(e.clientX);
    onChangeEnd?.(newVal);
  };

  const handleKeyDown = (e: React.KeyboardEvent) => {
    const stepSize = (max - min) * 0.05;
    if (e.key === 'ArrowRight' || e.key === 'ArrowUp') {
      e.preventDefault();
      const next = Math.min(value + stepSize, max);
      onChange(next);
      onChangeEnd?.(next);
    } else if (e.key === 'ArrowLeft' || e.key === 'ArrowDown') {
      e.preventDefault();
      const prev = Math.max(value - stepSize, min);
      onChange(prev);
      onChangeEnd?.(prev);
    }
  };

  useEffect(() => {
    const handleGlobalUp = () => setIsDragging(false);
    if (isDragging) {
      window.addEventListener('pointerup', handleGlobalUp);
      return () => window.removeEventListener('pointerup', handleGlobalUp);
    }
  }, [isDragging]);

  const showHandle = isHovered || isDragging || showHandleAlways;

  return (
    <div
      ref={trackRef}
      role="slider"
      aria-label={label}
      aria-valuemin={min}
      aria-valuemax={max}
      aria-valuenow={value}
      tabIndex={0}
      onKeyDown={handleKeyDown}
      onPointerDown={handlePointerDown}
      onPointerMove={handlePointerMove}
      onPointerUp={handlePointerUp}
      onMouseEnter={() => setIsHovered(true)}
      onMouseLeave={() => setIsHovered(false)}
      className={`group relative flex items-center h-5 w-full cursor-pointer select-none touch-none focus-visible:outline-none ${className}`}
    >
      {/* Background Track */}
      <div className="relative w-full h-1 group-hover:h-1.5 bg-white/15 rounded-full overflow-hidden transition-all duration-150">
        {/* Active Crimson Fill */}
        <div
          className="h-full bg-gradient-to-r from-arclune-crimson to-arclune-crimson-bright rounded-full transition-all duration-75"
          style={{ width: `${percentage}%` }}
        />
      </div>

      {/* Scrub Handle Thumb */}
      <div
        className={`absolute w-3.5 h-3.5 bg-white rounded-full shadow-crimson-sm transition-transform duration-100 pointer-events-none -translate-x-1/2 ${
          showHandle ? 'scale-100 opacity-100' : 'scale-0 opacity-0'
        } ${isDragging ? 'scale-125 ring-4 ring-arclune-crimson/40' : ''}`}
        style={{ left: `${percentage}%` }}
      />
    </div>
  );
};
