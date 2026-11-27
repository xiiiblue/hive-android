(() => {
  let busy = false;
  function send(message) {
    return new Promise((resolve, reject) => {
      const timeout = setTimeout(() => {
        hiveFile.removeEventListener('message', reply);
        reject(new Error('Download timed out'));
      }, 8000);
      function reply(event) {
        clearTimeout(timeout);
        hiveFile.removeEventListener('message', reply);
        if (event.data === 'ok') resolve();
        else reject(new Error('Download rejected'));
      }
      hiveFile.addEventListener('message', reply);
      hiveFile.postMessage(JSON.stringify(message));
    });
  }
  function encoded(slice) {
    return new Promise((resolve, reject) => {
      const reader = new FileReader();
      reader.onerror = reject;
      reader.onload = () => resolve(reader.result.split(',')[1]);
      reader.readAsDataURL(slice);
    });
  }
  document.addEventListener('click', async (event) => {
    const link = event.target instanceof Element && event.target.closest('a[download]');
    if (!link || !link.href.startsWith('blob:')) return;
    event.preventDefault();
    if (busy) return;
    busy = true;
    try {
      const response = await fetch(link.href);
      if (!response.ok) throw new Error('Could not read the file');
      const file = await response.blob();
      await send({ action: 'start', size: file.size, name: link.download, type: file.type });
      for (let offset = 0; offset < file.size; offset += 192 * 1024) {
        const data = await encoded(file.slice(offset, offset + 192 * 1024));
        await send({ action: 'chunk', data });
      }
      await send({ action: 'finish' });
    } catch {
      try { await send({ action: 'fail' }); } catch { /* The page may have been closed. */ }
    } finally {
      busy = false;
    }
  }, true);
})();
