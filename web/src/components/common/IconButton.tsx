import React from 'react';

export interface IconButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  icon: React.ReactNode;
  size?: 'xs' | 'sm' | 'md' | 'lg' | 'xl';
  variant?: 'primary' | 'secondary' | 'ghost' | 'glass';
  active?: boolean;
  label: string;
}

export const IconButton: React.FC<IconButtonProps> = ({
  icon,
  size = 'md',
  variant = 'ghost',
  active = false,
  label,
  className = '',
  disabled,
  ...props
}) => {
  const baseStyles = 'inline-flex items-center justify-center rounded-full transition-all duration-150 select-none focus-visible:outline-2 focus-visible:outline-arclune-crimson active:scale-90 disabled:opacity-40 disabled:pointer-events-none disabled:active:scale-100';

  const sizeStyles = {
    xs: 'w-7 h-7 text-xs',
    sm: 'w-8 h-8 text-sm',
    md: 'w-10 h-10 text-base',
    lg: 'w-12 h-12 text-lg',
    xl: 'w-14 h-14 text-xl'
  }[size];

  const variantStyles = {
    primary: 'bg-arclune-crimson hover:bg-arclune-crimson-bright text-white shadow-crimson-sm hover:shadow-crimson-glow border border-white/15',
    secondary: 'bg-arclune-surface hover:bg-arclune-card-hover text-arclune-text-primary border border-arclune-border-strong',
    ghost: active 
      ? 'bg-arclune-crimson/15 text-arclune-crimson-peak hover:bg-arclune-crimson/25' 
      : 'text-arclune-text-secondary hover:text-arclune-text-primary hover:bg-white/5',
    glass: 'frosted-glass hover:bg-white/10 text-arclune-text-primary'
  }[variant];

  return (
    <button
      className={`${baseStyles} ${sizeStyles} ${variantStyles} ${className}`}
      aria-label={label}
      title={label}
      disabled={disabled}
      {...props}
    >
      {icon}
    </button>
  );
};
