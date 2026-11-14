import React from 'react';
import { Home, Compass, Search, Library } from 'lucide-react';
import { NavView } from '../../types';

export interface MobileBottomNavProps {
  currentView: NavView;
  onNavigate: (view: NavView) => void;
}

export const MobileBottomNav: React.FC<MobileBottomNavProps> = ({
  currentView,
  onNavigate
}) => {
  const tabs = [
    { id: 'home' as NavView, label: 'Home', icon: Home },
    { id: 'discover' as NavView, label: 'Discover', icon: Compass },
    { id: 'search' as NavView, label: 'Search', icon: Search },
    { id: 'library' as NavView, label: 'Library', icon: Library }
  ];

  return (
    <nav
      className="md:hidden fixed bottom-0 left-0 right-0 h-[60px] bg-arclune-bg-secondary/90 backdrop-blur-2xl border-t border-arclune-border-strong flex items-center justify-around px-4 z-40 select-none"
      aria-label="Mobile Navigation"
    >
      {tabs.map((tab) => {
        const Icon = tab.icon;
        const isActive = currentView === tab.id || (tab.id === 'library' && (currentView === 'liked' || currentView === 'playlist'));

        return (
          <button
            key={tab.id}
            onClick={() => onNavigate(tab.id)}
            className={`flex flex-col items-center justify-center flex-1 py-1 transition-all duration-150 active:scale-95 ${
              isActive ? 'text-arclune-crimson-peak' : 'text-arclune-text-muted hover:text-arclune-text-secondary'
            }`}
          >
            <Icon size={20} className={isActive ? 'text-arclune-crimson' : ''} />
            <span className={`text-[10px] mt-1 ${isActive ? 'font-semibold' : 'font-medium'}`}>
              {tab.label}
            </span>
          </button>
        );
      })}
    </nav>
  );
};
