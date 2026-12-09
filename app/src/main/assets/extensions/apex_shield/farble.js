/* Apex Farbling: per-origin deterministic noise on fingerprinting surfaces
 * (canvas pixels, canvas export, audio buffers, coarse navigator buckets),
 * Brave-style. Noise is seeded by origin so a site gets a stable-but-fake
 * fingerprint instead of your real one.
 */
(function () {
  'use strict';
  try {
    const originKey = location.origin || location.host || 'apex';
    let hash = 2166136261;
    for (let i = 0; i < originKey.length; i++) {
      hash ^= originKey.charCodeAt(i);
      hash = Math.imul(hash, 16777619);
    }
    function rng(seed) {
      let x = (seed >>> 0) || 1;
      return function () {
        x ^= x << 13;
        x ^= x >>> 17;
        x ^= x << 5;
        x >>>= 0;
        return x / 4294967296;
      };
    }
    function addNoise(data, seedBase, step) {
      const next = rng(seedBase);
      for (let i = 0; i < data.length; i += step) {
        data[i] += ((next() * 4 - 2) | 0);
      }
    }

    if (window.CanvasRenderingContext2D) {
      const originalGetImageData = CanvasRenderingContext2D.prototype.getImageData;
      CanvasRenderingContext2D.prototype.getImageData = function () {
        const image = originalGetImageData.apply(this, arguments);
        try {
          addNoise(image.data, (hash + image.width * 31 + image.height) >>> 0, 4);
        } catch (e) { /* best effort */ }
        return image;
      };
    }

    if (window.HTMLCanvasElement) {
      const originalToDataURL = HTMLCanvasElement.prototype.toDataURL;
      HTMLCanvasElement.prototype.toDataURL = function () {
        try {
          if (this.width === 0 || this.height === 0 || this.width > 1024 || this.height > 1024) {
            return originalToDataURL.apply(this, arguments);
          }
          const copy = document.createElement('canvas');
          copy.width = this.width;
          copy.height = this.height;
          const ctx = copy.getContext('2d');
          if (!ctx) return originalToDataURL.apply(this, arguments);
          ctx.drawImage(this, 0, 0);
          const image = ctx.getImageData(0, 0, copy.width, copy.height);
          addNoise(image.data, (hash + copy.width * 131 + copy.height) >>> 0, 4);
          ctx.putImageData(image, 0, 0);
          return originalToDataURL.apply(copy, arguments);
        } catch (e) {
          return originalToDataURL.apply(this, arguments);
        }
      };
    }

    if (window.AudioBuffer && AudioBuffer.prototype.getChannelData) {
      const originalGetChannelData = AudioBuffer.prototype.getChannelData;
      // getChannelData returns the buffer's live array, so re-applying
      // the same delta on every call would accumulate noise without
      // bound on pages that poll the buffer. Farble each array once.
      const farbledArrays = typeof WeakSet !== 'undefined' ? new WeakSet() : null;
      AudioBuffer.prototype.getChannelData = function (channel) {
        const data = originalGetChannelData.apply(this, arguments);
        try {
          if (!farbledArrays || !farbledArrays.has(data)) {
            if (farbledArrays) farbledArrays.add(data);
            const next = rng((hash + channel * 777 + data.length) >>> 0);
            for (let i = 0; i < data.length; i += 97) {
              data[i] += (next() - 0.5) * 0.0004;
            }
          }
        } catch (e) { /* best effort */ }
        return data;
      };
    }

    try {
      Object.defineProperty(navigator, 'hardwareConcurrency', {
        get: function () { return 8; },
        configurable: true
      });
    } catch (e) { /* read-only in this engine */ }
    try {
      Object.defineProperty(navigator, 'deviceMemory', {
        get: function () { return 8; },
        configurable: true
      });
    } catch (e) { /* unsupported: fine */ }
  } catch (e) {
    /* Farbling must never break the page. */
  }
})();
