import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { test, expect } from '@playwright/test';
import { asSession, call } from '../tests/helpers';
import type { Session } from '../../contracts/models';

const path = '/platform/payment-exceptions';

test('payment exception diagnostics and recheck use the actual workbench and API', async ({
  page,
  browser,
  request,
}) => {
  const project = process.env.STABILITY_PROJECT ?? '';
  const base = new URL(process.env.BASE_URL ?? 'http://127.0.0.1:18083');
  const password = process.env.ADMIN_PASSWORD;
  if (!/^campuseats-stability-[a-z0-9-]+$/.test(project) ||
      base.hostname !== '127.0.0.1' || !base.port || base.port === '18083' || !password) {
    throw new Error('Use a dedicated stability Compose project and its loopback endpoint and credentials.');
  }
  function docker(...args: string[]) {
    return execFileSync('docker', args, { encoding: 'utf8', timeout: 10_000 }).trim();
  }
  function container(service: string) {
    const id = docker('ps', '-q', '--filter', `label=com.docker.compose.project=${project}`,
      '--filter', `label=com.docker.compose.service=${service}`);
    expect(id).toMatch(/^[a-f0-9]{12}$/);
    return id;
  }
  expect(docker('port', container('web'), '80/tcp')).toBe(base.host);
  const mysql = container('mysql');
  expect(docker('inspect', '-f', '{{range .Mounts}}{{if eq .Destination "/var/lib/mysql"}}{{.Name}}{{end}}{{end}}', mysql))
    .toBe(project + '_mysql-data');

  const id = randomUUID().replaceAll('-', '');
  const checkoutBase = 900_000_000_000_000n + BigInt('0x' + id.slice(0, 11)) * 10n;
  const states = ['UNKNOWN', 'REVIEW', 'CLOSING'];
  const checkouts = states.map((_, i) => String(checkoutBase + BigInt(i)));
  const inserts = states.map((state, i) =>
    `('${id.slice(0, -1)}${i}',${checkouts[i]},1,'stability-${id}-${i}','NATIVE','${state}','wx-fixture',1250,
      DATE_ADD(NOW(),INTERVAL 15 MINUTE),NOW(),'2026-12-01 08:09:10','FIXTURE_ERROR',${i === 2 ? 1 : 0},
      '127.0.0.1',1,${i === 1 ? 5 : 0},DATE_ADD(NOW(),INTERVAL 15 MINUTE))`).join(',');
  execFileSync('docker', ['exec', '-i', mysql, 'sh', '-c',
    'MYSQL_PWD="$MYSQL_PASSWORD" mysql --user=campus sky_take_out'], {
      input: `INSERT INTO payment_intent(
        id,checkout_id,user_id,request_key,channel,state,app_id,total_cents,expires_at,created_at,updated_at,
        last_error,close_requested,client_ip,submitted,attempts,next_check_at
      ) VALUES ${inserts};`, timeout: 10_000,
    });

  const admin = await call<Session>(request, '/admin/auth/login', '', 'POST', {
    username: 'admin', password,
  });
  const username = 'stability_' + id.slice(0, 10);
  const initial = 'Initial!' + id;
  await call(request, '/platform/staff', admin.token, 'POST', {
    username, name: '验收店长', role: 'SHOP_MANAGER', storeId: '1', enabled: true, password: initial,
  });
  const firstManager = await call<Session>(request, '/admin/auth/login', '', 'POST', {
    username, password: initial,
  });
  const changed = 'Changed!' + id;
  await call(request, '/admin/auth/password', firstManager.token, 'POST', {
    oldPassword: initial, password: changed,
  });
  const manager = await call<Session>(request, '/admin/auth/login', '', 'POST', {
    username, password: changed,
  });
  for (const method of ['GET', 'POST']) {
    const url = method === 'GET' ? path : `${path}/${id.slice(0, -1)}1/retry`;
    const rejected = await request.fetch('/api/v1' + url, {
      method, headers: { Authorization: 'Bearer ' + manager.token },
    });
    expect(rejected.status()).toBe(403);
  }

  await asSession(page, admin);
  await page.goto('/admin/channel-payments');
  await expect(page.getByRole('columnheader', { name: '处理失败次数' })).toBeVisible();
  const rows = checkouts.map((checkout) => page.getByRole('row').filter({ hasText: checkout }));
  for (let i = 0; i < rows.length; i++) {
    await expect(rows[i].getByRole('cell', { name: states[i], exact: true })).toBeVisible();
    await expect(rows[i].getByRole('cell', { name: i === 1 ? '5' : '0', exact: true })).toBeVisible();
    await expect(rows[i].getByRole('cell', { name: i === 2 ? '是' : '否', exact: true })).toBeVisible();
    await expect(rows[i].getByRole('cell', { name: /^2026\/12\/0?1\s+08:09:10$/ })).toBeVisible();
    await expect(rows[i].getByRole('button', { name: '重新查单' })).toHaveCount(i === 1 ? 1 : 0);
  }
  const retry = page.waitForResponse((r) => r.url().endsWith(`${path}/${id.slice(0, -1)}1/retry`));
  await rows[1].getByRole('button', { name: '重新查单' }).click();
  expect((await retry).ok()).toBeTruthy();
  await expect(rows[1].getByRole('cell', { name: 'UNKNOWN', exact: true })).toBeVisible();
  await expect(rows[1].getByRole('cell', { name: 'PAYMENT_UNCONFIGURED', exact: true })).toBeVisible();
  await expect(rows[1].getByRole('button', { name: '重新查单' })).toHaveCount(0);

  const shop = await browser.newPage();
  try {
    await asSession(shop, manager);
    await shop.goto(base.origin + '/admin/channel-payments');
    await expect(shop.getByRole('heading', { name: '渠道收款与对账' })).toBeVisible();
    await expect(shop.getByRole('heading', { name: '待核对支付' })).toHaveCount(0);
  } finally {
    await shop.close();
  }
});
