(() => {
  let seq = 0;
  const pending = new Map();
  hiveNavigation.addEventListener('message', (event) => {
    let parsed;
    try { parsed = JSON.parse(String(event.data || '')); } catch { return; }
    const item = pending.get(parsed.id);
    if (!item) return;
    pending.delete(parsed.id);
    clearTimeout(item.timer);
    if (parsed.ok) item.resolve(parsed.result);
    else item.reject(new Error(parsed.error || 'MAP_NAVIGATION_FAILED'));
  });
  function send(action, payload) {
    return new Promise((resolve, reject) => {
      const id = String(++seq);
      const timer = setTimeout(() => {
        pending.delete(id);
        reject(new Error('MAP_NAVIGATION_TIMEOUT'));
      }, 6000);
      pending.set(id, { resolve, reject, timer });
      hiveNavigation.postMessage(JSON.stringify({ id, action, payload }));
    });
  }
  Object.defineProperty(window, 'hiveNativeNavigation', {
    configurable: false,
    writable: false,
    value: Object.freeze({
      availableApps: async () => {
        const result = await send('available', null);
        return Array.isArray(result) ? result : [];
      },
      open: async (payload) => {
        const result = await send('open', payload);
        return result === true;
      },
    }),
  });
})();
