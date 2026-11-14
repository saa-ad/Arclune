import React from 'react';
import { AudioVisualizer } from './AudioVisualizer';

export interface VisualizerPlaceholderProps {
  isPlaying?: boolean;
  barCount?: number;
  height?: number;
  className?: string;
}

export const VisualizerPlaceholder: React.FC<VisualizerPlaceholderProps> = ({
  barCount = 18,
  height = 24,
  className = ''
}) => {
  return (
    <AudioVisualizer
      barCount={barCount}
      height={height}
      className={className}
    />
  );
};
