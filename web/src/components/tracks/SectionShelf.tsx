import React from 'react';
import { ChevronRight } from 'lucide-react';

export interface SectionShelfProps {
  title: React.ReactNode;
  subtitle?: string;
  onSeeAll?: () => void;
  children: React.ReactNode;
  className?: string;
}

export const SectionShelf: React.FC<SectionShelfProps> = ({
  title,
  subtitle,
  onSeeAll,
  children,
  className = ''
}) => {
  return (
    <section className={`mb-8 ${className}`}>
      {/* Header */}
      <div className="flex items-end justify-between mb-4 px-1">
        <div>
          <h2 className="text-xl font-bold tracking-tight text-arclune-text-primary">
            {title}
          </h2>
          {subtitle && (
            <p className="text-xs text-arclune-text-muted mt-0.5">
              {subtitle}
            </p>
          )}
        </div>

        {onSeeAll && (
          <button
            onClick={onSeeAll}
            className="group flex items-center gap-1 text-xs font-medium text-arclune-text-secondary hover:text-arclune-crimson-peak transition-colors select-none py-1"
          >
            <span>See all</span>
            <ChevronRight size={14} className="group-hover:translate-x-0.5 transition-transform" />
          </button>
        )}
      </div>

      {/* Children Content Grid / Rows */}
      {children}
    </section>
  );
};
