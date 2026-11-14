import React from 'react';

export interface BadgeProps {
  children: React.ReactNode;
  variant?: 'crimson' | 'surface' | 'glass' | 'outline';
  size?: 'sm' | 'md';
  className?: string;
  onClick?: () => void;
  active?: boolean;
}

export const Badge: React.FC<BadgeProps> = ({
  children,
  variant = 'surface',
  size = 'md',
  className = '',
  onClick,
  active = false
}) => {
  const isClickable = Boolean(onClick);

  const sizeClass = {
    sm: 'text-[10px] px-2.5 py-0.5 tracking-wider',
    md: 'text-xs px-3.5 py-1.5'
  }[size];

  const variantClass = {
    crimson: 'bg-arclune-crimson/20 border border-arclune-crimson/40 text-arclune-crimson-peak',
    surface: active
      ? 'bg-arclune-crimson text-white border border-arclune-crimson shadow-crimson-sm'
      : 'bg-arclune-surface hover:bg-arclune-card border border-arclune-border-strong text-arclune-text-secondary hover:text-arclune-text-primary',
    glass: 'frosted-glass text-arclune-text-primary',
    outline: 'border border-arclune-border text-arclune-text-secondary hover:border-arclune-crimson'
  }[variant];

  return (
    <span
      onClick={onClick}
      role={isClickable ? 'button' : undefined}
      tabIndex={isClickable ? 0 : undefined}
      className={`inline-flex items-center justify-center font-medium rounded-full select-none transition-all duration-150 ${sizeClass} ${variantClass} ${
        isClickable ? 'cursor-pointer active:scale-95' : ''
      } ${className}`}
    >
      {children}
    </span>
  );
};
