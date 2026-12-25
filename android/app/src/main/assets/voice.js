(() => {
  let seq = 0;
  const pending = new Map();
  const levelListeners = new Set();
  const autoStopListeners = new Set();
  const errorListeners = new Set();

  hiveVoice.addEventListener('message', (event) => {
    let parsed;
    try { parsed = JSON.parse(String(event.data || '')); } catch { return; }
    if (parsed.type === 'event') {
      if (parsed.event === 'level') {
        const level = typeof parsed.payload?.level === 'number' ? parsed.payload.level : 0;
        for (const listener of levelListeners) {
          try { listener(level); } catch { /* ignore */ }
        }
      } else if (parsed.event === 'autoStop') {
        const payload = parsed.payload || {};
        for (const listener of autoStopListeners) {
          try { listener(payload); } catch { /* ignore */ }
        }
      } else if (parsed.event === 'error') {
        const code = typeof parsed.payload?.code === 'string' ? parsed.payload.code : 'VOICE_START_FAILED';
        for (const listener of errorListeners) {
          try { listener(code); } catch { /* ignore */ }
        }
      }
      return;
    }
    const item = pending.get(parsed.id);
    if (!item) return;
    pending.delete(parsed.id);
    clearTimeout(item.timer);
    if (parsed.ok) item.resolve(parsed.result);
    else item.reject(new Error(parsed.error || 'VOICE_START_FAILED'));
  });

  function send(action, payload, timeoutMs) {
    return new Promise((resolve, reject) => {
      const id = String(++seq);
      const timer = setTimeout(() => {
        pending.delete(id);
        reject(new Error('VOICE_TIMEOUT'));
      }, timeoutMs);
      pending.set(id, { resolve, reject, timer });
      hiveVoice.postMessage(JSON.stringify({ id, action, payload }));
    });
  }

  Object.defineProperty(window, 'hiveNativeVoice', {
    configurable: false,
    writable: false,
    value: Object.freeze({
      available: true,
      start: async (options) => send('start', options || {}, 60000),
      stop: async () => send('stop', null, 15000),
      cancel: async () => {
        const result = await send('cancel', null, 5000);
        return result === true;
      },
      onLevel: (listener) => {
        if (typeof listener !== 'function') return () => {};
        levelListeners.add(listener);
        return () => { levelListeners.delete(listener); };
      },
      onAutoStop: (listener) => {
        if (typeof listener !== 'function') return () => {};
        autoStopListeners.add(listener);
        return () => { autoStopListeners.delete(listener); };
      },
      onError: (listener) => {
        if (typeof listener !== 'function') return () => {};
        errorListeners.add(listener);
        return () => { errorListeners.delete(listener); };
      },
    }),
  });
})();
