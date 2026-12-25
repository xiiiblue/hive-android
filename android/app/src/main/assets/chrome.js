(() => {
  if (typeof window.HiveNativeHaptic === 'undefined') {
    Object.defineProperty(window, 'HiveNativeHaptic', {
      value: Object.freeze({
        impact(style) {
          if (typeof style !== 'string' || !window.hiveHaptic) return;
          try {
            window.hiveHaptic.postMessage(style);
          } catch {
            /* 页面切换时忽略旧消息 */
          }
        },
      }),
      configurable: false,
      writable: false,
    });
  }

  const STYLE_ID = 'hive-android-edge-style';
  function ensureStyle() {
    if (document.getElementById(STYLE_ID) || !document.head) return;
    const style = document.createElement('style');
    style.id = STYLE_ID;
    style.textContent = `
      html:root.mobile-app.mobile-app {
        --mobile-safe-top: var(--hive-app-safe-top, env(safe-area-inset-top, 0px));
        --mobile-dock-bottom: max(12px, calc(var(--hive-app-safe-bottom, 0px) + 4px));
        --mobile-dock-clearance: calc(76px + var(--mobile-dock-bottom));
      }
      html.mobile-app .mobile-workbench:not(.is-keyboard-open) .mobile-tab-page {
        padding-block-end: max(24px, calc(var(--hive-app-safe-bottom, 0px) + 12px));
        scroll-padding-block-end: max(24px, calc(var(--hive-app-safe-bottom, 0px) + 12px));
      }
      html.mobile-app .mobile-workbench.mobile-conversation-screen:not(.is-keyboard-open) .conversation-compose-area {
        padding-bottom: max(10px, calc(var(--hive-app-safe-bottom, 0px) + 6px));
      }
      html.mobile-app .mobile-settings-menu,
      html.mobile-app .mobile-settings-detail,
      html.mobile-app .conversation-files-panel.is-mobile .files-panel-list {
        padding-bottom: max(24px, calc(var(--hive-app-safe-bottom, 0px) + 12px));
      }
      html.mobile-app .mobile-bottom-sheet.el-drawer {
        padding-bottom: max(12px, var(--hive-app-safe-bottom, 0px));
      }
      html.mobile-app .mobile-tools-panel {
        padding-bottom: max(12px, var(--hive-app-safe-bottom, 0px));
      }
      html.mobile-app .auth-shell {
        padding-top: var(--hive-app-safe-top, 0px);
        padding-bottom: var(--hive-app-safe-bottom, 0px);
      }
    `;
    document.head.append(style);
  }

  let lastPayload = '';
  function reportChrome() {
    if (!window.hiveChrome) return;
    const dark = document.documentElement.classList.contains('dark');
    const meta = document.querySelector('meta[name="theme-color"]:not([media])')
      || document.querySelector('meta[name="theme-color"]');
    const color = meta?.getAttribute('content') || (dark ? '#0d0e11' : '#f5f5f7');
    const payload = JSON.stringify({ dark, color });
    if (payload === lastPayload) return;
    lastPayload = payload;
    try {
      window.hiveChrome.postMessage(payload);
    } catch {
      /* 页面切换时忽略旧消息 */
    }
  }

  const observer = new MutationObserver(() => {
    ensureStyle();
    reportChrome();
  });

  function start() {
    ensureStyle();
    reportChrome();
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'style'] });
    if (document.head) {
      observer.observe(document.head, { childList: true, subtree: true, attributes: true, attributeFilter: ['content'] });
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start, { once: true });
  } else {
    start();
  }
})();
