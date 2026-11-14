import React from 'react';

export interface ButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: 'primary' | 'secondary' | 'ghost' | 'glass';
  size?: 'sm' | 'md' | 'lg';
  icon?: React.ReactNode;
}

export const Button: React.FC<ButtonProps> = ({
  children,
  variant = 'primary',
  size = 'md',
  icon,
  className = '',
  disabled,
  ...props
}) => {
  const baseStyles = 'inline-flex items-center justify-center gap-2 font-medium rounded-full transition-all duration-150 select-none focus-visible:outline-2 focus-visible:outline-arclune-crimson active:scale-95 disabled:opacity-50 disabled:pointer-events-none disabled:active:scale-100';

  const sizeStyles = {
    sm: 'text-xs px-3.5 py-1.5 h-8',
    md: 'text-sm px-5 py-2.5 h-10',
    lg: 'text-base px-6 py-3 h-12'
  }[size];

  const variantStyles = {
    primary: 'bg-arclune-crimson hover:bg-arclune-crimson-bright text-white shadow-crimson-sm hover:shadow-crimson-glow border border-white/10',
    secondary: 'bg-arclune-surface hover:bg-arclune-card-hover text-arclune-text-primary border border-arclune-border-strong',
    ghost: 'bg-transparent hover:bg-white/5 text-arclune-text-secondary hover:text-arclune-text-primary',
    glass: 'frosted-glass hover:bg-white/10 text-arclune-text-primary'
  }[variant];

  return (
    <button
      className={`${baseStyles} ${sizeStyles} ${variantStyles} ${className}`}
      disabled={disabled}
      {...props}
    >
      {icon && <span className="shrink-0">{icon}</span>}
      {children}
    </button>
  );
};
