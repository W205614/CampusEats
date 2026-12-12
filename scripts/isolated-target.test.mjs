import assert from 'node:assert/strict';
import { test } from 'node:test';
import requireIsolatedTarget from './isolated-target.mjs';

test('login checks require an explicit isolated origin and credentials, including in CI', () => {
  process.env.CI = 'true';
  process.env.ADMIN_PASSWORD = 'fixture-only';
  delete process.env.BASE_URL;
  assert.throws(requireIsolatedTarget, /BASE_URL/);
  for (const url of [
    'http://localhost:18083',
    'http://127.0.0.1:18083',
    'http://127.0.0.1:018083',
    'http://127.0.0.1',
    'http://localhost:65536',
    'http://example.org:18183',
    'http://localhost:18183@example.org:18183',
    'http://127.0.0.1:18183/admin',
  ]) {
    process.env.BASE_URL = url;
    assert.throws(requireIsolatedTarget, /BASE_URL/);
  }
  for (const origin of ['http://127.0.0.1:18183', 'http://localhost:28183']) {
    process.env.BASE_URL = origin;
    assert.doesNotThrow(requireIsolatedTarget);
  }
  delete process.env.ADMIN_PASSWORD;
  assert.throws(requireIsolatedTarget, /ADMIN_PASSWORD/);
});
