import '@testing-library/jest-dom/vitest';
import { afterEach, beforeEach, vi } from 'vitest';
import { cleanup, configure } from '@testing-library/react';

// Pages render a lot of MUI in jsdom; on a busy machine the first screen can take more than the default second.
configure({ asyncUtilTimeout: 5000 });

// Node's Request cannot resolve the app's relative /api URLs; resolve them against the test page.
const NodeRequest = globalThis.Request;
globalThis.Request = class extends NodeRequest {
  constructor(input, init) {
    super(typeof input === 'string' ? new URL(input, window.location.href) : input, init);
  }
};

// Tests never reach a server: every API call answers with an empty JSON list.
beforeEach(() => {
  vi.stubGlobal('fetch', vi.fn(async () => new Response('[]', { status: 200, headers: { 'Content-Type': 'application/json' } })));
});

afterEach(() => {
  cleanup();
  localStorage.clear();
  vi.unstubAllGlobals();
});
