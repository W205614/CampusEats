<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { onShow, onHide, onUnload } from '@dcloudio/uni-app';
import { api, loggedIn, uuid, ApiError } from '../../api';
import { useSession } from '../../stores/session';
import { usePagedList } from '../../paged-list';
import QuoteDetails from './QuoteDetails.vue';
import type { components } from '../../../../contracts/openapi';
import type {
  Cart,
  CartItem,
  Address,
  Coupon,
  Selection,
  Quote,
  Checkout,
  CheckoutInput,
} from '../../../../contracts/platform';

type CheckoutIssue = components['schemas']['CheckoutIssue'];
type Pending = { key: string; body: CheckoutInput };
const session = useSession(),
  carts = ref<Cart[]>([]),
  addresses = ref<Address[]>([]),
  selections = ref<Selection[]>([]),
  platformCoupon = ref<string | null>(null),
  remark = ref(''),
  quote = ref<Quote>(),
  previousQuote = ref<Quote>(),
  excluded = ref<string[]>([]),
  issue = ref<CheckoutIssue & { message: string }>(),
  loading = ref(true),
  failure = ref(''),
  busy = ref(false),
  confirmed = ref(false),
  pending = ref<Pending>();
const selected = computed(() =>
  selections.value.filter((s) => !excluded.value.includes(s.storeId)),
);
const missingAddress = computed(() =>
  selected.value.some((s) => s.fulfillment === 'DELIVERY' && !s.addressId),
);
let active = false,
  version = 0,
  quoteSequence = 0;
const walletPage = usePagedList<Coupon>(
  () => '/wallet/page?state=AVAILABLE',
  (row) => row.id,
  () => active,
);
const wallet = walletPage.records,
  walletMore = walletPage.hasMore,
  walletLoading = walletPage.loading;
const pendingKey = () => 'checkout-pending-' + session.session?.id;

watch(
  () => session.session?.token,
  () => {
    version++;
    carts.value = [];
    addresses.value = [];
    walletPage.clear();
    selections.value = [];
    excluded.value = [];
    platformCoupon.value = null;
    remark.value = '';
    pending.value = undefined;
    confirmed.value = false;
    busy.value = loading.value = false;
    failure.value = session.session ? '' : '登录已失效';
    invalidate();
    previousQuote.value = undefined;
  },
  { flush: 'sync' },
);
function invalidate() {
  quoteSequence++;
  issue.value = undefined;
  if (quote.value) previousQuote.value = quote.value;
  quote.value = undefined;
}
function showIssue(error: unknown) {
  const fields =
    error instanceof ApiError && error.data && typeof error.data === 'object'
      ? (error.data as CheckoutIssue)
      : {};
  const coupon = wallet.value.find((row) => row.id === fields.couponId);
  issue.value = {
    ...fields,
    message:
      (coupon ? coupon.name + '：' : '') + (error instanceof Error ? error.message : '操作失败'),
  };
}
function eligible(c: Cart) {
  return addresses.value.filter((a) => a.campusId === c.campusId && a.enabled !== false);
}
function addressLabel(a: Address) {
  return a.buildingName + ' ' + a.room + ' ' + a.consignee;
}
function coupons(store?: string) {
  return wallet.value.filter(
    (c) => c.state === 'AVAILABLE' && (store ? c.storeId === store : !c.storeId),
  );
}
function couponPicker(id?: string | null, store?: string) {
  const items = coupons(store);
  const index = items.findIndex((c) => c.id === id);
  return {
    items,
    range: [store ? '不使用店铺券' : '不使用平台券', ...items.map((c) => c.name)],
    index: index + 1,
    label: items[index]?.name || '不使用',
  };
}
const platform = computed(() => couponPicker(platformCoupon.value));
const stores = computed(() =>
  carts.value.map((cart, index) => {
    const selection = selections.value[index]!;
    const items = eligible(cart);
    const addressIndex = items.findIndex((a) => a.id === selection.addressId);
    const address = items[addressIndex];
    return {
      cart,
      selection,
      coupon: couponPicker(selection.couponId, cart.storeId),
      address: {
        items,
        range: [
          '暂不选择地址',
          ...items.map((a) => (a.isDefault ? '【默认】' : '') + addressLabel(a)),
        ],
        index: addressIndex + 1,
        label: address ? addressLabel(address) : '选择本校区收货地址',
        isDefault: address?.isDefault,
      },
    };
  }),
);
function setCarts(incoming: Cart[], ids: string[]) {
  carts.value = incoming.filter((c) => ids.includes(c.storeId) && c.items.length);
  selections.value = carts.value.map((c) => {
    const existing = selections.value.find((s) => s.storeId === c.storeId);
    return existing
      ? { ...existing, cartVersion: c.cartVersion }
      : {
          storeId: c.storeId,
          cartVersion: c.cartVersion,
          fulfillment: 'PICKUP',
          addressId: null,
          couponId: null,
        };
  });
}
async function load() {
  if (!loggedIn()) return;
  const owner = ++version;
  loading.value = true;
  failure.value = '';
  invalidate();
  try {
    pending.value = uni.getStorageSync(pendingKey()) || undefined;
    const ids = (uni.getStorageSync('checkout-stores') as string[]) || [];
    if (!ids.length) {
      setCarts([], []);
      return;
    }
    const [loadedCarts, loadedAddresses, walletLoaded] = await Promise.all([
      api<Cart[]>('/carts'),
      api<Address[]>('/addresses'),
      walletPage.load(),
    ]);
    if (owner !== version) return;
    if (!walletLoaded) {
      failure.value = '优惠券未能加载，请重试';
      return;
    }
    addresses.value = loadedAddresses;
    setCarts(loadedCarts, ids);
    // Returning from address management can invalidate a selection or reset wallet pagination.
    let reset = false;
    for (const { selection, address, coupon } of stores.value) {
      if (selection.addressId && !address.index) {
        selection.addressId = null;
        reset = true;
      }
      if (selection.couponId && !coupon.index) {
        selection.couponId = null;
        reset = true;
      }
    }
    if (platformCoupon.value && !platform.value.index) {
      platformCoupon.value = null;
      reset = true;
    }
    if (reset) issue.value = { message: '部分地址或优惠券不在当前列表，请重新选择。' };
  } catch (error) {
    if (owner === version)
      failure.value = error instanceof Error ? error.message : '加载结算信息失败';
  } finally {
    if (owner === version) loading.value = false;
  }
}
async function refreshCarts() {
  const owner = version;
  try {
    const incoming = await api<Cart[]>('/carts');
    if (owner === version)
      setCarts(
        incoming,
        carts.value.map((c) => c.storeId),
      );
  } catch (error) {
    if (owner === version)
      failure.value = error instanceof Error ? error.message : '购物车刷新失败';
  }
}
function toggleStore(id: string) {
  if (busy.value) return;
  excluded.value = excluded.value.includes(id)
    ? excluded.value.filter((other) => other !== id)
    : [...excluded.value, id];
  invalidate();
}
async function changeItem(cart: Cart, item: CartItem, delta: number) {
  if (busy.value) return;
  const owner = version;
  busy.value = true;
  invalidate();
  try {
    await api('/stores/' + cart.storeId + '/cart/items', 'POST', {
      cartVersion: cart.cartVersion,
      itemType: item.itemType,
      itemId: item.itemId,
      flavors: item.flavors,
      delta,
    });
  } catch (error) {
    if (owner === version) showIssue(error);
  } finally {
    if (owner === version) await refreshCarts();
    if (owner === version) busy.value = false;
  }
}
function fulfillment(s: Selection, value: unknown) {
  const next = Number(value) ? 'PICKUP' : 'DELIVERY';
  if (next === s.fulfillment) return;
  s.fulfillment = next;
  s.addressId = null;
  invalidate();
}
function input(): CheckoutInput {
  return {
    stores: selected.value.map((s) => ({ ...s })),
    platformCouponId: platformCoupon.value,
    remark: remark.value,
  };
}
async function handleIssue(error: unknown) {
  showIssue(error);
  if (error instanceof ApiError && error.code === 'CART_CHANGED') await refreshCarts();
}
async function preview() {
  if (busy.value || !selected.value.length || missingAddress.value) return;
  invalidate();
  const owner = version,
    sequence = quoteSequence;
  busy.value = true;
  try {
    const result = await api<Quote>('/checkouts/preview', 'POST', input());
    if (owner === version && sequence === quoteSequence) quote.value = result;
  } catch (e) {
    if (owner === version && sequence === quoteSequence) await handleIssue(e);
  } finally {
    if (owner === version) busy.value = false;
  }
}
function viewOrders() {
  uni.switchTab({ url: '/pages/orders/index' });
}
function finish() {
  confirmed.value = true;
  uni.removeStorageSync(pendingKey());
  pending.value = undefined;
  viewOrders();
}
async function lookup(key: string) {
  try {
    await api<Checkout>('/checkouts/by-request/' + key);
    return true;
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) return false;
    throw error;
  }
}
async function submit(recover = false) {
  if (busy.value || confirmed.value) return;
  const owner = version;
  let request = pending.value;
  if (recover) {
    if (!request) return;
  } else {
    if (request || !quote.value) return;
    request = { key: uuid(), body: { ...input(), quoteHash: quote.value.quoteHash } };
    try {
      uni.setStorageSync(pendingKey(), request);
    } catch {
      issue.value = { message: '无法保存提交记录，请检查设备存储空间后重试。订单尚未提交。' };
      return;
    }
    pending.value = request;
  }
  busy.value = true;
  issue.value = undefined;
  let sent = false,
    requote = false;
  try {
    const found = recover && (await lookup(request.key));
    if (owner !== version) return;
    if (!found) {
      sent = true;
      await api<Checkout>('/checkouts', 'POST', request.body, {
        'Idempotency-Key': request.key,
      });
    }
    if (owner === version) finish();
  } catch (error) {
    if (owner !== version) return;
    // Only a definitive rejection of the POST releases this idempotency key.
    if (
      sent &&
      error instanceof ApiError &&
      error.status >= 400 &&
      error.status < 500 &&
      ![408, 429].includes(error.status)
    ) {
      uni.removeStorageSync(pendingKey());
      pending.value = undefined;
      invalidate();
      requote = error.code === 'QUOTE_CHANGED';
    }
    await handleIssue(error);
  } finally {
    if (owner === version) busy.value = false;
  }
  if (requote && owner === version) await preview();
}
function manageAddresses() {
  uni.navigateTo({ url: '/pages/addresses/index' });
}
function backToCart() {
  uni.switchTab({ url: '/pages/cart/index' });
}
onShow(() => {
  active = true;
  void load();
});
function hide() {
  active = false;
  ++version;
  busy.value = false;
  walletPage.cancel();
}
onHide(hide);
onUnload(hide);
</script>

<template>
  <view class="screen checkout">
    <view class="title">确认合并订单</view>
    <view v-if="confirmed" class="card">
      <view class="card-name">订单已提交，请前往订单页付款</view>
      <button class="primary action" @click="viewOrders">查看订单</button>
    </view>
    <view v-else-if="pending" class="card">
      <view>{{ busy ? '正在确认提交结果…' : '上次提交结果尚未确认，请先恢复查询。' }}</view>
      <view v-if="issue && !busy" class="notice">{{ issue.message }}</view>
      <button
        class="primary action"
        :disabled="busy || loading"
        :loading="busy"
        @click="submit(true)"
      >
        查询并恢复原请求
      </button>
    </view>
    <view v-else-if="loading" class="empty">正在加载结算信息…</view>
    <view v-else-if="failure" class="card empty">
      <view class="empty-title">暂时无法结算</view>
      <view>{{ failure }}</view>
      <button class="secondary action" @click="load">{{
        session.session ? '重新加载' : '去登录'
      }}</button>
    </view>
    <template v-else>
      <view v-if="issue && !carts.some((c) => c.storeId === issue?.storeId)" class="notice">{{
        issue.message
      }}</view>
      <view v-if="!stores.length" class="card empty">
        <view class="empty-title">没有可结算的商品。请返回购物车继续选餐。</view>
        <button class="primary action" @click="backToCart">返回购物车</button>
      </view>
      <view v-else class="subtitle">
        已选 {{ selected.length }} 家店，按店选择配送或自取。一次付款，各店分别履约。
      </view>
      <view v-for="store in stores" :key="store.cart.storeId" class="card store">
        <view class="row">
          <text class="store-name">{{ store.cart.campusName }} · {{ store.cart.storeName }}</text>
          <button
            class="secondary small-button"
            :disabled="busy"
            @click="toggleStore(store.cart.storeId)"
          >
            {{ excluded.includes(store.cart.storeId) ? '恢复此店结算' : '暂不结算此店' }}
          </button>
        </view>
        <view v-if="issue?.storeId === store.cart.storeId" class="notice">{{ issue.message }}</view>
        <view v-if="excluded.includes(store.cart.storeId)" class="muted"
          >商品留在购物车，本次不结算。</view
        >
        <template v-else>
          <picker
            :range="['校区配送', '到店自取']"
            :disabled="busy"
            :value="store.selection.fulfillment === 'PICKUP' ? 1 : 0"
            @change="fulfillment(store.selection, $event.detail.value)"
          >
            <view class="row choice">
              <text>履约方式</text>
              <text class="tap"
                >{{ store.selection.fulfillment === 'PICKUP' ? '到店自取' : '校区配送' }} ▾</text
              >
            </view>
          </picker>
          <template v-if="store.selection.fulfillment === 'DELIVERY'">
            <picker
              v-if="store.address.items.length"
              :disabled="busy"
              :range="store.address.range"
              :value="store.address.index"
              @change="
                store.selection.addressId =
                  store.address.items[Number($event.detail.value) - 1]?.id || null;
                invalidate();
              "
            >
              <view class="choice address">
                <text v-if="store.address.isDefault" class="tag">默认</text>
                <text class="tap">{{ store.address.label }} ▾</text>
              </view>
            </picker>
            <view v-else class="notice">
              <view>本校区还没有收货地址</view>
              <button class="secondary small-button" :disabled="busy" @click="manageAddresses"
                >添加收货地址</button
              >
            </view>
          </template>
          <picker
            :range="store.coupon.range"
            :value="store.coupon.index"
            :disabled="busy || !store.coupon.items.length"
            @change="
              store.selection.couponId =
                store.coupon.items[Number($event.detail.value) - 1]?.id || null;
              invalidate();
            "
          >
            <view class="choice" :class="store.coupon.items.length ? 'tap' : 'muted'">
              店铺优惠券：{{ store.coupon.items.length ? store.coupon.label + ' ▾' : '暂无可用券' }}
            </view>
          </picker>
          <view v-for="i in store.cart.items" :key="i.id" class="meal">
            <view class="row">
              <text :class="issue?.cartItemIds?.includes(i.id) ? 'notice' : 'dish'"
                >{{ i.name }} × {{ i.quantity }}</text
              >
              <text class="muted unit">单价 ¥{{ i.price }}</text>
            </view>
            <view class="row">
              <text class="muted flavor">{{ Object.values(i.flavors).join(' / ') }}</text>
              <view class="edit">
                <button
                  v-if="i.quantity > 1"
                  class="secondary small-button"
                  :disabled="busy"
                  @click="changeItem(store.cart, i, -1)"
                >
                  减一份
                </button>
                <button
                  class="secondary small-button"
                  :disabled="busy"
                  @click="changeItem(store.cart, i, -i.quantity)"
                >
                  移除
                </button>
              </view>
            </view>
          </view>
        </template>
      </view>
      <view v-if="stores.length" class="card">
        <view class="row">
          <text class="store-name">优惠与备注</text>
          <button class="secondary small-button" :disabled="busy" @click="manageAddresses"
            >管理各校区收货地址</button
          >
        </view>
        <picker
          :range="platform.range"
          :value="platform.index"
          :disabled="busy || !platform.items.length"
          @change="
            platformCoupon = platform.items[Number($event.detail.value) - 1]?.id || null;
            invalidate();
          "
        >
          <view class="choice" :class="platform.items.length ? 'tap' : 'muted'">
            平台优惠券：{{ platform.items.length ? platform.label + ' ▾' : '暂无可用券' }}
          </view>
        </picker>
        <button
          v-if="walletMore"
          class="secondary small-button"
          :loading="walletLoading"
          :disabled="busy || walletLoading"
          @click="walletPage.load(false)"
          >加载更多可用优惠券</button
        >
        <view class="muted">跨店联合优惠由参与商家承担，实际优惠以报价为准。</view>
        <textarea v-model="remark" maxlength="100" placeholder="订单备注" @input="invalidate" />
        <view class="muted count">{{ remark.length }} / 100</view>
      </view>
      <view v-if="stores.length && !selected.length" class="notice"
        >请至少恢复一家店参与结算。</view
      >
      <view v-else-if="missingAddress" class="notice"
        >请为每家配送店铺选择收货地址，再计算报价。</view
      >
      <button
        :class="quote ? 'secondary' : 'primary'"
        :disabled="!selected.length || missingAddress || busy"
        :loading="busy"
        @click="preview"
        >计算报价</button
      >
      <template v-if="quote">
        <QuoteDetails :quote="quote" :previous="previousQuote" />
        <view class="muted">任一家店校验失败时整批不创建，请核对各店费用及履约方式。</view>
        <button class="primary action" :disabled="busy" @click="submit()"
          >提交订单，随后付款</button
        >
      </template>
    </template>
  </view>
</template>

<style scoped>
.checkout .subtitle {
  margin-bottom: 26rpx;
}
.store-name {
  font-weight: 700;
  font-size: 30rpx;
}
.store-name,
.choice,
.dish,
.flavor {
  min-width: 0;
  overflow-wrap: anywhere;
}
.choice {
  padding: 20rpx 0;
  font-size: 26rpx;
  line-height: 1.5;
  border-bottom: 1px solid #e5ece7;
}
.choice.tap,
.choice .tap {
  font-weight: 600;
  color: #155d42;
}
.address {
  background: #edf6ef;
  padding: 20rpx;
  border-radius: 12rpx;
}
.address .tag {
  margin-right: 10rpx;
}
.meal {
  padding-top: 22rpx;
}
.dish {
  font-weight: 600;
}
.edit {
  display: flex;
  gap: 12rpx;
  margin-top: 12rpx;
}
.edit,
.unit,
.small-button {
  flex-shrink: 0;
}
.checkout .small-button {
  padding: 0 18rpx;
}
.checkout textarea {
  margin: 22rpx 0 0;
  min-height: 120rpx;
  height: 136rpx;
}
.count {
  text-align: right;
}
.action {
  margin-top: 24rpx;
}
/* #ifdef H5 */
.checkout .store-name {
  font-size: 16px;
}
.checkout .choice {
  padding: 13px 0;
  font-size: 14px;
}
.checkout .address {
  padding: 12px;
}
.checkout .small-button {
  padding: 9px 11px;
}
.checkout textarea {
  height: 84px;
  min-height: 84px;
  padding: 12px;
}
.meal {
  padding-top: 13px;
}
@media (max-width: 360px) {
  .checkout .row {
    flex-wrap: wrap;
  }
  .edit {
    margin-left: auto;
  }
}
/* #endif */
</style>
