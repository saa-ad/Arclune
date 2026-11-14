import React from 'react';
import { LucideIcon } from 'lucide-react';
import { Button } from './Button';

export interface EmptyStateProps {
  icon: LucideIcon;
  title: string;
  description: string;
  actionLabel?: string;
  onAction?: () => void;
  className?: string;
}

export const EmptyState: React.FC<EmptyStateProps> = ({
  icon: Icon,
  title,
  description,
  actionLabel,
  onAction,
  className = ''
}) => {
  return (
    <div
      className={`flex flex-col items-center justify-center p-8 md:p-12 text-center rounded-3xl bg-arclune-surface/40 border border-arclune-border-strong/60 max-w-lg mx-auto ${className}`}
    >
      <div className="w-16 h-16 rounded-2xl bg-gradient-to-br from-arclune-crimson/20 to-transparent border border-arclune-crimson/30 flex items-center justify-center mb-5 text-arclune-crimson-peak shadow-crimson-sm">
        <Icon size={28} />
      </div>
      <h3 className="text-lg font-semibold text-arclune-text-primary mb-2">
        {title}
      </h3>
      <p className="text-sm text-arclune-text-muted leading-relaxed max-w-sm mb-6">
        {description}
      </p>
      {actionLabel && onAction && (
        <Button variant="primary" size="md" onClick={onAction}>
          {actionLabel}
        </Button>
      )}
    </div>
  );
};
