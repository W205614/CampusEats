import { asSession, expect, test } from './helpers';

test('campus search keeps its scope on Enter, resets filters and retries menu reads', async ({
  page,
}) => {
  const queries: URL[] = [];
  let first = true;
  await page.route('**/api/v1/user/stores/*/products?*', async (route) => {
    if (first) {
      first = false;
      return route.abort();
    }
    return route.continue();
  });
  page.on('request', (r) => {
    if (r.url().includes('/user/search/page?')) queries.push(new URL(r.url()));
  });
  await page.goto('/app/');
  await expect(page.getByText('菜单加载失败')).toBeVisible();
  await expect(page.getByText('暂无餐品，请切换店铺或搜索条件。')).toHaveCount(0);
  await page.getByText('重新加载', { exact: true }).click();
  await expect(page.locator('.menu-product').first()).toBeVisible();
  await page.locator('.discovery-filters input').fill('20');
  await page.getByText('仅有货', { exact: true }).click();
  await expect(page.getByText('餐品搜索结果', { exact: true })).toBeVisible();
  const input = page.getByRole('searchbox');
  await input.fill('番茄');
  await input.press('Enter');
  await expect.poll(() => queries.at(-1)?.searchParams.get('query')).toBe('番茄');
  expect(queries.at(-1)?.searchParams.get('maxPriceCents')).toBe('2000');
  expect(queries.at(-1)?.searchParams.get('inStock')).toBe('true');
  await page.getByText('重置', { exact: true }).click();
  await expect(input).toHaveValue('');
  await expect(page.locator('.discovery-filters input')).toHaveValue('');
  await expect(page.getByText('餐品搜索结果', { exact: true })).toHaveCount(0);
  await expect(page.locator('.menu-product').first()).toBeVisible();
});

test('cart distinguishes pending and failed reads and locks checkout during edits', async ({
  page,
  userSession,
}) => {
  await asSession(page, userSession, true);
  let unblock!: () => void;
  const pending = new Promise<void>((resolve) => {
    unblock = resolve;
  });
  let fail = true;
  let edited = false;
  await page.route('**/api/v1/user/carts', async (route) => {
    if (fail) {
      fail = false;
      await pending;
      return route.abort();
    }
    return route.fulfill({
      json: {
        code: 'OK',
        data: [
          {
            storeId: '1',
            cartVersion: '1',
            campusId: '1',
            campusName: '校区一',
            storeName: '一食堂',
            items: [
              {
                id: '4',
                name: '套餐',
                price: '9.99',
                quantity: edited ? 3 : 2,
                flavors: {},
                itemType: 'DISH',
                itemId: '1',
              },
            ],
          },
          {
            storeId: '2',
            cartVersion: '1',
            campusId: '2',
            campusName: '校区二',
            storeName: '二食堂',
            items: [
              {
                id: '5',
                name: '茶',
                price: '3.10',
                quantity: 1,
                flavors: {},
                itemType: 'DISH',
                itemId: '4',
              },
            ],
          },
        ],
      },
    });
  });
  let finish!: () => void;
  const editing = new Promise<void>((resolve) => {
    finish = resolve;
  });
  await page.route('**/api/v1/user/stores/1/cart/items', async (route) => {
    await editing;
    edited = true;
    await route.fulfill({ json: { code: 'OK', data: {} } });
  });
  await page.goto('/app/pages/cart/index');
  await expect(page.getByText('正在加载购物车…')).toBeVisible();
  await expect(page.getByText('去选餐')).toHaveCount(0);
  unblock();
  await expect(page.getByText('购物车未能更新')).toBeVisible();
  await page.getByText('重新加载', { exact: true }).click();
  for (let i = 0; i < 2; i++) await page.getByText('选择此店', { exact: true }).first().click();
  const pay = page.getByText('合并结算 2 家店', { exact: true });
  await expect(page.locator('.summary .money')).toHaveText('¥23.08');
  await page.getByText('＋', { exact: true }).first().click();
  await expect(pay).toHaveAttribute('disabled', /.*/);
  await expect(page.getByText('清空本店').first()).toHaveAttribute('disabled', /.*/);
  finish();
  await expect(page.locator('.summary .money')).toHaveText('¥33.07');
  await expect(pay).not.toHaveAttribute('disabled', /.*/);
});

test('the workbench opens scoped pending claims and exposes mobile navigation', async ({
  page,
  adminSession,
}) => {
  await asSession(page, adminSession);
  await page.setViewportSize({ width: 375, height: 812 });
  await page.goto('/admin/');
  const tasks = page.getByText('全平台 · 待处理售后', { exact: true });
  await expect(tasks).toBeVisible();
  await tasks.click();
  await expect(page).toHaveURL(/operations\/aftersales\?state=PENDING/);
  await page.getByRole('button', { name: '工作菜单' }).click();
  await page.getByRole('link', { name: '订单履约' }).click();
  await expect(page.getByPlaceholder('在已加载订单中搜索订单号')).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
});
