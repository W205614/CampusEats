import { execFileSync } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { test, expect } from '@playwright/test';
import { asSession, call } from '../tests/helpers';
import type { Session } from '../../contracts/models';

const path = '/platform/payment-exceptions';

test('workbench pages payment exceptions, statements and differences and records reviews', async ({
  page,
  browser,
  request,
}) => {
  const project = process.env.STABILITY_PROJECT ?? '';
  const base = new URL(process.env.BASE_URL!);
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
  const checkoutBase = BigInt(Date.now()) * 1000n;
  const signedFee = -Number.parseInt('1' + id.slice(0, 6), 16);
  const states = ['UNKNOWN', 'REVIEW', 'CLOSING'];
  const checkouts = states.map((_, i) => String(checkoutBase + BigInt(i)));
  const reviewId = id.slice(0, -2) + '01';
  const inserts = Array.from({ length: 51 }, (_, i) =>
    `('${id.slice(0, -2)}${String(i).padStart(2, '0')}',${checkouts[i] ?? checkoutBase - BigInt(i)},1,'stability-${id}-${i}','NATIVE','${states[i] ?? 'UNKNOWN'}','wx-fixture',1250,
      DATE_ADD(NOW(),INTERVAL 15 MINUTE),NOW(),'2026-12-01 08:09:10','FIXTURE_ERROR',${i === 2 ? 1 : 0},
      '127.0.0.1',1,${i === 1 ? 5 : 0},DATE_ADD(NOW(),INTERVAL 15 MINUTE))`).join(',');
  const statements = Array.from({ length: 51 }, (_, i) =>
    `(1,DATE_SUB(@firstDate,INTERVAL ${i + 1} DAY),'DIFFERENCES',${i ? 0 : signedFee},NOW())`,
  ).join(',');
  const differences = Array.from({ length: 51 }, (_, i) =>
    `(@statement,1,'diff-${id}-${i}','EXTERNAL_ONLY',1250)`,
  ).join(',');
  execFileSync('docker', ['exec', '-i', mysql, 'sh', '-c',
    'MYSQL_PWD="$MYSQL_PASSWORD" mysql --user=campus sky_take_out'], {
      input: `INSERT INTO payment_intent(
        id,checkout_id,user_id,request_key,channel,state,app_id,total_cents,expires_at,created_at,updated_at,
        last_error,close_requested,client_ip,submitted,attempts,next_check_at
      ) VALUES ${inserts};
      SET @firstDate = (SELECT COALESCE(MIN(business_date),CURDATE()) FROM channel_reconciliation WHERE store_id=1);
      INSERT INTO channel_reconciliation(store_id,business_date,state,fee_cents,created_at)
      VALUES ${statements};
      SET @statement = LAST_INSERT_ID();
      INSERT INTO channel_difference(reconciliation_id,store_id,reference,kind,actual_cents)
      VALUES ${differences};`, timeout: 10_000,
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
  for (const [method, url] of [
    ['GET', path],
    ['GET', path + '/page'],
    ['POST', `${path}/${reviewId}/retry`],
  ] as const) {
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
  const olderPayment = page.getByText(String(checkoutBase - 50n), { exact: true });
  await expect(olderPayment).toHaveCount(0);
  await page.getByRole('button', { name: '加载更多待核对支付' }).click();
  await expect(olderPayment).toBeVisible();
  const retry = page.waitForResponse((r) => r.url().endsWith(`${path}/${reviewId}/retry`));
  await rows[1].getByRole('button', { name: '重新查单' }).click();
  expect((await retry).ok()).toBeTruthy();
  await expect(rows[1].getByRole('cell', { name: 'UNKNOWN', exact: true })).toBeVisible();
  await expect(rows[1].getByRole('cell', { name: 'PAYMENT_UNCONFIGURED', exact: true })).toBeVisible();
  await expect(rows[1].getByRole('button', { name: '重新查单' })).toHaveCount(0);

  const billFee = page.getByText(String(signedFee), { exact: true });
  await expect(billFee).toHaveCount(0);
  await page.getByRole('button', { name: '加载更多账单' }).click();
  await expect(billFee).toBeVisible();

  const reference = 'diff-' + id + '-0';
  const difference = page.getByRole('row').filter({ hasText: reference });
  await expect(difference).toHaveCount(0);
  await page.getByRole('button', { name: '加载更多差异' }).click();
  await expect(difference).toBeVisible();
  page.once('dialog', (dialog) => dialog.accept('核对凭据 ' + id));
  const review = page.waitForResponse((r) =>
    /\/channel-differences\/\d+\/review$/.test(r.url()),
  );
  await difference.getByRole('button', { name: '记录核对' }).click();
  expect((await review).ok()).toBeTruthy();
  await expect(difference).toHaveCount(0);
  await page.getByText('已核对', { exact: true }).click();
  await expect(difference).toContainText('核对凭据 ' + id);
  await expect(difference.getByRole('button', { name: '记录核对' })).toHaveCount(0);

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
