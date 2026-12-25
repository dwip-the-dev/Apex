/* Apex Form Helper: draft autosave/restore and local autofill.
 *
 * Drafts are kept in sessionStorage (this tab only, never passwords), so if
 * a submission fails or the page reloads, typed entries come back instead
 * of being lost. The autofill profile lives in extension storage on-device.
 * Autofill is menu-invoked only (3-dot menu -> apex-autofill message);
 * no chip is shown automatically on pages with forms.
 */
(function () {
  'use strict';

  // torproxy.js may inject this script as a delivery fallback when the
  // page was loaded before the extension was enabled; never register
  // listeners twice in the same frame.
  if (window.__apexFormHelperLoaded) return;
  window.__apexFormHelperLoaded = true;

  const DRAFT_PREFIX = 'apex-form-draft:';
  const PROFILE_KEY = 'apexProfile';
  const TEXTUAL = new Set([
    '', 'text', 'email', 'tel', 'url', 'search', 'number', 'password',
    'date', 'time', 'month', 'week', 'datetime-local'
  ]);

  function storageGet(key) {
    try {
      return window.sessionStorage.getItem(key);
    } catch (e) {
      return null;
    }
  }
  function storageSet(key, value) {
    try {
      window.sessionStorage.setItem(key, value);
    } catch (e) { /* private mode / quota: drafts are best-effort */ }
  }
  function storageRemove(key) {
    try {
      window.sessionStorage.removeItem(key);
    } catch (e) { /* ignore */ }
  }

  function fieldKey(field, index) {
    return field.id || field.name || ('field' + index);
  }

  function formFields(form) {
    return Array.from(form.querySelectorAll('input, textarea, select'))
      .filter((field) => {
        if (field.disabled) return false;
        const type = (field.getAttribute('type') || '').toLowerCase();
        if (field.tagName === 'TEXTAREA' || field.tagName === 'SELECT') return true;
        return TEXTUAL.has(type) && type !== 'password' && type !== 'hidden';
      });
  }

  function formKey(form, index) {
    const action = form.getAttribute('action') || '';
    return DRAFT_PREFIX + location.pathname + ':' + index + ':' + action;
  }

  function nativeSetValue(field, value) {
    const proto = field.tagName === 'TEXTAREA'
      ? window.HTMLTextAreaElement.prototype
      : window.HTMLInputElement.prototype;
    const setter = Object.getOwnPropertyDescriptor(proto, 'value');
    if (setter && setter.set) setter.set.call(field, value);
    else field.value = value;
    field.dispatchEvent(new Event('input', { bubbles: true }));
    field.dispatchEvent(new Event('change', { bubbles: true }));
  }

  function saveDraft(form, formIndex) {
    const data = {};
    formFields(form).forEach((field, i) => {
      if (field.value) data[fieldKey(field, i)] = field.value;
    });
    if (Object.keys(data).length) {
      storageSet(formKey(form, formIndex), JSON.stringify(data));
    } else {
      storageRemove(formKey(form, formIndex));
    }
  }

  function restoreDrafts() {
    let restored = 0;
    document.querySelectorAll('form').forEach((form, formIndex) => {
      const raw = storageGet(formKey(form, formIndex));
      if (!raw) return;
      let data;
      try { data = JSON.parse(raw); } catch (e) { return; }
      formFields(form).forEach((field, i) => {
        if (field.value) return;
        const saved = data[fieldKey(field, i)];
        if (saved) {
          setFieldValue(field, saved);
          restored++;
        }
      });
    });
    return restored;
  }

  function setFieldValue(field, value) {
    if (field.tagName === 'SELECT') {
      const byValue = Array.from(field.options).find(
        (o) => o.value === value || o.text.trim().toLowerCase() === String(value).toLowerCase()
      );
      if (byValue) {
        field.value = byValue.value;
        field.dispatchEvent(new Event('change', { bubbles: true }));
      }
      return;
    }
    nativeSetValue(field, String(value));
  }

  function profileValueFor(field, profile) {
    if (!profile) return null;
    const ac = (field.getAttribute('autocomplete') || '').toLowerCase();
    const hint = [field.name, field.id, field.placeholder,
      (field.labels && field.labels[0]) ? field.labels[0].textContent : '']
      .join(' ').toLowerCase();
    const type = (field.getAttribute('type') || '').toLowerCase();
    const fullName = profile.name || '';
    const first = fullName.trim().split(/\s+/)[0] || '';
    const last = fullName.trim().split(/\s+/).slice(1).join(' ');
    if (ac === 'email' || type === 'email' || hint.includes('email') || hint.includes('e-mail')) return profile.email;
    if (ac === 'tel' || type === 'tel' || hint.includes('phone') || hint.includes('mobile')) return profile.phone;
    // Given/family names first: the generic "name" pattern also matches
    // "first name"/"last name" via the trailing "name" token.
    if (ac === 'given-name' || hint.includes('first')) return first;
    if (ac === 'family-name' || hint.includes('last')) return last;
    if (ac === 'name' || /(^|\s)(full\s*)?name(\s|$)/.test(hint)) return fullName;
    if (ac.includes('street-address') || hint.includes('address') || hint.includes('street')) return profile.street;
    if (ac === 'address-level2' || hint.includes('city') || hint.includes('town')) return profile.city;
    if (ac === 'postal-code' || hint.includes('postal') || hint.includes('zip')) return profile.postal;
    if (ac === 'country' || hint.includes('country')) return profile.country;
    if (ac === 'organization' || hint.includes('company') || hint.includes('organi')) return profile.company;
    return null;
  }

  function fillForms(profile) {
    let filled = 0;
    document.querySelectorAll('form').forEach((form) => {
      formFields(form).forEach((field) => {
        const type = (field.getAttribute('type') || '').toLowerCase();
        if (type === 'password') return;
        const value = profileValueFor(field, profile);
        if (value) {
          setFieldValue(field, value);
          filled++;
        }
      });
    });
    return filled;
  }

  function el(tag, css, text) {
    const node = document.createElement(tag);
    // All page-derived strings reach the DOM only via textContent/value
    // assignment (never innerHTML), and buttons must never submit a
    // surrounding page form if the panel is ever reparented by the page.
    if (tag === 'button') node.type = 'button';
    if (css) node.style.cssText = css;
    if (text) node.textContent = text;
    return node;
  }

  const chipCss = 'position:fixed;right:14px;bottom:calc(14px + env(safe-area-inset-bottom));' +
    'z-index:2147483647;background:#111318;color:#fff;border:1px solid rgba(255,255,255,.25);' +
    'border-radius:999px;padding:10px 16px;font:500 14px system-ui,sans-serif;' +
    'box-shadow:0 6px 20px rgba(0,0,0,.45);cursor:pointer';

  let chip = null;
  let chipTimer = null;
  function showChip(label, onClick, sticky) {
    hideChip();
    chip = el('button', chipCss, label);
    chip.addEventListener('click', () => {
      if (onClick) onClick();
    });
    (document.body || document.documentElement).appendChild(chip);
    if (!sticky) {
      chipTimer = setTimeout(hideChip, 5000);
    }
  }
  function hideChip() {
    if (chipTimer) clearTimeout(chipTimer);
    if (chip) chip.remove();
    chip = null;
  }

  function openProfilePanel() {
    if (document.getElementById('apex-form-panel')) return;
    hideChip();
    const panel = el('div',
      'position:fixed;inset:auto 12px calc(12px + env(safe-area-inset-bottom)) 12px;' +
      'z-index:2147483647;background:#171a20;color:#f3f4f6;border:1px solid rgba(255,255,255,.18);' +
      'border-radius:20px;padding:16px;box-shadow:0 12px 40px rgba(0,0,0,.55);' +
      'font:400 14px system-ui,sans-serif;max-height:75vh;overflow:auto');
    panel.id = 'apex-form-panel';
    panel.appendChild(el('div', 'font-weight:600;font-size:16px;margin-bottom:4px', 'Autofill details'));
    panel.appendChild(el('div', 'color:#b6bbc4;font-size:12px;margin-bottom:12px',
      'Saved only on this device. Passwords are never filled.'));
    const fields = [
      ['name', 'Full name'], ['email', 'Email'], ['phone', 'Phone'],
      ['street', 'Street address'], ['city', 'City'], ['postal', 'Postal code'],
      ['country', 'Country'], ['company', 'Company (optional)']
    ];
    const inputs = {};
    const inputCss = 'width:100%;box-sizing:border-box;margin:0 0 10px;padding:11px 12px;' +
      'border-radius:12px;border:1px solid rgba(255,255,255,.22);background:#101318;color:#fff;';
    fields.forEach(([key, label]) => {
      const wrap = el('label', 'display:block;margin-bottom:2px;color:#b6bbc4;font-size:12px', label);
      const input = el('input', inputCss);
      input.name = 'apex-' + key;
      input.autocomplete = 'off';
      inputs[key] = input;
      panel.appendChild(wrap);
      panel.appendChild(input);
    });
    const load = (p) => {
      fields.forEach(([key]) => { inputs[key].value = (p && p[key]) || ''; });
    };
    if (browser.storage && browser.storage.local) {
      browser.storage.local.get(PROFILE_KEY).then((res) => load(res[PROFILE_KEY])).catch(() => {});
    }
    const row = el('div', 'display:flex;gap:8px;margin-top:4px');
    const saveFill = el('button',
      'flex:1;background:#8fd8b6;color:#10251c;border:0;border-radius:999px;' +
      'padding:12px;font:600 14px system-ui,sans-serif;cursor:pointer', 'Save & fill');
    const fillOnly = el('button',
      'flex:1;background:#252932;color:#fff;border:1px solid rgba(255,255,255,.2);border-radius:999px;' +
      'padding:12px;font:600 14px system-ui,sans-serif;cursor:pointer', 'Fill only');
    const close = el('button',
      'background:transparent;color:#b6bbc4;border:0;border-radius:999px;' +
      'padding:12px;font:600 14px system-ui,sans-serif;cursor:pointer', 'Close');
    const collect = () => {
      const profile = {};
      fields.forEach(([key]) => { profile[key] = inputs[key].value.trim(); });
      return profile;
    };
    function onPanelKey(event) {
      // If the page (SPA router) removed the panel, drop the listener
      // instead of leaking one per abandoned panel.
      if (!panel.isConnected) {
        document.removeEventListener('keydown', onPanelKey, true);
        return;
      }
      if (event.key === 'Escape') closePanel();
    }
    function closePanel() {
      document.removeEventListener('keydown', onPanelKey, true);
      panel.remove();
    }
    saveFill.addEventListener('click', () => {
      const profile = collect();
      if (browser.storage && browser.storage.local) {
        browser.storage.local.set({ [PROFILE_KEY]: profile }).catch(() => {});
      }
      const filled = fillForms(profile);
      closePanel();
      showChip(filled ? ('Filled ' + filled + ' field' + (filled === 1 ? '' : 's')) : 'Nothing to fill yet');
    });
    fillOnly.addEventListener('click', () => {
      const filled = fillForms(collect());
      closePanel();
      showChip(filled ? ('Filled ' + filled + ' field' + (filled === 1 ? '' : 's')) : 'Nothing to fill yet');
    });
    close.addEventListener('click', () => closePanel());
    row.appendChild(saveFill);
    row.appendChild(fillOnly);
    row.appendChild(close);
    panel.appendChild(row);
    (document.body || document.documentElement).appendChild(panel);
    document.addEventListener('keydown', onPanelKey, true);
    if (inputs.name) inputs.name.focus();
  }

  let saveTimer = null;
  document.addEventListener('input', (event) => {
    const form = event.target && event.target.closest ? event.target.closest('form') : null;
    if (!form) return;
    if (saveTimer) clearTimeout(saveTimer);
    saveTimer = setTimeout(() => {
      const forms = Array.from(document.querySelectorAll('form'));
      saveDraft(form, forms.indexOf(form));
    }, 300);
  }, true);

  document.addEventListener('invalid', (event) => {
    const field = event.target;
    if (field && field.style) field.style.outline = '2px solid #e87979';
    showChip('Please fix the highlighted fields', null, false);
  }, true);

  document.addEventListener('submit', (event) => {
    // Keep the draft until the next page proves the submission worked;
    // that is what lets us restore it if the submission fails.
    const forms = Array.from(document.querySelectorAll('form'));
    const form = event.target;
    if (form) saveDraft(form, forms.indexOf(form));
  }, true);

  function init() {
    const restored = restoreDrafts();
    if (restored > 0) {
      showChip('Restored your entries (' + restored + ') — tap to clear', () => {
        document.querySelectorAll('form').forEach((form, i) => {
          storageRemove(formKey(form, i));
          formFields(form).forEach((field) => setFieldValue(field, ''));
        });
        hideChip();
      }, true);
    }
    // No always-on Autofill chip: the panel opens only from the 3-dot menu
    // (apex-autofill runtime message below). The restore chip above stays
    // so restored draft entries can be cleared with one tap.
  }

  // Menu-invoked autofill: torproxy.js forwards the native port message
  // {type:'apex-autofill'} to this content script on the active tab.
  try {
    if (typeof browser !== 'undefined' && browser.runtime && browser.runtime.onMessage) {
      browser.runtime.onMessage.addListener((message) => {
        if (message && message.type === 'apex-autofill') {
          openProfilePanel();
          // Synchronous ack object: torproxy treats a resolved
          // sendMessage as delivered and stops retrying.
          return { __apexAck: true };
        }
        return undefined;
      });
    }
  } catch (e) { /* menu bridge unavailable: draft restore still works */ }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init, { once: true });
  } else {
    init();
  }
})();
