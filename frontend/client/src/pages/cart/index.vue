<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { onHide, onShow, onUnload } from '@dcloudio/uni-app';
import { api, toast, loggedIn, confirm, image } from '../../api';
import { useSession } from '../../stores/session';
import { cents, type Cart, type CartItem } from '../../../../contracts/platform';

function summarize(cart: Cart) {
  let quantity = 0,
    subtotal = 0;
  for (const item of cart.items) {
    // The API returns decimal yuan. Multiply quantities only after converting to integer cents.
    if (!/^\d+(?:\.\d{1,2})?$/.test(item.price)) throw new Error('商品价格异常，请刷新购物车');
    const [yuan, fraction = ''] = item.price.split('.');
    const unit = Number(yuan) * 100 + Number(fraction.padEnd(2, '0'));
    subtotal += unit * item.quantity;
    quantity += item.quantity;
  }
  return { ...cart, quantity, subtotal };
}

const session = useSession(),
  carts = ref<ReturnType<typeof summarize>[]>([]),
  selected = ref<string[]>([]),
  loading = ref(true),
  failure = ref(''),
  editing = ref(false),
  leaving = ref(false);
const locked = computed(() => loading.value || !!failure.value || editing.value || leaving.value);
const total = computed(() => {
  let quantity = 0,
    subtotal = 0;
  for (const cart of carts.value) {
    if (!selected.value.includes(cart.storeId)) continue;
    quantity += cart.quantity;
    subtotal += cart.subtotal;
  }
  return { quantity, subtotal };
});
let sessionVersion = 0,
  loadSequence = 0,
  active = false;
watch(
  () => session.session?.token,
  () => {
    sessionVersion++;
    loadSequence++;
    carts.value = [];
    selected.value = [];
    failure.value = session.session ? '' : '请登录后查看购物车';
    loading.value = editing.value = leaving.value = false;
  },
  { flush: 'sync' },
);
async function load() {
  if (!loggedIn()) return;
  const sequence = ++loadSequence;
  loading.value = true;
  failure.value = '';
  try {
    const result = await api<Cart[]>('/carts');
    if (sequence !== loadSequence) return;
    carts.value = result.filter((c) => c.items.length).map(summarize);
    selected.value = selected.value.filter((id) => carts.value.some((c) => c.storeId === id));
  } catch (e) {
    if (sequence === loadSequence) {
      failure.value = e instanceof Error ? e.message : '暂时无法获取购物车';
    } else if (active && !session.session) toast(e);
  } finally {
    if (sequence === loadSequence) loading.value = false;
  }
}
function toggle(id: string) {
  if (locked.value) return;
  if (selected.value.includes(id)) selected.value = selected.value.filter((x) => x !== id);
  else if (selected.value.length === 20) toast(new Error('一次最多合并 20 家店'));
  else selected.value = [...selected.value, id];
}
async function edit(cart: Cart, item?: CartItem, delta?: number) {
  if (locked.value) return;
  const owner = sessionVersion,
    sequence = loadSequence;
  editing.value = true;
  try {
    if (!item && (!(await confirm('清空这家店的购物车？')) || sequence !== loadSequence)) return;
    const path = '/stores/' + cart.storeId + '/cart/';
    try {
      if (item) {
        await api(path + 'items', 'POST', {
          cartVersion: cart.cartVersion,
          itemType: item.itemType,
          itemId: item.itemId,
          flavors: item.flavors,
          delta,
        });
      } else await api(path + 'clear', 'POST', { version: cart.cartVersion });
    } catch (e) {
      if (active && (owner === sessionVersion || !session.session)) toast(e);
    }
    // A timeout may hide a committed change. Require a fresh version before another action.
    if (active && owner === sessionVersion) await load();
  } finally {
    if (owner === sessionVersion) editing.value = false;
  }
}
function checkout() {
  if (locked.value || !selected.value.length) return;
  leaving.value = true;
  try {
    uni.setStorageSync('checkout-stores', selected.value);
    uni.navigateTo({
      url: '/pages/checkout/index',
      fail: () => {
        leaving.value = false;
        toast(new Error('未能打开结算页，请重试'));
      },
    });
  } catch (error) {
    leaving.value = false;
    toast(error);
  }
}
function chooseFood() {
  uni.switchTab({ url: '/pages/menu/index' });
}
onShow(() => {
  active = true;
  leaving.value = false;
  void load();
});
function hide() {
  active = false;
  loadSequence++;
}
onHide(hide);
onUnload(hide);
</script>
<template>
  <view class="screen cart">
    <view class="title">我的购物车</view>
    <view class="subtitle">按店铺选择商品，跨校区也能一起结算。</view>
    <view v-if="failure" class="card empty">
      <view class="empty-title">购物车未能更新</view>
      <view>{{ failure }}</view>
      <button class="secondary return" @click="load">{{
        session.session ? '重新加载' : '去登录'
      }}</button>
    </view>
    <view v-else-if="loading && !editing" class="empty">正在加载购物车…</view>
    <view v-else-if="!carts.length" class="card empty">
      <view class="empty-title">购物车还是空的，去挑一份喜欢的餐吧。</view>
      <button class="primary return" @click="chooseFood">去选餐</button>
    </view>
    <template v-else>
      <view
        v-for="(c, index) in carts"
        :key="c.storeId"
        class="card store-card"
        :class="{
          chosen: selected.includes(c.storeId),
          'next-campus': index > 0 && c.campusId !== carts[index - 1]?.campusId,
        }"
      >
        <view class="row store-head" @click="toggle(c.storeId)">
          <text class="store-name">{{ c.campusName }} · {{ c.storeName }}</text>
          <button
            class="secondary small-button pick"
            :disabled="locked"
            @click.stop="toggle(c.storeId)"
          >
            {{ selected.includes(c.storeId) ? '已选择' : '选择此店' }}
          </button>
        </view>
        <view v-for="i in c.items" :key="i.id" class="row meal">
          <image v-if="i.image" class="thumbnail" :src="image(i.image)" mode="aspectFill" />
          <view class="description">
            <view class="dish">{{ i.name }}</view>
            <view v-if="Object.keys(i.flavors).length" class="muted">{{
              Object.values(i.flavors).join(' / ')
            }}</view>
            <view class="unit">¥{{ i.price }}</view>
          </view>
          <view class="quantity counter">
            <button
              class="secondary"
              :disabled="locked"
              :aria-label="'减少一份' + i.name"
              @click="edit(c, i, -1)"
              >−</button
            >
            <text>{{ i.quantity }}</text>
            <button
              class="secondary"
              :disabled="locked || i.quantity >= 50"
              :aria-label="'增加一份' + i.name"
              @click="edit(c, i, 1)"
              >＋</button
            >
          </view>
        </view>
        <view class="row store-foot">
          <button class="clear" :disabled="locked" @click="edit(c)">清空本店</button>
          <view class="store-total"
            >{{ c.quantity }} 件 · 商品小计 <text>¥{{ cents(c.subtotal) }}</text></view
          >
        </view>
      </view>
      <view class="summary" aria-live="polite">
        <view class="row">
          <view class="amount">
            <view class="summary-label"
              >已选 {{ selected.length }} 家店 · {{ total.quantity }} 件</view
            >
            <view class="summary-label"
              >商品小计 <text class="money">¥{{ cents(total.subtotal) }}</text></view
            >
          </view>
          <button class="primary pay" :disabled="locked || !selected.length" @click="checkout">
            合并结算 {{ selected.length }} 家店
          </button>
        </view>
        <view class="hint">{{
          editing ? '正在更新购物车…' : '优惠、包装费和配送费以结算页报价为准'
        }}</view>
      </view>
    </template>
  </view>
</template>

<style scoped>
.cart .subtitle {
  margin-bottom: 28rpx;
}
.store-card {
  border: 2rpx solid transparent;
}
.store-card.chosen {
  border-color: #428165;
}
.next-campus {
  margin-top: 40rpx;
}
.store-head {
  margin-bottom: 8rpx;
}
.store-name,
.dish,
.store-total,
.description {
  min-width: 0;
  overflow-wrap: anywhere;
}
.store-name {
  font-size: 30rpx;
  font-weight: 700;
}
.pick,
.counter,
.clear {
  flex-shrink: 0;
}
.chosen .pick {
  color: white;
  background: #185541;
}
.meal {
  border-bottom: 1px solid #ebefeb;
  padding: 22rpx 0;
}
.thumbnail {
  width: 90rpx;
  height: 90rpx;
  border-radius: 12rpx;
  flex-shrink: 0;
}
.description {
  flex: 1;
}
.dish {
  font-weight: 600;
}
.unit {
  margin-top: 6rpx;
  color: #17583e;
}
.counter {
  gap: 12rpx;
  font-variant-numeric: tabular-nums;
}
.store-foot {
  margin-top: 14rpx;
}
.clear {
  padding: 0;
  margin: 0;
  background: transparent;
  line-height: 70rpx;
  color: #656f69;
  font-size: 24rpx;
}
.clear::after {
  border: 0;
}
.store-total {
  text-align: right;
  font-size: 24rpx;
}
.store-total text {
  font-size: 30rpx;
  font-weight: 650;
}
.summary {
  position: sticky;
  bottom: 0;
  /* #ifdef H5 */
  bottom: var(--window-bottom);
  /* #endif */
  z-index: 2;
  border-radius: 24rpx;
  padding: 22rpx 26rpx;
  background: #123f34;
  color: white;
}
.summary-label,
.hint {
  font-size: 23rpx;
  line-height: 1.6;
}
.money {
  display: inline-block;
  font-weight: 700;
  font-size: 34rpx;
}
.summary .pay {
  background: #e9f6d8 !important;
  color: #133e30 !important;
  padding: 0 24rpx;
  white-space: nowrap;
  flex-shrink: 0;
}
.hint {
  color: #d1e6dc;
  margin-top: 8rpx;
}
.return {
  margin-top: 30rpx;
}
/* #ifdef H5 */
.cart .store-name,
.store-total text {
  font-size: 16px;
}
.cart .meal {
  padding: 12px 0;
}
.cart .thumbnail {
  width: 50px;
  height: 50px;
  border-radius: 8px;
}
.cart .counter {
  gap: 10px;
}
.counter .secondary {
  width: 38px;
  height: 38px;
  min-height: 38px;
  padding: 0;
  margin: 0;
  line-height: 38px;
  border-radius: 50%;
  font-size: 19px;
}
.clear {
  line-height: 40px;
  font-size: 14px;
}
.store-total,
.summary-label,
.hint {
  font-size: 13px;
}
.summary {
  padding: 14px 16px;
  border-radius: 15px;
}
.summary .pay {
  padding: 11px 14px;
}
.summary .money {
  font-size: 20px;
}
@media (max-width: 360px) {
  .cart .thumbnail {
    display: none;
  }
  .summary .row {
    flex-wrap: wrap;
  }
  .summary .pay {
    flex-grow: 1;
  }
}
/* #endif */
</style>
