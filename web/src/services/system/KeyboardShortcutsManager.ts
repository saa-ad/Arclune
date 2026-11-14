export interface KeyboardShortcutsHandlers {
  onPlayPauseToggle: () => void;
  onSeekBackward: (seconds: number) => void;
  onSeekForward: (seconds: number) => void;
  onSkipNext: () => void;
  onSkipPrevious: () => void;
  onMuteToggle: () => void;
  onFocusSearch?: () => void;
  onToggleLyrics?: () => void;
  onToggleQueue?: () => void;
  onDismissModal?: () => void;
}

export class KeyboardShortcutsManager {
  private handlers: KeyboardShortcutsHandlers;
  private isEnabled: boolean = true;
  private target: EventTarget | null = null;

  constructor(handlers: KeyboardShortcutsHandlers, target?: EventTarget) {
    this.handlers = handlers;
    this.target = target || (typeof window !== 'undefined' ? window : null);
    if (this.target) {
      this.target.addEventListener('keydown', this.handleKeyDown as EventListener);
    }
  }

  public setHandlers(handlers: KeyboardShortcutsHandlers): void {
    this.handlers = handlers;
  }

  public setEnabled(enabled: boolean): void {
    this.isEnabled = enabled;
  }

  private isTypingTarget(target: EventTarget | null): boolean {
    if (!target) return false;
    const anyTarget = target as any;
    const tag = anyTarget.tagName?.toLowerCase();
    return (
      tag === 'input' ||
      tag === 'textarea' ||
      tag === 'select' ||
      anyTarget.isContentEditable ||
      anyTarget.getAttribute?.('role') === 'textbox'
    );
  }

  public handleKeyDown = (e: KeyboardEvent): void => {
    if (!this.isEnabled) return;

    const isTyping = this.isTypingTarget(e.target);

    // Escape always handles dismissing active modals or menus
    if (e.key === 'Escape') {
      this.handlers.onDismissModal?.();
      return;
    }

    // If user is currently typing in an input field, do not trigger media shortcuts
    if (isTyping) {
      return;
    }

    // Spacebar: Play / Pause toggle
    if (e.code === 'Space' || e.key === ' ') {
      e.preventDefault?.();
      this.handlers.onPlayPauseToggle();
      return;
    }

    // Arrow keys: Seek backward (Left) and forward (Right) 5s
    if (e.key === 'ArrowLeft' && !e.shiftKey) {
      e.preventDefault?.();
      this.handlers.onSeekBackward(5);
      return;
    }

    if (e.key === 'ArrowRight' && !e.shiftKey) {
      e.preventDefault?.();
      this.handlers.onSeekForward(5);
      return;
    }

    // Shift + Arrow keys: Skip Next / Previous
    if (e.key === 'ArrowRight' && e.shiftKey) {
      e.preventDefault?.();
      this.handlers.onSkipNext();
      return;
    }

    if (e.key === 'ArrowLeft' && e.shiftKey) {
      e.preventDefault?.();
      this.handlers.onSkipPrevious();
      return;
    }

    // M: Mute / Unmute
    if (e.key === 'm' || e.key === 'M') {
      e.preventDefault?.();
      this.handlers.onMuteToggle();
      return;
    }

    // L: Toggle Lyrics
    if (e.key === 'l' || e.key === 'L') {
      e.preventDefault?.();
      this.handlers.onToggleLyrics?.();
      return;
    }

    // Q: Toggle Queue
    if (e.key === 'q' || e.key === 'Q') {
      e.preventDefault?.();
      this.handlers.onToggleQueue?.();
      return;
    }

    // Slash (/): Focus search
    if (e.key === '/') {
      e.preventDefault?.();
      this.handlers.onFocusSearch?.();
      return;
    }
  };

  public destroy(): void {
    if (this.target) {
      this.target.removeEventListener('keydown', this.handleKeyDown as EventListener);
      this.target = null;
    }
  }
}
