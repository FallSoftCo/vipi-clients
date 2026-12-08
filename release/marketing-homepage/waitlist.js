export function initializeWaitlist(i18n = {}) {
  const form = document.getElementById('waitlist-form');
  const status = document.getElementById('waitlist-status');
  const email = document.getElementById('waitlist-email');
  const consent = document.getElementById('waitlist-consent');
  const submit = form ? form.querySelector('button[type="submit"]') : null;

  const copy = {
    savingBtn: 'Saving…',
    savingStatus: 'Saving your email…',
    savedBtn: 'You’re in',
    savedStatus: 'You’re in. We’ll email you when Vipi opens on iPhone and Android.',
    errUnavailable: 'Email signup is temporarily unavailable. Try again.',
    errNetwork: 'Couldn’t save your email. Check your connection and try again.',
  };

  function setI18n(next = {}) {
    if (next.savingBtn) copy.savingBtn = next.savingBtn;
    if (next.savingStatus) copy.savingStatus = next.savingStatus;
    if (next.savedBtn) copy.savedBtn = next.savedBtn;
    if (next.savedStatus) copy.savedStatus = next.savedStatus;
    if (next.errUnavailable) copy.errUnavailable = next.errUnavailable;
    if (next.errNetwork) copy.errNetwork = next.errNetwork;
  }
  setI18n(i18n);

  function trackedPath() {
    const from = new URLSearchParams(location.search).get('from');
    return (from ? location.pathname + '?from=' + from : location.pathname).slice(0, 500);
  }

  const fields = ['utm_source', 'utm_medium', 'utm_campaign', 'utm_content', 'utm_term'];
  const campaignKey = 'vipi-first-touch-campaign-v1';
  const visitorKey = 'vipi-visitor-id-v1';
  const pageViewKey = 'vipi-page-view-sent-v1';
  const VISITOR_TTL_MS = 30 * 24 * 60 * 60 * 1000;
  class SubmissionError extends Error {}

  function readStorage(storage, key) {
    try {
      return storage ? storage.getItem(key) : null;
    } catch (_) {
      return null;
    }
  }

  function writeStorage(storage, key, value) {
    try {
      if (storage) storage.setItem(key, value);
    } catch (_) {
      /* Storage can be unavailable. */
    }
  }

  function readSession(key) {
    return readStorage(window.sessionStorage, key);
  }

  function writeSession(key, value) {
    writeStorage(window.sessionStorage, key, value);
  }

  function readTimedLocal(key, expectedId = null) {
    const raw = readStorage(window.localStorage, key);
    if (!raw) return null;
    try {
      const parsed = JSON.parse(raw);
      if (
        parsed &&
        typeof parsed === 'object' &&
        typeof parsed.expiresAt === 'number' &&
        parsed.expiresAt > Date.now() &&
        (!expectedId || parsed.id === expectedId)
      ) {
        return parsed;
      }
    } catch (_) {
      /* Ignore malformed storage values. */
    }
    return null;
  }

  function currentCampaign() {
    const params = new URLSearchParams(location.search);
    const incoming = {};
    for (const field of fields) {
      const value = params.get(field);
      if (value) incoming[field] = value.slice(0, 120);
    }
    if (Object.keys(incoming).length) {
      const firstTouch = {
        ...incoming,
        landing_path: trackedPath(),
        referrer: document.referrer || '',
        captured_at: new Date().toISOString(),
      };
      writeSession(campaignKey, JSON.stringify(firstTouch));
      return firstTouch;
    }
    try {
      const saved = JSON.parse(readSession(campaignKey) || 'null');
      if (saved && typeof saved === 'object') return saved;
    } catch (_) {
      /* Fall through to an unattributed visit. */
    }
    return { landing_path: trackedPath(), referrer: document.referrer || '' };
  }

  function visitorId() {
    const saved = readTimedLocal(visitorKey);
    if (saved && typeof saved.id === 'string' && saved.id) {
      writeSession(visitorKey, saved.id);
      return saved.id;
    }
    let id = readSession(visitorKey);
    if (!id) {
      if (crypto.randomUUID) id = crypto.randomUUID();
      else {
        const bytes = crypto.getRandomValues(new Uint8Array(16));
        id = [...bytes].map((value) => value.toString(16).padStart(2, '0')).join('');
      }
      writeSession(visitorKey, id);
    }
    writeStorage(
      window.localStorage,
      visitorKey,
      JSON.stringify({ id, expiresAt: Date.now() + VISITOR_TTL_MS }),
    );
    return id;
  }

  const campaign = currentCampaign();
  const visitor = visitorId();
  const landingPath = form ? form.elements.namedItem('landing_path') : null;
  const referrer = form ? form.elements.namedItem('referrer') : null;
  if (form) {
    for (const field of fields) {
      const input = form.elements.namedItem(field);
      if (input) input.value = campaign[field] || '';
    }
    if (landingPath) landingPath.value = campaign.landing_path || trackedPath();
    if (referrer) referrer.value = campaign.referrer || document.referrer || '';
  }

  function record(event) {
    const body = {
      event,
      visitor_id: visitor,
      path: trackedPath(),
      referrer: campaign.referrer || '',
    };
    for (const field of fields) body[field] = campaign[field] || '';
    fetch('/api/marketing/event', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify(body),
      keepalive: true,
    }).catch(() => {});
  }

  if (readSession(pageViewKey) !== '1' && !readTimedLocal(pageViewKey, visitor)) {
    record('page_view');
    writeSession(pageViewKey, '1');
    writeStorage(
      window.localStorage,
      pageViewKey,
      JSON.stringify({ id: visitor, expiresAt: Date.now() + VISITOR_TTL_MS }),
    );
  }
  window.addEventListener('vipi:routechange', () => {
    if (!campaign.captured_at) campaign.landing_path = trackedPath();
    if (landingPath) landingPath.value = campaign.landing_path || trackedPath();
  });
  document.addEventListener('click', (event) => {
    const link = event.target.closest && event.target.closest('a[href="#waitlist"]');
    if (link) record('waitlist_click');
    const downloadLink = event.target.closest && event.target.closest('a[href="#download"]');
    if (downloadLink) record('download_click');
    const storeLink = event.target.closest && event.target.closest('a[data-store-platform]');
    if (storeLink) {
      const platform = storeLink.dataset.storePlatform;
      if (platform === 'android') record('store_click_android');
      else if (platform === 'ios') record('store_click_ios');
    }
  });

  if (form && status && email && consent && submit) {
    form.addEventListener('submit', async (event) => {
      event.preventDefault();
      status.textContent = '';
      status.removeAttribute('data-state');
      if (!form.reportValidity()) return;

      const payload = {};
      for (const [name, value] of new FormData(form)) payload[name] = value;
      payload.email = payload.email || email.value.trim();
      payload.consent = consent.checked ? 'yes' : '';
      payload.landing_path = campaign.landing_path || trackedPath();
      payload.referrer = campaign.referrer || document.referrer || '';
      for (const field of fields) payload[field] = campaign[field] || '';

      const originalLabel = submit.textContent;
      submit.disabled = true;
      submit.textContent = copy.savingBtn;
      email.readOnly = true;
      status.textContent = copy.savingStatus;

      try {
        const response = await fetch('/api/waitlist', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
          body: JSON.stringify(payload),
        });
        const result = await response.json().catch(() => ({}));
        if (!response.ok || !result.ok) {
          throw new SubmissionError(result.error || copy.errUnavailable);
        }
        status.dataset.state = 'success';
        status.textContent = copy.savedStatus;
        submit.textContent = copy.savedBtn;
        consent.disabled = true;
        record('waitlist_submit_success');
      } catch (error) {
        status.dataset.state = 'error';
        status.textContent = error instanceof SubmissionError ? error.message : copy.errNetwork;
        submit.disabled = false;
        submit.textContent = originalLabel;
        email.readOnly = false;
        record('waitlist_submit_error');
      }
    });
  }

  return { setI18n };
}
