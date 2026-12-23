/* Fixed-viewport 2D Canvas renderer for zoomed isometric scenes (sender-block, iso-home, iso-room).
 * Eliminates CSS transform:scale() GPU tile eviction & getScreenCTM() layout reflows completely. */

const SPRITE_URLS = {
  light: {
    senderBlock: '/assets/baked/sender-block-light.webp?v=b252c7ab8163',
    isoHome: '/assets/baked/iso-home-light.webp?v=e25c5fdd2ef6',
    isoRoom: '/assets/baked/iso-room-light.webp?v=1f6513d362d2',
  },
  dark: {
    senderBlock: '/assets/baked/sender-block-dark.webp?v=5777fc91e877',
    isoHome: '/assets/baked/iso-home-dark.webp?v=350f6ccc5912',
    isoRoom: '/assets/baked/iso-room-dark.webp?v=21c319dc9f07',
  },
};

function loadSprite(url) {
  return new Promise((resolve) => {
    const img = new Image();
    img.decoding = 'async';
    img.onload = () => {
      if (typeof createImageBitmap === 'function') {
        createImageBitmap(img).then(resolve).catch(() => resolve(img));
      } else {
        resolve(img);
      }
    };
    img.onerror = () => resolve(null);
    img.src = url;
  });
}

function sizeCanvas(canvas, vw, vh) {
  if (!canvas) return null;
  const dpr = Math.min(2, window.devicePixelRatio || 1);
  const pw = Math.max(1, Math.round(vw * dpr));
  const ph = Math.max(1, Math.round(vh * dpr));
  if (canvas.width !== pw || canvas.height !== ph) {
    canvas.width = pw;
    canvas.height = ph;
  }
  const ctx = canvas.getContext('2d');
  if (ctx) ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  return { ctx, vw, vh };
}

export function createZoomCanvases({ blockCanvas, homeCanvas, roomCanvas, reduced = false } = {}) {
  const sprites = { senderBlock: null, isoHome: null, isoRoom: null };
  let ready = false;
  let dark = Boolean(window.matchMedia?.('(prefers-color-scheme: dark)').matches);
  let loadSeq = 0;

  async function loadTheme(isDark) {
    if (reduced) return false;
    dark = Boolean(isDark);
    const seq = ++loadSeq;
    const urls = dark ? SPRITE_URLS.dark : SPRITE_URLS.light;
    const [sb, ih, ir] = await Promise.all([
      loadSprite(urls.senderBlock),
      loadSprite(urls.isoHome),
      loadSprite(urls.isoRoom),
    ]);
    if (seq !== loadSeq) {
      sb?.close?.(); ih?.close?.(); ir?.close?.();
      return ready;
    }
    if (sb && ih && ir) {
      if (sprites.senderBlock && sprites.senderBlock !== sb) sprites.senderBlock.close?.();
      if (sprites.isoHome && sprites.isoHome !== ih) sprites.isoHome.close?.();
      if (sprites.isoRoom && sprites.isoRoom !== ir) sprites.isoRoom.close?.();
      sprites.senderBlock = sb;
      sprites.isoHome = ih;
      sprites.isoRoom = ir;
      ready = true;
      document.body.dataset.zoomCanvas = '1';
    }
    return ready;
  }

  function clear(canvas) {
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (ctx) {
      ctx.save();
      ctx.setTransform(1, 0, 0, 1, 0, 0);
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      ctx.restore();
    }
    canvas.style.visibility = 'hidden';
  }

  function drawBlock({ vis, op, vw, vh, mobile, tx, ty, scale }) {
    if (!ready || !blockCanvas || !sprites.senderBlock) return false;
    if (!vis || op <= 0.002) { clear(blockCanvas); return true; }
    const sized = sizeCanvas(blockCanvas, vw, vh);
    if (!sized?.ctx) return false;
    const { ctx } = sized;
    ctx.clearRect(0, 0, vw, vh);
    const baseW = mobile ? Math.min(vw * 1.38, 620) : Math.min(1220, vw * 0.96, Math.max(240, vh - 155) * 1.56);
    const baseH = baseW * (820 / 1280);
    const dw = baseW * scale;
    const dh = baseH * scale;
    const dx = vw * 0.5 + tx - dw * 0.5;
    const dy = vh * (mobile ? 0.52 : 0.53) + ty - dh * 0.4756;
    ctx.save();
    ctx.globalAlpha = Math.max(0, Math.min(1, op));
    ctx.drawImage(sprites.senderBlock, dx, dy, dw, dh);
    ctx.restore();
    blockCanvas.style.visibility = 'visible';
    return true;
  }

  function homeRect(vw, vh, mobile, tx, ty, scale) {
    const baseW = mobile ? Math.min(vw * 1.40, 620) : Math.min(1080, vw * 0.95, Math.max(240, vh - 150) * 1.31);
    const baseH = baseW * (840 / 1100);
    const dw = baseW * scale;
    const dh = baseH * scale;
    const dx = vw * 0.5 + tx - dw * 0.4052;
    const dy = vh * (mobile ? 0.52 : 0.53) + ty - dh * 0.4907;
    return { dx, dy, dw, dh };
  }

  function drawHome({ vis, op, vw, vh, mobile, tx, ty, scale }) {
    if (!ready || !homeCanvas || !sprites.isoHome) return null;
    const rect = homeRect(vw, vh, mobile, tx, ty, scale);
    if (!vis || op <= 0.002) { clear(homeCanvas); return rect; }
    const sized = sizeCanvas(homeCanvas, vw, vh);
    if (!sized?.ctx) return null;
    const { ctx } = sized;
    ctx.clearRect(0, 0, vw, vh);
    ctx.save();
    ctx.globalAlpha = Math.max(0, Math.min(1, op));
    ctx.drawImage(sprites.isoHome, rect.dx, rect.dy, rect.dw, rect.dh);
    ctx.restore();
    homeCanvas.style.visibility = 'visible';
    return rect;
  }

  function drawRoom({ vis, op, vw, vh, mobile, anchorShiftX, anchorShiftY, camRot, camZoom, focusX, focusY }) {
    if (!ready || !roomCanvas || !sprites.isoRoom) return false;
    if (!vis || op <= 0.004) { clear(roomCanvas); return true; }
    const sized = sizeCanvas(roomCanvas, vw, vh);
    if (!sized?.ctx) return false;
    const { ctx } = sized;
    ctx.clearRect(0, 0, vw, vh);
    const baseW = mobile ? Math.min(vw * 1.66, 720) : Math.min(1320, vw * 0.98, Math.max(240, vh - 150) * 1.66);
    const baseH = baseW * (840 / 1400);
    ctx.save();
    ctx.globalAlpha = Math.max(0, Math.min(1, op));
    ctx.translate(vw * 0.5 + anchorShiftX, vh * (mobile ? 0.52 : 0.53) + anchorShiftY);
    if (camRot) ctx.rotate((camRot * Math.PI) / 180);
    ctx.scale(camZoom, camZoom);
    ctx.translate(-focusX, -focusY);
    ctx.drawImage(sprites.isoRoom, -baseW * 0.5, -baseH * 0.5, baseW, baseH);
    ctx.restore();
    roomCanvas.style.visibility = 'visible';
    return true;
  }

  return {
    isReady: () => ready,
    load: () => loadTheme(dark),
    setDark: (isDark) => loadTheme(isDark),
    drawBlock,
    drawHome,
    drawRoom,
    clearAll: () => { clear(blockCanvas); clear(homeCanvas); clear(roomCanvas); },
  };
}
