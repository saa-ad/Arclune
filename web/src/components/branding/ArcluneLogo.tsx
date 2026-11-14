import React from 'react';
import { ArcluneSymbol } from './ArcluneSymbol';

interface ArcluneLogoProps {
  collapsed?: boolean;
  className?: string;
  onClick?: () => void;
}

export const ArcluneLogo: React.FC<ArcluneLogoProps> = ({
  collapsed = false,
  className = '',
  onClick
}) => {
  return (
    <div
      onClick={onClick}
      className={`inline-flex items-center gap-3 cursor-pointer select-none transition-transform duration-200 active:scale-95 ${className}`}
      role="banner"
      aria-label="Arclune Home"
    >
      <ArcluneSymbol size={collapsed ? 32 : 36} variant="crimson" />
      {!collapsed && (
        <div className="flex flex-col">
          <span className="font-semibold tracking-[0.25em] text-arclune-text-primary text-[17px] leading-tight font-sans">
            ARCLUNE
          </span>
          <span className="text-[8.5px] font-medium tracking-[0.28em] text-arclune-crimson-peak/90 uppercase leading-none mt-0.5">
            Music Lives Here
          </span>
        </div>
      )}
    </div>
  );
};
