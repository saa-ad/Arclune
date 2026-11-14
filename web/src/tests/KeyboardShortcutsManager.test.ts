import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { KeyboardShortcutsManager, KeyboardShortcutsHandlers } from '../services/system/KeyboardShortcutsManager';

describe('KeyboardShortcutsManager', () => {
  let manager: KeyboardShortcutsManager;
  let handlers: KeyboardShortcutsHandlers;
  let target: EventTarget;

  beforeEach(() => {
    vi.restoreAllMocks();
    target = new EventTarget();
    handlers = {
      onPlayPauseToggle: vi.fn(),
      onSeekBackward: vi.fn(),
      onSeekForward: vi.fn(),
      onSkipNext: vi.fn(),
      onSkipPrevious: vi.fn(),
      onMuteToggle: vi.fn(),
      onFocusSearch: vi.fn(),
      onToggleLyrics: vi.fn(),
      onToggleQueue: vi.fn(),
      onDismissModal: vi.fn()
    };
    manager = new KeyboardShortcutsManager(handlers, target);
  });

  afterEach(() => {
    manager.destroy();
  });

  const dispatchKey = (init: Partial<KeyboardEvent> & { key: string }) => {
    const event = new Event('keydown') as any;
    event.code = init.code || init.key;
    event.key = init.key;
    event.shiftKey = !!init.shiftKey;
    event.preventDefault = vi.fn();
    Object.defineProperty(event, 'target', {
      value: init.target || target,
      configurable: true
    });
    target.dispatchEvent(event);
    return event;
  };

  it('triggers play/pause toggle on Spacebar press', () => {
    const ev = dispatchKey({ code: 'Space', key: ' ' });
    expect(handlers.onPlayPauseToggle).toHaveBeenCalledTimes(1);
    expect(ev.preventDefault).toHaveBeenCalled();
  });

  it('triggers seek backward and forward 5s on ArrowLeft and ArrowRight', () => {
    dispatchKey({ key: 'ArrowLeft' });
    expect(handlers.onSeekBackward).toHaveBeenCalledWith(5);

    dispatchKey({ key: 'ArrowRight' });
    expect(handlers.onSeekForward).toHaveBeenCalledWith(5);
  });

  it('triggers skip next and skip previous on Shift + Arrow keys', () => {
    dispatchKey({ key: 'ArrowRight', shiftKey: true });
    expect(handlers.onSkipNext).toHaveBeenCalledTimes(1);

    dispatchKey({ key: 'ArrowLeft', shiftKey: true });
    expect(handlers.onSkipPrevious).toHaveBeenCalledTimes(1);
  });

  it('triggers mute toggle on M key', () => {
    dispatchKey({ key: 'm' });
    expect(handlers.onMuteToggle).toHaveBeenCalledTimes(1);
  });

  it('triggers focus search on Slash (/) key', () => {
    dispatchKey({ key: '/' });
    expect(handlers.onFocusSearch).toHaveBeenCalledTimes(1);
  });

  it('triggers dismiss modal on Escape key', () => {
    dispatchKey({ key: 'Escape' });
    expect(handlers.onDismissModal).toHaveBeenCalledTimes(1);
  });

  it('ignores media shortcut keys when user is typing in an input element', () => {
    const mockInput = {
      tagName: 'INPUT',
      isContentEditable: false,
      getAttribute: () => null
    };

    dispatchKey({ code: 'Space', key: ' ', target: mockInput as any });

    // Media toggle must not be called when typing space in an input
    expect(handlers.onPlayPauseToggle).not.toHaveBeenCalled();
  });

  it('removes listener and stops responding after destroy()', () => {
    manager.destroy();

    dispatchKey({ code: 'Space', key: ' ' });
    expect(handlers.onPlayPauseToggle).not.toHaveBeenCalled();
  });
});
