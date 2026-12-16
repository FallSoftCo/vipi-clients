/**
 * Vipi In-App Immersion Browser DOM Engine (Phase 5B Spike 1).
 *
 * Viewport-aware DOM translation & hold-to-reveal engine designed for strict
 * UX safety:
 * - Observes prose blocks via IntersectionObserver and walks eligible Text nodes
 *   with TreeWalker (skipping code, inputs, media, hidden, and form controls).
 * - Stores original vs. immersed text in a node registry so toggling Off or
 *   Hold-to-Reveal restores exact originals without mutating page state.
 * - Supports both safe in-place Text.nodeValue patching (with CSS Custom
 *   Highlight API for Shallow word pills) and optional wrapper-span mode so the
 *   test suite can verify virtual-DOM framework compatibility empirically.
 * - Never hijacks <a>, <button>, <input>, <textarea>, <select>, <video>,
 *   <code>, <pre>, [contenteditable], scrolling, or text selection.
 */
(function initVipiImmersion(globalScope) {
  "use strict";

  if (globalScope.__vipiImmersion && globalScope.__vipiImmersion.__installed) {
    return globalScope.__vipiImmersion;
  }

  const SKIP_TAGS = new Set([
    "SCRIPT",
    "STYLE",
    "NOSCRIPT",
    "TEMPLATE",
    "SVG",
    "MATH",
    "CANVAS",
    "IFRAME",
    "OBJECT",
    "EMBED",
    "CODE",
    "PRE",
    "KBD",
    "SAMP",
    "VAR",
    "TEXTAREA",
    "INPUT",
    "SELECT",
    "OPTION",
    "OPTGROUP",
    "DATALIST",
    "VIDEO",
    "AUDIO",
    "MAP",
    "AREA",
    "PROGRESS",
    "METER",
    "HEAD",
    "TITLE",
    "META",
    "LINK",
  ]);

  const INTERACTIVE_SELECTOR = [
    "a",
    "button",
    "input",
    "textarea",
    "select",
    "option",
    "label",
    "summary",
    "details",
    "video",
    "audio",
    "code",
    "pre",
    "[contenteditable]",
    '[role="button"]',
    '[role="link"]',
    '[role="tab"]',
    '[role="menuitem"]',
    '[role="switch"]',
    '[role="checkbox"]',
    '[role="radio"]',
    '[role="textbox"]',
    '[role="combobox"]',
    "[onclick]",
  ].join(",");

  const SKIP_SUBTREE_SELECTOR = [
    '[contenteditable=""]',
    '[contenteditable="true"]',
    '[contenteditable="plaintext-only"]',
    '[translate="no"]',
    ".notranslate",
    '[aria-hidden="true"]',
    ".vipi-no-immersion",
    '[data-vipi-skip="true"]',
  ].join(",");

  const BLOCK_SELECTOR = [
    "p",
    "h1",
    "h2",
    "h3",
    "h4",
    "h5",
    "h6",
    "li",
    "dt",
    "dd",
    "blockquote",
    "figcaption",
    "caption",
    "summary",
    "th",
    "td",
    "label",
    "article",
    "section",
    "main",
    "aside",
    "header",
    "footer",
    "nav",
    "div",
    "span",
  ].join(",");

  const DEFAULT_CONFIG = {
    mode: "shallow", // "off" | "shallow" | "deep"
    sourceLanguage: "en",
    targetLanguage: "es",
    mutationStrategy: "inplace-text", // "inplace-text" | "wrap-span"
    skipButtons: true,
    skipNavChrome: true,
    useBlockSlotsForInlineLinks: false,
    rootMargin: "120px 0px",
    batchMaxNodes: 20,
    batchMaxChars: 3600,
    maxSingleSegmentChars: 4000,
    holdDelayMs: 320,
    moveTolerancePx: 8,
    maxFrameworkRewrites: 3,
    frameworkRewriteWindowMs: 2000,
    palette: {
      practiceFill: "#F6DB8D",
      practiceInk: "#56380C",
      highlightBorder: "#C99A2E",
    },
  };

  let config = { ...DEFAULT_CONFIG, palette: { ...DEFAULT_CONFIG.palette } };
  let androidPort = null;
  let directSender = null;
  let installed = false;
  let isRevealed = false;
  let isApplyingInternalMutation = false;
  let nextNodeId = 1;
  let nextBlockId = 1;
  let nextBatchId = 1;
  let batchTimer = null;
  let mutationTimer = null;
  let holdTimer = null;
  let holdStart = null;
  let activePointerId = null;

  const nodeById = new Map(); // id -> Entry
  const idByNode = new WeakMap(); // Text -> id
  const wrapperById = new Map(); // id -> HTMLSpanElement (when wrap-span mode)
  const blockById = new Map(); // blockId -> BlockEntry (for blockSlots experiment)
  const idByBlockEl = new WeakMap(); // Element -> blockId
  const observedContainers = new WeakSet();
  const visibleContainers = new Set();
  const pendingNodeIds = new Set();
  const pendingMutations = new Set();
  const inFlightBatches = new Map(); // batchId -> { ids, startedAt }

  let intersectionObserver = null;
  let mutationObserver = null;
  let styleElement = null;
  let adoptedSheet = null;
  let highlightInstance = null;

  const metrics = {
    discoveredNodes: 0,
    observedContainersCount: 0,
    visibleContainersCount: 0,
    translatedNodes: 0,
    translatedBatches: 0,
    skippedHidden: 0,
    skippedNonText: 0,
    skippedInteractive: 0,
    frameworkRewrites: 0,
    frameworkConflicts: 0,
    styleInjectionMethod: "none", // "adoptedStyleSheets" | "styleElement" | "blocked"
    cspStyleBlocked: false,
    holdActivations: 0,
    holdAbortedByMove: 0,
    holdAbortedByInteractive: 0,
    holdAbortedBySelection: 0,
    errors: [],
  };

  function postToHost(payload) {
    try {
      if (directSender) {
        directSender(payload);
        return;
      }
      if (androidPort) {
        androidPort.postMessage(JSON.stringify(payload));
        return;
      }
      if (
        globalScope.webkit &&
        globalScope.webkit.messageHandlers &&
        globalScope.webkit.messageHandlers.vipiImmersion
      ) {
        globalScope.webkit.messageHandlers.vipiImmersion.postMessage(JSON.stringify(payload));
      }
    } catch (err) {
      recordError("postToHost", err);
    }
  }

  function recordError(where, err) {
    const message = err && err.message ? err.message : String(err);
    metrics.errors.push({ where, message, at: Date.now() });
    if (metrics.errors.length > 50) metrics.errors.shift();
  }

  function runInternalMutation(fn) {
    const prev = isApplyingInternalMutation;
    isApplyingInternalMutation = true;
    try {
      return fn();
    } finally {
      isApplyingInternalMutation = prev;
    }
  }

  function detectDarkPage() {
    try {
      const target = document.body || document.documentElement;
      if (!target || typeof globalScope.getComputedStyle !== "function") return false;
      const bg = globalScope.getComputedStyle(target).backgroundColor || "";
      const m = bg.match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([\d.]+))?\s*\)/i);
      if (!m) return false;
      const alpha = m[4] === undefined ? 1 : parseFloat(m[4]);
      if (alpha < 0.25) return false;
      const r = parseInt(m[1], 10);
      const g = parseInt(m[2], 10);
      const b = parseInt(m[3], 10);
      const luminance = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255;
      return luminance < 0.35;
    } catch (_err) {
      return false;
    }
  }

  function buildStylesheetText() {
    const dark = detectDarkPage();
    const fill = dark ? "rgba(246, 219, 141, 0.24)" : config.palette.practiceFill;
    const ink = dark ? "#FCEBB6" : config.palette.practiceInk;
    return [
      "::highlight(vipi-shallow-word) {",
      `  background-color: ${fill};`,
      `  color: ${ink};`,
      "}",
      ".vipi-immersed-word {",
      `  background-color: ${fill};`,
      `  color: ${ink};`,
      "  border-radius: 3px;",
      "  padding: 0 2px;",
      "  transition: opacity 120ms linear;",
      "}",
      ".vipi-immersed-segment {",
      "  transition: opacity 120ms linear;",
      "}",
      ".vipi-immersion-revealing .vipi-immersed-word,",
      ".vipi-immersion-revealing .vipi-immersed-segment {",
      "  opacity: 0.72;",
      "}",
      "@media (prefers-reduced-motion: reduce) {",
      "  .vipi-immersed-word, .vipi-immersed-segment {",
      "    transition: none !important;",
      "  }",
      "}",
    ].join("\n");
  }

  function injectStyles() {
    const css = buildStylesheetText();
    // Try constructable stylesheets first (less DOM pollution, often survives style-src constraints better)
    if (typeof CSSStyleSheet !== "undefined" && Array.isArray(document.adoptedStyleSheets)) {
      try {
        if (!adoptedSheet) {
          adoptedSheet = new CSSStyleSheet();
        }
        adoptedSheet.replaceSync(css);
        if (!document.adoptedStyleSheets.includes(adoptedSheet)) {
          document.adoptedStyleSheets = [...document.adoptedStyleSheets, adoptedSheet];
        }
        metrics.styleInjectionMethod = "adoptedStyleSheets";
        metrics.cspStyleBlocked = false;
        return;
      } catch (_err) {
        // Fall through to <style> tag attempt
      }
    }

    try {
      if (!styleElement) {
        styleElement = document.createElement("style");
        styleElement.setAttribute("data-vipi-immersion-style", "true");
        (document.head || document.documentElement).appendChild(styleElement);
      }
      styleElement.textContent = css;
      // Verify whether CSP blocked sheet application
      if (!styleElement.sheet) {
        metrics.styleInjectionMethod = "blocked";
        metrics.cspStyleBlocked = true;
      } else {
        metrics.styleInjectionMethod = "styleElement";
        metrics.cspStyleBlocked = false;
      }
    } catch (err) {
      metrics.styleInjectionMethod = "blocked";
      metrics.cspStyleBlocked = true;
      recordError("injectStyles", err);
    }
  }

  function removeStyles() {
    if (adoptedSheet && Array.isArray(document.adoptedStyleSheets)) {
      try {
        document.adoptedStyleSheets = document.adoptedStyleSheets.filter((s) => s !== adoptedSheet);
      } catch (_err) {}
    }
    if (styleElement && styleElement.parentNode) {
      styleElement.parentNode.removeChild(styleElement);
    }
    styleElement = null;
    clearHighlights();
  }

  function clearHighlights() {
    if (typeof CSS !== "undefined" && CSS.highlights && highlightInstance) {
      try {
        CSS.highlights.delete("vipi-shallow-word");
      } catch (_err) {}
      highlightInstance = null;
    }
  }

  function refreshCssHighlights() {
    if (
      config.mutationStrategy !== "inplace-text" ||
      config.mode !== "shallow" ||
      isRevealed ||
      typeof CSS === "undefined" ||
      !CSS.highlights ||
      typeof Highlight === "undefined"
    ) {
      clearHighlights();
      return;
    }

    const ranges = [];
    for (const entry of nodeById.values()) {
      if (!entry.node || !entry.node.isConnected) continue;
      if (!entry.highlights || entry.highlights.length === 0) continue;
      const len = entry.node.nodeValue ? entry.node.nodeValue.length : 0;
      for (const span of entry.highlights) {
        if (span.start >= 0 && span.end <= len && span.start < span.end) {
          try {
            const range = document.createRange();
            range.setStart(entry.node, span.start);
            range.setEnd(entry.node, span.end);
            ranges.push(range);
          } catch (_err) {}
        }
      }
    }

    if (ranges.length === 0) {
      clearHighlights();
      return;
    }

    try {
      highlightInstance = new Highlight(...ranges);
      CSS.highlights.set("vipi-shallow-word", highlightInstance);
    } catch (err) {
      recordError("refreshCssHighlights", err);
    }
  }

  function isElementVisible(el) {
    if (!el || !el.isConnected) return false;
    let cur = el;
    while (cur && cur.nodeType === Node.ELEMENT_NODE) {
      if (SKIP_TAGS.has(cur.tagName)) return false;
      const style = globalScope.getComputedStyle ? globalScope.getComputedStyle(cur) : null;
      if (style) {
        if (style.display === "none" || style.visibility === "hidden") return false;
      }
      cur = cur.parentElement;
    }
    return true;
  }

  function isSkippedAncestry(el) {
    let cur = el;
    while (cur && cur.nodeType === Node.ELEMENT_NODE) {
      if (SKIP_TAGS.has(cur.tagName)) return true;
      if (config.skipButtons && (cur.tagName === "BUTTON" || cur.getAttribute("role") === "button")) {
        return true;
      }
      if (config.skipNavChrome && (cur.tagName === "NAV" || cur.closest("nav"))) {
        return true;
      }
      if (cur.matches && cur.matches(SKIP_SUBTREE_SELECTOR)) return true;
      cur = cur.parentElement;
    }
    return false;
  }

  function isEligibleTextContent(text) {
    if (!text) return false;
    const trimmed = text.trim();
    if (!trimmed) return false;
    // Must contain at least one Unicode letter
    if (!/\p{L}/u.test(trimmed)) return false;
    // Skip standalone URLs, email addresses, handles, hashtags
    if (/^(?:https?:\/\/\S+|www\.\S+|\S+@\S+\.\S+|[@#][A-Za-z0-9_]+)$/i.test(trimmed)) {
      return false;
    }
    return true;
  }

  function isInteractiveTarget(target) {
    if (!target) return false;
    const el = target.nodeType === Node.ELEMENT_NODE ? target : target.parentElement;
    if (!el || !el.closest) return false;
    return Boolean(el.closest(INTERACTIVE_SELECTOR));
  }

  function getProseContainer(textNode) {
    let cur = textNode.parentElement;
    while (cur && cur !== document.body && cur !== document.documentElement) {
      const tag = cur.tagName;
      if (
        tag === "P" ||
        tag === "LI" ||
        tag === "H1" ||
        tag === "H2" ||
        tag === "H3" ||
        tag === "H4" ||
        tag === "H5" ||
        tag === "H6" ||
        tag === "BLOCKQUOTE" ||
        tag === "FIGCAPTION" ||
        tag === "TD" ||
        tag === "TH" ||
        tag === "DT" ||
        tag === "DD" ||
        tag === "LABEL" ||
        tag === "SUMMARY" ||
        tag === "DIV" ||
        tag === "SECTION" ||
        tag === "ARTICLE"
      ) {
        return cur;
      }
      cur = cur.parentElement;
    }
    return textNode.parentElement || document.body;
  }

  function isInViewport(el) {
    if (!el || !el.getBoundingClientRect) return false;
    const rect = el.getBoundingClientRect();
    const vh = globalScope.innerHeight || document.documentElement.clientHeight || 800;
    const vw = globalScope.innerWidth || document.documentElement.clientWidth || 390;
    return rect.width > 0 && rect.height > 0 && rect.bottom >= -120 && rect.top <= vh + 120 && rect.right >= 0 && rect.left <= vw;
  }

  function registerTextNode(textNode) {
    if (!textNode || textNode.nodeType !== Node.TEXT_NODE || !textNode.isConnected) return null;
    const parent = textNode.parentElement;
    if (!parent) return null;
    if (parent.closest && parent.closest(".vipi-immersed-segment, .vipi-immersed-word")) {
      return null;
    }
    if (isSkippedAncestry(parent)) {
      metrics.skippedInteractive++;
      return null;
    }
    if (!isElementVisible(parent)) {
      metrics.skippedHidden++;
      return null;
    }
    const raw = textNode.nodeValue;
    if (!isEligibleTextContent(raw)) {
      metrics.skippedNonText++;
      return null;
    }

    let id = idByNode.get(textNode);
    if (id && nodeById.has(id)) {
      return nodeById.get(id);
    }

    id = "t" + nextNodeId++;
    const entry = {
      id,
      node: textNode,
      originalText: raw,
      immersedText: null,
      highlights: [], // [{ start, end }]
      modeApplied: null,
      status: "discovered", // "discovered" | "queued" | "pending" | "ready" | "conflict"
      rewrites: [],
      container: getProseContainer(textNode),
    };
    idByNode.set(textNode, id);
    nodeById.set(id, entry);
    metrics.discoveredNodes++;
    return entry;
  }

  function observeContainer(container) {
    if (!container || observedContainers.has(container)) return;
    observedContainers.add(container);
    metrics.observedContainersCount++;
    if (intersectionObserver) {
      intersectionObserver.observe(container);
    }
    if (isInViewport(container)) {
      visibleContainers.add(container);
      enqueueContainer(container);
    }
  }

  function discoverSubtree(root) {
    if (!root || config.mode === "off") return;
    const rootEl = root.nodeType === Node.ELEMENT_NODE ? root : root.parentElement;
    if (!rootEl || isSkippedAncestry(rootEl)) return;

    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, {
      acceptNode(node) {
        const p = node.parentElement;
        if (!p) return NodeFilter.FILTER_REJECT;
        if (p.closest && p.closest(".vipi-immersed-segment, .vipi-immersed-word")) {
          return NodeFilter.FILTER_REJECT;
        }
        if (isSkippedAncestry(p)) return NodeFilter.FILTER_REJECT;
        if (!isEligibleTextContent(node.nodeValue)) return NodeFilter.FILTER_SKIP;
        return NodeFilter.FILTER_ACCEPT;
      },
    });

    let current;
    const touchedContainers = new Set();
    while ((current = walker.nextNode())) {
      const entry = registerTextNode(current);
      if (entry && entry.container) {
        touchedContainers.add(entry.container);
      }
    }
    for (const c of touchedContainers) {
      observeContainer(c);
    }
    metrics.visibleContainersCount = visibleContainers.size;
  }

  function enqueueContainer(container) {
    if (config.mode === "off" || !container || !container.isConnected) return;
    if (config.useBlockSlotsForInlineLinks && config.mode === "deep") {
      enqueueBlockWithInlineSlots(container);
      return;
    }
    const walker = document.createTreeWalker(container, NodeFilter.SHOW_TEXT);
    let node;
    while ((node = walker.nextNode())) {
      let id = idByNode.get(node);
      if (!id) {
        const created = registerTextNode(node);
        id = created ? created.id : null;
      }
      if (!id) continue;
      const entry = nodeById.get(id);
      if (!entry || entry.status === "conflict") continue;
      if (entry.container && entry.container !== container) continue;
      if (entry.status === "discovered" || entry.modeApplied !== config.mode) {
        entry.status = "queued";
        pendingNodeIds.add(id);
      }
    }
    scheduleBatchFlush();
  }

  // Optional experiment: serialize prose container with ⟦0⟧...⟦/0⟧ markers around inline <a>
  function enqueueBlockWithInlineSlots(container) {
    if (isSkippedAncestry(container) || !isElementVisible(container)) return;
    const anchorChildren = Array.from(container.children).filter((c) => c.tagName === "A");
    if (anchorChildren.length === 0) {
      // No inline anchors: translate normally
      const walker = document.createTreeWalker(container, NodeFilter.SHOW_TEXT);
      let node;
      while ((node = walker.nextNode())) {
        const entry = registerTextNode(node);
        if (entry && (entry.status === "discovered" || entry.modeApplied !== config.mode)) {
          entry.status = "queued";
          pendingNodeIds.add(entry.id);
        }
      }
      scheduleBatchFlush();
      return;
    }

    let blockId = idByBlockEl.get(container);
    if (!blockId) {
      blockId = "b" + nextBlockId++;
      idByBlockEl.set(container, blockId);
      const slots = [];
      let serialized = "";
      for (const child of container.childNodes) {
        if (child.nodeType === Node.TEXT_NODE) {
          serialized += child.nodeValue;
        } else if (child.nodeType === Node.ELEMENT_NODE && child.tagName === "A") {
          const idx = slots.length;
          slots.push({
            index: idx,
            href: child.getAttribute("href"),
            outerHTML: child.outerHTML,
            originalInnerText: child.textContent,
          });
          serialized += `⟦${idx}⟧${child.textContent}⟦/${idx}⟧`;
        } else {
          serialized += child.textContent;
        }
      }
      if (!isEligibleTextContent(serialized)) return;
      blockById.set(blockId, {
        id: blockId,
        element: container,
        originalHTML: container.innerHTML,
        serializedText: serialized,
        slots,
        status: "queued",
      });
      pendingNodeIds.add(blockId);
      scheduleBatchFlush();
    }
  }

  function scheduleBatchFlush() {
    if (batchTimer !== null || pendingNodeIds.size === 0 || config.mode === "off") return;
    batchTimer = globalScope.setTimeout(flushPendingBatch, 16);
  }

  function flushPendingBatch() {
    batchTimer = null;
    if (config.mode === "off" || pendingNodeIds.size === 0) return;

    const segments = [];
    let totalChars = 0;
    const pickedIds = [];
    const maxSingleSegmentChars =
      typeof config.maxSingleSegmentChars === "number" && config.maxSingleSegmentChars > 0
        ? Math.min(config.maxSingleSegmentChars, 4000)
        : 4000;

    for (const id of pendingNodeIds) {
      if (id.startsWith("b")) {
        const block = blockById.get(id);
        if (!block || !block.element.isConnected) {
          pendingNodeIds.delete(id);
          continue;
        }
        if (block.serializedText.length > maxSingleSegmentChars) {
          pendingNodeIds.delete(id);
          block.status = "skipped";
          continue;
        }
        if (totalChars > 0 && (segments.length >= config.batchMaxNodes || totalChars + block.serializedText.length > config.batchMaxChars)) {
          break;
        }
        segments.push({ id: block.id, text: block.serializedText, kind: "blockSlots" });
        totalChars += block.serializedText.length;
        pickedIds.push(id);
        block.status = "pending";
      } else {
        const entry = nodeById.get(id);
        if (!entry || !entry.node.isConnected) {
          pendingNodeIds.delete(id);
          continue;
        }
        if (entry.originalText.length > maxSingleSegmentChars) {
          pendingNodeIds.delete(id);
          entry.status = "skipped";
          continue;
        }
        if (totalChars > 0 && (segments.length >= config.batchMaxNodes || totalChars + entry.originalText.length > config.batchMaxChars)) {
          break;
        }
        segments.push({ id: entry.id, text: entry.originalText, kind: "textNode" });
        totalChars += entry.originalText.length;
        pickedIds.push(id);
        entry.status = "pending";
      }
      pendingNodeIds.delete(id);
      if (segments.length >= config.batchMaxNodes || totalChars >= config.batchMaxChars) {
        break;
      }
    }

    if (segments.length === 0) return;

    const batchId = "batch_" + nextBatchId++;
    inFlightBatches.set(batchId, { ids: pickedIds, startedAt: Date.now(), mode: config.mode });
    postToHost({
      type: "translateBatch",
      batchId,
      mode: config.mode,
      sourceLanguage: config.sourceLanguage,
      targetLanguage: config.targetLanguage,
      segments,
    });

    if (pendingNodeIds.size > 0) {
      scheduleBatchFlush();
    }
  }

  function applyEntryDisplay(entry) {
    if (!entry || !entry.node) return;
    if (config.mutationStrategy === "wrap-span") {
      applyWrapperSpanDisplay(entry);
      return;
    }

    // Safe in-place Text.nodeValue patching
    if (!entry.node.isConnected) return;
    const targetText =
      config.mode === "off" || isRevealed || entry.immersedText == null
        ? entry.originalText
        : entry.immersedText;
    if (entry.node.nodeValue !== targetText) {
      runInternalMutation(() => {
        entry.node.nodeValue = targetText;
      });
    }
  }

  function applyWrapperSpanDisplay(entry) {
    const existingWrapper = wrapperById.get(entry.id);
    const shouldShowImmersed = config.mode !== "off" && !isRevealed && entry.immersedText != null;
    if (!shouldShowImmersed) {
      if (existingWrapper && existingWrapper.isConnected) {
        runInternalMutation(() => {
          existingWrapper.replaceWith(entry.node);
          entry.node.nodeValue = entry.originalText;
        });
        wrapperById.delete(entry.id);
      } else if (entry.node.isConnected && entry.node.nodeValue !== entry.originalText) {
        runInternalMutation(() => {
          entry.node.nodeValue = entry.originalText;
        });
      }
      return;
    }

    // Build wrapper span replacing the Text node (mirrors naive browser extension DOM wrapping)
    const span = existingWrapper || document.createElement("span");
    span.className = "vipi-immersed-segment";
    span.setAttribute("data-vipi-id", entry.id);

    runInternalMutation(() => {
      span.textContent = "";
      const text = entry.immersedText;
      const highlights = entry.highlights || [];
      if (config.mode === "shallow" && highlights.length > 0) {
        let cursor = 0;
        for (const h of highlights) {
          if (h.start > cursor) {
            span.appendChild(document.createTextNode(text.slice(cursor, h.start)));
          }
          const wordSpan = document.createElement("span");
          wordSpan.className = "vipi-immersed-word";
          wordSpan.textContent = text.slice(h.start, h.end);
          span.appendChild(wordSpan);
          cursor = h.end;
        }
        if (cursor < text.length) {
          span.appendChild(document.createTextNode(text.slice(cursor)));
        }
      } else {
        span.textContent = text;
      }

      if (!existingWrapper && entry.node.isConnected && entry.node.parentNode) {
        entry.node.parentNode.replaceChild(span, entry.node);
        wrapperById.set(entry.id, span);
      }
    });
  }

  function applyBlockSlotTranslation(block, item) {
    if (!block || !block.element || !block.element.isConnected) return;
    if (isRevealed || config.mode === "off") {
      runInternalMutation(() => {
        block.element.innerHTML = block.originalHTML;
      });
      return;
    }
    const translated = item.immersedText;
    // Attempt strict slot marker restoration
    let valid = true;
    for (const slot of block.slots) {
      const open = `⟦${slot.index}⟧`;
      const close = `⟦/${slot.index}⟧`;
      const firstOpen = translated.indexOf(open);
      const firstClose = translated.indexOf(close);
      if (firstOpen === -1 || firstClose === -1 || firstClose < firstOpen) {
        valid = false;
        break;
      }
    }
    if (!valid) {
      metrics.errors.push({
        where: "blockSlots",
        message: "Corrupted or dropped inline <a> markers during translation",
        blockId: block.id,
        at: Date.now(),
      });
      return;
    }

    // Reconstruct DOM preserving <a> elements and their href attributes
    let html = translated;
    for (const slot of block.slots) {
      const open = `⟦${slot.index}⟧`;
      const close = `⟦/${slot.index}⟧`;
      const start = html.indexOf(open);
      const end = html.indexOf(close);
      const inner = html.slice(start + open.length, end);
      const temp = document.createElement("div");
      temp.innerHTML = slot.outerHTML;
      const anchor = temp.firstElementChild;
      if (anchor) {
        anchor.textContent = inner;
        html = html.slice(0, start) + anchor.outerHTML + html.slice(end + close.length);
      }
    }
    runInternalMutation(() => {
      block.element.innerHTML = html;
    });
  }

  function handleTranslations(payload) {
    if (!payload || !Array.isArray(payload.results)) return;
    if (payload.batchId) {
      inFlightBatches.delete(payload.batchId);
    }
    if (config.mode === "off") return;

    metrics.translatedBatches++;
    for (const item of payload.results) {
      if (item.id && item.id.startsWith("b")) {
        const block = blockById.get(item.id);
        if (!block) continue;
        block.status = "ready";
        block.immersedText = item.immersedText;
        applyBlockSlotTranslation(block, item);
        metrics.translatedNodes++;
        continue;
      }

      const entry = nodeById.get(item.id);
      if (!entry) continue;
      // Verify source didn't mutate under us while in flight
      if (item.originalText != null && item.originalText !== entry.originalText) {
        entry.status = "queued";
        pendingNodeIds.add(entry.id);
        continue;
      }
      entry.immersedText = item.immersedText;
      entry.highlights = Array.isArray(item.highlights) ? item.highlights : [];
      entry.modeApplied = payload.mode || config.mode;
      entry.status = "ready";
      applyEntryDisplay(entry);
      metrics.translatedNodes++;
    }

    refreshCssHighlights();
    scheduleBatchFlush();
  }

  function setRevealed(nextRevealed, source) {
    const targetState = Boolean(nextRevealed);
    if (targetState === isRevealed) return;
    isRevealed = targetState;
    if (isRevealed) {
      metrics.holdActivations++;
    }

    if (document.documentElement) {
      document.documentElement.classList.toggle("vipi-immersion-revealing", isRevealed);
    }

    for (const entry of nodeById.values()) {
      if (entry.immersedText != null) {
        applyEntryDisplay(entry);
      }
    }
    for (const block of blockById.values()) {
      if (block.immersedText != null) {
        applyBlockSlotTranslation(block, { immersedText: block.immersedText });
      }
    }
    refreshCssHighlights();
    postToHost({ type: "revealChanged", revealed: isRevealed, source: source || "api" });
  }

  function handleMutations(records) {
    if (isApplyingInternalMutation || config.mode === "off") return;
    const now = Date.now();

    for (const record of records) {
      if (record.type === "characterData" && record.target.nodeType === Node.TEXT_NODE) {
        const textNode = record.target;
        const id = idByNode.get(textNode);
        if (!id) continue;
        const entry = nodeById.get(id);
        if (!entry) continue;

        const actual = textNode.nodeValue;
        const expected =
          isRevealed || entry.immersedText == null ? entry.originalText : entry.immersedText;

        if (actual === expected) continue;

        if (actual === entry.originalText && entry.immersedText != null && !isRevealed) {
          // Framework re-rendered the original text back over our translation
          entry.rewrites = entry.rewrites.filter(
            (ts) => now - ts <= config.frameworkRewriteWindowMs
          );
          if (entry.rewrites.length >= config.maxFrameworkRewrites) {
            entry.status = "conflict";
            metrics.frameworkConflicts++;
            continue;
          }
          entry.rewrites.push(now);
          metrics.frameworkRewrites++;
          applyEntryDisplay(entry);
          continue;
        }

        // Source text genuinely changed (e.g. dynamic counter / live update)
        if (isEligibleTextContent(actual)) {
          entry.originalText = actual;
          entry.immersedText = null;
          entry.highlights = [];
          entry.status = "queued";
          pendingNodeIds.add(entry.id);
        }
      } else if (record.type === "childList") {
        for (const added of record.addedNodes) {
          if (added.nodeType === Node.ELEMENT_NODE || added.nodeType === Node.TEXT_NODE) {
            pendingMutations.add(added);
          }
        }
      }
    }

    if (pendingMutations.size > 0 && mutationTimer === null) {
      mutationTimer = globalScope.setTimeout(() => {
        mutationTimer = null;
        const nodes = Array.from(pendingMutations);
        pendingMutations.clear();
        for (const n of nodes) {
          if (n.isConnected) discoverSubtree(n);
        }
        scheduleBatchFlush();
      }, 32);
    } else if (pendingNodeIds.size > 0) {
      scheduleBatchFlush();
    }
  }

  function cancelPendingHold(reason) {
    if (holdTimer !== null) {
      globalScope.clearTimeout(holdTimer);
      holdTimer = null;
      if (reason === "move") metrics.holdAbortedByMove++;
      if (reason === "selection") metrics.holdAbortedBySelection++;
    }
    holdStart = null;
    activePointerId = null;
    if (isRevealed) {
      setRevealed(false, reason || "release");
    }
  }

  function onPointerDown(e) {
    if (config.mode === "off") return;
    if (e.button !== undefined && e.button !== 0) return;
    if (activePointerId !== null) {
      // Multi-touch / pinch gesture -> never hold
      cancelPendingHold("multitouch");
      return;
    }
    if (isInteractiveTarget(e.target)) {
      metrics.holdAbortedByInteractive++;
      return;
    }
    const sel = globalScope.getSelection ? globalScope.getSelection() : null;
    if (sel && !sel.isCollapsed) {
      metrics.holdAbortedBySelection++;
      return;
    }

    activePointerId = e.pointerId != null ? e.pointerId : "touch";
    holdStart = { x: e.clientX || 0, y: e.clientY || 0 };
    holdTimer = globalScope.setTimeout(() => {
      holdTimer = null;
      const currentSel = globalScope.getSelection ? globalScope.getSelection() : null;
      if (currentSel && !currentSel.isCollapsed) {
        metrics.holdAbortedBySelection++;
        return;
      }
      setRevealed(true, "hold");
    }, config.holdDelayMs);
  }

  function onPointerMove(e) {
    if (!holdStart) return;
    if (activePointerId !== null && e.pointerId != null && e.pointerId !== activePointerId) return;
    const dx = (e.clientX || 0) - holdStart.x;
    const dy = (e.clientY || 0) - holdStart.y;
    if (Math.hypot(dx, dy) > config.moveTolerancePx) {
      cancelPendingHold("move");
    }
  }

  function onPointerEnd() {
    cancelPendingHold("release");
  }

  function onSelectionChange() {
    const sel = globalScope.getSelection ? globalScope.getSelection() : null;
    if (sel && !sel.isCollapsed && (holdTimer !== null || isRevealed)) {
      cancelPendingHold("selection");
    }
  }

  function onScroll() {
    if (holdTimer !== null || isRevealed) {
      cancelPendingHold("move");
    }
  }

  function attachObserversAndListeners() {
    if (typeof IntersectionObserver !== "undefined") {
      intersectionObserver = new IntersectionObserver(
        (entries) => {
          for (const item of entries) {
            if (item.isIntersecting) {
              visibleContainers.add(item.target);
              enqueueContainer(item.target);
            } else {
              visibleContainers.delete(item.target);
            }
          }
          metrics.visibleContainersCount = visibleContainers.size;
        },
        { root: null, rootMargin: config.rootMargin, threshold: 0.01 }
      );
    }

    if (typeof MutationObserver !== "undefined" && document.body) {
      mutationObserver = new MutationObserver(handleMutations);
      mutationObserver.observe(document.body, {
        childList: true,
        subtree: true,
        characterData: true,
      });
    }

    document.addEventListener("pointerdown", onPointerDown, { passive: true, capture: false });
    document.addEventListener("pointermove", onPointerMove, { passive: true, capture: false });
    document.addEventListener("pointerup", onPointerEnd, { passive: true, capture: false });
    document.addEventListener("pointercancel", onPointerEnd, { passive: true, capture: false });
    document.addEventListener("selectionchange", onSelectionChange, { passive: true });
    globalScope.addEventListener("scroll", onScroll, { passive: true, capture: true });
    globalScope.addEventListener("blur", onPointerEnd, { passive: true });
  }

  function detachObserversAndListeners() {
    if (intersectionObserver) {
      intersectionObserver.disconnect();
      intersectionObserver = null;
    }
    if (mutationObserver) {
      mutationObserver.disconnect();
      mutationObserver = null;
    }
    document.removeEventListener("pointerdown", onPointerDown);
    document.removeEventListener("pointermove", onPointerMove);
    document.removeEventListener("pointerup", onPointerEnd);
    document.removeEventListener("pointercancel", onPointerEnd);
    document.removeEventListener("selectionchange", onSelectionChange);
    globalScope.removeEventListener("scroll", onScroll, { capture: true });
    globalScope.removeEventListener("blur", onPointerEnd);
  }

  function restoreAllNodes() {
    if (batchTimer !== null) {
      globalScope.clearTimeout(batchTimer);
      batchTimer = null;
    }
    if (mutationTimer !== null) {
      globalScope.clearTimeout(mutationTimer);
      mutationTimer = null;
    }
    cancelPendingHold("restore");
    pendingNodeIds.clear();
    inFlightBatches.clear();

    for (const entry of nodeById.values()) {
      const wrapper = wrapperById.get(entry.id);
      if (wrapper && wrapper.isConnected) {
        runInternalMutation(() => {
          wrapper.replaceWith(entry.node);
          entry.node.nodeValue = entry.originalText;
        });
        wrapperById.delete(entry.id);
      } else if (entry.node && entry.node.isConnected && entry.node.nodeValue !== entry.originalText) {
        runInternalMutation(() => {
          entry.node.nodeValue = entry.originalText;
        });
      }
      entry.immersedText = null;
      entry.highlights = [];
      entry.modeApplied = null;
      entry.status = "discovered";
    }
    for (const block of blockById.values()) {
      if (block.element && block.element.isConnected) {
        runInternalMutation(() => {
          block.element.innerHTML = block.originalHTML;
        });
      }
    }
    blockById.clear();
    clearHighlights();
  }

  function start(nextConfig) {
    config = {
      ...DEFAULT_CONFIG,
      ...nextConfig,
      palette: { ...DEFAULT_CONFIG.palette, ...(nextConfig && nextConfig.palette ? nextConfig.palette : {}) },
    };
    if (nextConfig && typeof nextConfig.onMessage === "function") {
      directSender = nextConfig.onMessage;
    }

    if (!installed) {
      installed = true;
      attachObserversAndListeners();
    }

    if (config.mode === "off") {
      restoreAllNodes();
      removeStyles();
      postToHost({ type: "ready", mode: "off" });
      return;
    }

    injectStyles();
    if (document.body) {
      discoverSubtree(document.body);
    }
    for (const c of visibleContainers) {
      enqueueContainer(c);
    }
    postToHost({
      type: "ready",
      mode: config.mode,
      discoveredNodes: metrics.discoveredNodes,
      cspStyleBlocked: metrics.cspStyleBlocked,
      styleInjectionMethod: metrics.styleInjectionMethod,
    });
  }

  function setMode(nextMode, extraConfig) {
    const modeChanged = config.mode !== nextMode;
    config = {
      ...config,
      ...(extraConfig || {}),
      mode: nextMode,
    };
    if (nextMode === "off") {
      restoreAllNodes();
      removeStyles();
      return;
    }
    if (modeChanged) {
      restoreAllNodes();
    }
    injectStyles();
    if (document.body) {
      discoverSubtree(document.body);
    }
    for (const c of visibleContainers) {
      enqueueContainer(c);
    }
    scheduleBatchFlush();
  }

  function originalTextOfSubtree(root) {
    if (!root) return "";
    const parts = [];
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null);
    let node;
    while ((node = walker.nextNode())) {
      const parent = node.parentElement;
      if (parent && SKIP_TAGS.has(parent.tagName)) continue;
      if (parent && parent.closest("nav, aside, footer, form, button, [aria-hidden='true']")) continue;
      const id = idByNode.get(node);
      const entry = id ? nodeById.get(id) : null;
      const raw = entry ? entry.originalText : node.nodeValue || "";
      if (raw) parts.push(raw);
    }
    return parts.join("").replace(/\s+/g, " ").trim();
  }

  function pickReaderRoot() {
    const candidates = Array.from(
      document.querySelectorAll("article, main, [role='main'], .post-content, .article-body, .entry-content, section")
    );
    let best = null;
    let bestScore = 0;
    for (const el of candidates) {
      if (!isElementVisible(el)) continue;
      if (el.closest("nav, header, footer, aside")) continue;
      const ps = el.querySelectorAll("p");
      let score = 0;
      for (const p of ps) {
        const len = (p.textContent || "").trim().length;
        if (len >= 40) score += Math.min(len, 400);
      }
      if (el.tagName === "ARTICLE") score *= 1.35;
      else if (el.tagName === "MAIN" || el.getAttribute("role") === "main") score *= 1.15;
      if (score > bestScore) {
        bestScore = score;
        best = el;
      }
    }
    return best || document.body;
  }

  function extractReaderArticle() {
    const root = pickReaderRoot();
    const titleEl =
      document.querySelector("article h1, main h1, h1") ||
      document.querySelector('meta[property="og:title"]');
    const title = (
      titleEl
        ? titleEl.tagName === "META"
          ? titleEl.getAttribute("content") || ""
          : originalTextOfSubtree(titleEl)
        : document.title || ""
    )
      .replace(/\s+/g, " ")
      .trim();
    const bylineEl = document.querySelector(
      '[rel="author"], .byline, .author, [itemprop="author"], meta[name="author"]'
    );
    const byline = (
      bylineEl
        ? bylineEl.tagName === "META"
          ? bylineEl.getAttribute("content") || ""
          : originalTextOfSubtree(bylineEl)
        : ""
    )
      .replace(/\s+/g, " ")
      .trim()
      .slice(0, 120);
    const siteMeta = document.querySelector('meta[property="og:site_name"]');
    const siteName = (
      (siteMeta && siteMeta.getAttribute("content")) ||
      (location && location.hostname ? location.hostname.replace(/^www\./i, "") : "")
    ).trim();

    const blocks = [];
    const seen = new Set();
    let totalChars = 0;
    const MAX_BLOCKS = 120;
    const MAX_CHARS = 40000;
    if (root) {
      const els = root.querySelectorAll("h1, h2, h3, h4, p, blockquote, li, figcaption");
      for (const el of els) {
        if (blocks.length >= MAX_BLOCKS || totalChars >= MAX_CHARS) break;
        if (!isElementVisible(el)) continue;
        if (el.closest("nav, header, footer, aside, form, [role='navigation'], [aria-hidden='true']")) {
          continue;
        }
        // Avoid duplicating text inside nested <p> inside <li> or <blockquote>
        if (el.tagName === "LI" && el.querySelector("p")) continue;
        if (el.tagName === "BLOCKQUOTE" && el.querySelector("p")) continue;
        const text = originalTextOfSubtree(el);
        if (!text || text.length < 3) continue;
        if (el.tagName === "H1" && title && text === title) continue;
        if (seen.has(text)) continue;
        seen.add(text);
        const tag = el.tagName;
        const kind =
          tag === "H1" || tag === "H2" || tag === "H3" || tag === "H4"
            ? "heading"
            : tag === "BLOCKQUOTE"
              ? "quote"
              : tag === "LI"
                ? "listItem"
                : "paragraph";
        blocks.push({ id: `r_${blocks.length + 1}`, kind, text });
        totalChars += text.length;
      }
    }
    return {
      title,
      byline,
      siteName,
      url: (location && location.href) || "",
      isReaderable: blocks.length >= 2 && totalChars >= 120,
      paragraphs: blocks,
    };
  }

  function getVisibleSpeechText() {
    const chunks = [];
    const seen = new Set();
    const vh = globalScope.innerHeight || document.documentElement.clientHeight || 800;

    for (const entry of nodeById.values()) {
      const wrapper = wrapperById.get(entry.id);
      const activeNode = wrapper && wrapper.isConnected ? wrapper : entry.node;
      if (!activeNode || !activeNode.isConnected) continue;
      const parent = activeNode.nodeType === Node.ELEMENT_NODE ? activeNode : activeNode.parentElement;
      if (!parent || !isElementVisible(parent)) continue;
      const rect = parent.getBoundingClientRect();
      if (rect.height <= 0 || rect.bottom <= 0 || rect.top >= vh) continue;
      const value = (
        activeNode.nodeType === Node.ELEMENT_NODE ? activeNode.textContent : activeNode.nodeValue || ""
      ).trim();
      if (!value || seen.has(entry.id)) continue;
      seen.add(entry.id);
      chunks.push({ top: rect.top, left: rect.left, text: value });
    }
    chunks.sort((a, b) => (Math.abs(a.top - b.top) > 4 ? a.top - b.top : a.left - b.left));
    const text = chunks.map((c) => c.text).join(" ").replace(/\s+/g, " ").trim();
    return { text, segmentCount: chunks.length };
  }

  function getDiagnostics() {
    let connectedWrappers = 0;
    for (const w of wrapperById.values()) {
      if (w && w.isConnected) connectedWrappers++;
    }
    return {
      mode: config.mode,
      mutationStrategy: config.mutationStrategy,
      isRevealed,
      ...metrics,
      registrySize: nodeById.size,
      pendingQueueSize: pendingNodeIds.size,
      inFlightBatches: inFlightBatches.size,
      connectedWrappers,
    };
  }

  function destroy() {
    restoreAllNodes();
    removeStyles();
    detachObserversAndListeners();
    nodeById.clear();
    wrapperById.clear();
    visibleContainers.clear();
    installed = false;
  }

  function receive(message) {
    const msg = typeof message === "string" ? JSON.parse(message) : message;
    if (!msg || typeof msg !== "object") return;
    switch (msg.type) {
      case "init":
        start(msg.config || {});
        break;
      case "translations":
        handleTranslations(msg);
        break;
      case "setMode":
        setMode(msg.mode, msg.config);
        break;
      case "setRevealed":
        setRevealed(msg.revealed, "host");
        break;
      case "requestSpeechText":
        postToHost({ type: "speechText", requestId: msg.requestId, ...getVisibleSpeechText() });
        break;
      case "extractReader":
        postToHost({ type: "readerArticle", requestId: msg.requestId, ...extractReaderArticle() });
        break;
      case "destroy":
        destroy();
        break;
      default:
        break;
    }
  }

  function bindAndroidPortHandshake(expectedToken, initialConfig) {
    const listener = (event) => {
      if (!event || !event.ports || event.ports.length === 0) return;
      if (typeof event.data !== "string" || event.data !== expectedToken) return;
      globalScope.removeEventListener("message", listener);
      androidPort = event.ports[0];
      androidPort.onmessage = (portEvent) => {
        receive(portEvent.data);
      };
      if (initialConfig) {
        start(initialConfig);
      }
    };
    globalScope.addEventListener("message", listener);
  }

  const api = {
    __installed: true,
    start,
    setMode,
    setRevealed,
    receive,
    handleTranslations,
    getVisibleSpeechText,
    extractReaderArticle,
    getDiagnostics,
    bindAndroidPortHandshake,
    destroy,
  };

  Object.defineProperty(globalScope, "__vipiImmersion", {
    value: api,
    enumerable: false,
    configurable: true,
    writable: false,
  });

  return api;
})(typeof window !== "undefined" ? window : globalThis);
