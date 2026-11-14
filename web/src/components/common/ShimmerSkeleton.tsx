import React from 'react';

export interface SkeletonProps {
  className?: string;
  rounded?: 'sm' | 'md' | 'lg' | 'xl' | '2xl' | 'full';
}

export const Skeleton: React.FC<SkeletonProps> = ({
  className = 'w-full h-4',
  rounded = 'md'
}) => {
  const roundedClass = {
    sm: 'rounded',
    md: 'rounded-md',
    lg: 'rounded-lg',
    xl: 'rounded-xl',
    '2xl': 'rounded-2xl',
    full: 'rounded-full'
  }[rounded];

  return (
    <div
      className={`relative overflow-hidden bg-white/5 ${roundedClass} ${className}`}
    >
      <div className="absolute inset-0 -translate-x-full bg-gradient-to-r from-transparent via-white/10 to-transparent animate-shimmer" />
    </div>
  );
};

export const TrackRowSkeleton: React.FC = () => {
  return (
    <div className="flex items-center gap-4 px-3 py-2.5 rounded-xl border border-transparent">
      <Skeleton className="w-11 h-11 shrink-0" rounded="lg" />
      <div className="flex-1 space-y-1.5">
        <Skeleton className="w-44 h-4" />
        <Skeleton className="w-28 h-3" />
      </div>
      <Skeleton className="w-24 h-3 hidden md:block" />
      <Skeleton className="w-10 h-3 shrink-0" />
    </div>
  );
};

export const CardSkeleton: React.FC = () => {
  return (
    <div className="flex flex-col p-3 bg-arclune-surface/50 border border-arclune-border-strong rounded-2xl space-y-3">
      <Skeleton className="w-full aspect-square" rounded="xl" />
      <div className="space-y-1.5">
        <Skeleton className="w-3/4 h-4" />
        <Skeleton className="w-1/2 h-3" />
      </div>
    </div>
  );
};
