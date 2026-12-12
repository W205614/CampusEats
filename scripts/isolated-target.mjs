// Playwright runs globalSetup before worker fixtures (including login), but not for --list.
export default function requireIsolatedTarget() {
  const { BASE_URL, ADMIN_PASSWORD } = process.env;
  const port = Number(/^http:\/\/(?:127\.0\.0\.1|localhost):([1-9]\d{3,4})$/.exec(BASE_URL)?.[1]);
  if (!(port >= 1024 && port <= 65535) || port === 18083 || !ADMIN_PASSWORD?.trim()) {
    throw new Error(
      'Set BASE_URL to an isolated HTTP loopback origin with a non-daily port and provide its ADMIN_PASSWORD.',
    );
  }
}
