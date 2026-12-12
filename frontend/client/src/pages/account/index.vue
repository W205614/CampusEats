<script setup lang="ts">
import { ref, watch, computed } from 'vue';
import { onShow, onHide } from '@dcloudio/uni-app';
import { api, toast, loggedIn, ApiError } from '../../api';
import { useSession } from '../../stores/session';
import { usePagedList } from '../../paged-list';
import {
  cents,
  states,
  mergeRecords,
  type CursorPage,
  type Store,
  type Coupon,
} from '../../../../contracts/platform';
const session = useSession();
const stores = ref<Store[]>([]),
  selected = ref(''),
  walletState = ref(''),
  favoriteKind = ref('全部'),
  couponKind = ref('全部'),
  claiming = ref(''),
  removing = ref(false),
  storesFailed = ref(false),
  refreshing = ref(false),
  storesMore = ref(false),
  storesLoading = ref(false);
let cursor: string | null = null,
  sequence = 0,
  storeSequence = 0,
  couponSequence = 0,
  active = true;
type Favorite = {
  targetType: string;
  targetId: string;
  storeId: string;
  storeName: string;
  name: string;
};
const walletPage = usePagedList<Coupon>(
  () => '/wallet/page' + (walletState.value ? '?state=' + walletState.value : ''),
  (row) => row.id,
  () => active,
);
const favoritePage = usePagedList<Favorite>(
  () => '/favorites/page',
  (row) => row.storeId + ':' + row.targetType + ':' + row.targetId,
  () => active,
);
const platformCouponPage = usePagedList<Coupon>(
  () => '/coupons/page',
  (row) => row.id,
  () => active,
);
const storeCouponPage = usePagedList<Coupon>(
  () => '/stores/' + selected.value + '/coupons/page',
  (row) => row.id,
  () => active,
);
const wallet = walletPage.records,
  favorites = favoritePage.records;
const walletMore = walletPage.hasMore,
  walletLoading = walletPage.loading,
  favoriteMore = favoritePage.hasMore,
  favoriteLoading = favoritePage.loading;
const platformCouponMore = platformCouponPage.hasMore,
  platformCouponLoading = platformCouponPage.loading;
const storeCouponMore = storeCouponPage.hasMore,
  storeCouponLoading = storeCouponPage.loading;
const coupons = computed(() =>
  mergeRecords(platformCouponPage.records.value, storeCouponPage.records.value, (row) => row.id),
);
const shownCoupons = computed(() =>
  coupons.value.filter(
    (row) =>
      couponKind.value === '全部' || (couponKind.value === '店铺券' ? row.storeId : !row.storeId),
  ),
);
const favoriteLabel = (row: Favorite) =>
  row.targetType === 'STORE' ? '店铺' : row.targetType === 'DISH' ? '单品' : '套餐';
const shownFavorites = computed(() =>
  favorites.value.filter(
    (row) => favoriteKind.value === '全部' || favoriteLabel(row) === favoriteKind.value,
  ),
);
function offer(c: Coupon) {
  const discount =
    c.kind === 'REDUCTION' ? '减 ¥' + cents(c.value) : Number(c.value) / 1000 + ' 折';
  return (
    (Number(c.thresholdCents) ? '满 ¥' + cents(c.thresholdCents) : '无门槛') + ' · ' + discount
  );
}
const couponsLoaded = computed(
  () => platformCouponPage.loaded.value && (!selected.value || storeCouponPage.loaded.value),
);
const currentSession = () => session.session?.token || '';
watch(
  currentSession,
  () => {
    sequence++;
    storeSequence++;
    couponSequence++;
    stores.value = [];
    selected.value = '';
    walletState.value = claiming.value = '';
    favoriteKind.value = couponKind.value = '全部';
    refreshing.value = storesFailed.value = removing.value = false;
    walletPage.clear();
    favoritePage.clear();
    platformCouponPage.clear();
    storeCouponPage.clear();
    cursor = null;
    storesMore.value = false;
    storesLoading.value = false;
    if (active && session.session) void load();
  },
  { flush: 'sync' },
);
async function loadStores(reset = false) {
  if (!reset && (storesLoading.value || !storesMore.value)) return;
  const current = ++storeSequence,
    token = currentSession();
  storesLoading.value = true;
  storesFailed.value = false;
  try {
    const params = 'limit=50' + (!reset && cursor ? '&cursor=' + encodeURIComponent(cursor) : '');
    const page = await api<CursorPage<Store>>('/stores/page?' + params);
    if (!active || current !== storeSequence || token !== currentSession()) return;
    let rows = mergeRecords(reset ? [] : stores.value, page.records, (row) => row.id);
    if (reset) {
      const previous = selected.value || String(uni.getStorageSync('store-choice') || '');
      if (previous && !rows.some((s) => s.id === previous)) {
        try {
          rows = mergeRecords(rows, [await api<Store>('/stores/' + previous)], (row) => row.id);
        } catch (e) {
          if (!(e instanceof ApiError && e.status === 404)) throw e;
        }
      }
      if (!active || current !== storeSequence || token !== currentSession()) return;
      if (!rows.some((s) => s.id === selected.value))
        selected.value = rows.find((s) => s.id === previous)?.id || rows[0]?.id || '';
    }
    stores.value = rows;
    cursor = page.nextCursor;
    storesMore.value = page.hasMore;
  } catch (e) {
    if (active && current === storeSequence && token === currentSession()) {
      storesFailed.value = true;
      toast(e);
    }
  } finally {
    if (active && current === storeSequence && token === currentSession())
      storesLoading.value = false;
  }
}
async function load(refreshStores = true) {
  if (!loggedIn()) return;
  const current = ++sequence,
    token = currentSession();
  try {
    refreshing.value = true;
    if (refreshStores || !stores.value.length) await loadStores(true);
    if (!active || current !== sequence || token !== currentSession()) return;
    await Promise.all([walletPage.load(), favoritePage.load(), available()]);
  } finally {
    if (active && current === sequence && token === currentSession()) refreshing.value = false;
  }
}
async function available() {
  const current = ++couponSequence,
    token = currentSession(),
    target = selected.value;
  try {
    await Promise.all([
      platformCouponPage.load(),
      target ? storeCouponPage.load() : Promise.resolve(storeCouponPage.clear()),
    ]);
    if (
      !active ||
      current !== couponSequence ||
      token !== currentSession() ||
      target !== selected.value
    )
      return;
  } catch (e) {
    if (active && current === couponSequence && token === currentSession()) toast(e);
  }
}
async function claim(c: Coupon) {
  if (claiming.value === c.id) return;
  const token = currentSession();
  claiming.value = c.id;
  try {
    await api('/coupons/' + c.id + '/claim', 'POST');
    if (!active || token !== currentSession()) return;
    uni.showToast({ title: '领取成功', icon: 'success' });
    await load(false);
  } catch (e) {
    if (active && token === currentSession()) toast(e);
  } finally {
    if (claiming.value === c.id && token === currentSession()) claiming.value = '';
  }
}
async function remove(f: Favorite) {
  if (removing.value) return;
  const token = currentSession();
  removing.value = true;
  try {
    await api('/stores/' + f.storeId + '/favorites/' + f.targetType + '/' + f.targetId, 'DELETE');
    if (active && token === currentSession()) await favoritePage.load();
  } catch (e) {
    if (active && token === currentSession()) toast(e);
  } finally {
    if (token === currentSession()) removing.value = false;
  }
}
async function visit(f: (typeof favorites.value)[number]) {
  const current = sequence,
    token = currentSession();
  try {
    const s =
      stores.value.find((s) => s.id === f.storeId) || (await api<Store>('/stores/' + f.storeId));
    if (!active || current !== sequence || token !== currentSession()) return;
    uni.setStorageSync('campus-choice', s.campusId);
    uni.setStorageSync('store-choice', s.id);
    uni.switchTab({ url: '/pages/menu/index' });
  } catch (e) {
    if (active && current === sequence && token === currentSession()) toast(e);
  }
}
const navTo = (url: string) => uni.navigateTo({ url });
onShow(() => {
  active = true;
  void load();
});
onHide(() => {
  active = false;
  sequence++;
  storeSequence++;
  couponSequence++;
  storesLoading.value = false;
  walletPage.cancel();
  favoritePage.cancel();
  platformCouponPage.cancel();
  storeCouponPage.cancel();
});
</script>
<template>
  <view class="screen">
    <view class="account-heading">
      <view class="title">我的校园生活</view>
      <text class="muted">{{ session.session?.name || '请先登录' }}</text>
    </view>
    <view class="account-actions">
      <button class="account-action" @click="navTo('/pages/addresses/index')">收货地址</button>
      <button class="account-action" @click="navTo('/pages/messages/index')">站内消息</button>
      <button class="account-action" @click="navTo('/pages/profile/index')">个人资料与通知</button>
      <button class="account-action" @click="navTo('/pages/login/index')">账户与退出</button>
    </view>
    <template v-if="session.session">
      <view class="row">
        <view class="section-title">领券中心</view>
        <button class="secondary small-button" :disabled="refreshing" @click="load()">刷新</button>
      </view>
      <view v-if="storesFailed" class="notice">领券店铺读取失败，请刷新后再试。</view>
      <picker
        :disabled="!stores.length"
        :range="stores.map((s) => s.campusName + ' / ' + s.name)"
        :value="stores.findIndex((s) => s.id === selected)"
        @change="
          selected = stores[Number($event.detail.value)]!.id;
          available();
        "
      >
        <view class="card tap"
          >{{ stores.find((s) => s.id === selected)?.name || '选择店铺' }} ▾</view
        >
      </picker>
      <button
        v-if="storesMore"
        class="secondary small-button"
        :loading="storesLoading"
        :disabled="storesLoading"
        @click="loadStores()"
        >加载更多领券店铺</button
      >
      <view class="category-row">
        <button
          v-for="kind in ['全部', '平台券', '店铺券']"
          :key="kind"
          class="category"
          :class="{ active: couponKind === kind }"
          @click="couponKind = kind"
          >{{ kind }}</button
        >
      </view>
      <view
        v-if="!couponsLoaded && (refreshing || platformCouponLoading || storeCouponLoading)"
        class="muted"
        >正在查询优惠…</view
      >
      <view v-else-if="!couponsLoaded" class="notice">部分优惠未能加载，请刷新后查看。</view>
      <view class="card row coupon" v-for="c in shownCoupons" :key="c.id">
        <view>
          <view class="card-name">{{ c.name }} · {{ c.storeId ? '店铺券' : '平台券' }}</view>
          <view class="offer">{{ offer(c) }}</view>
          <view class="muted">有效至 {{ c.endsAt.slice(0, 10) }}</view>
        </view>
        <button
          class="primary small-button"
          :disabled="claiming === c.id || c.claimed >= c.total"
          @click="claim(c)"
          >{{ c.claimed >= c.total ? '已领完' : '领取' }}</button
        >
      </view>
      <button
        v-if="platformCouponMore && couponKind !== '店铺券'"
        class="secondary small-button"
        :loading="platformCouponLoading"
        :disabled="platformCouponLoading"
        @click="platformCouponPage.load(false)"
        >加载更多平台券</button
      >
      <button
        v-if="storeCouponMore && couponKind !== '平台券'"
        class="secondary small-button"
        :loading="storeCouponLoading"
        :disabled="storeCouponLoading"
        @click="storeCouponPage.load(false)"
        >加载更多店铺券</button
      >
      <view v-if="couponsLoaded && !shownCoupons.length" class="empty">{{
        couponKind === '全部'
          ? '当前暂无可领取的优惠券，可以切换店铺看看。'
          : '当前分类暂无优惠券。'
      }}</view>
      <view class="section-title">我的优惠券</view>
      <picker
        :range="['全部状态', '可用', '已锁定', '已使用', '已过期']"
        :value="['', 'AVAILABLE', 'LOCKED', 'USED', 'EXPIRED'].indexOf(walletState)"
        @change="
          walletState =
            ['', 'AVAILABLE', 'LOCKED', 'USED', 'EXPIRED'][Number($event.detail.value)] || '';
          walletPage.load();
        "
      >
        <view class="card tap">筛选优惠券：{{ states[walletState] || '全部状态' }} ▾</view>
      </picker>
      <view v-if="!walletPage.loaded.value && (refreshing || walletLoading)" class="muted"
        >正在读取优惠券…</view
      >
      <button v-else-if="!walletPage.loaded.value" class="secondary" @click="walletPage.load()"
        >重新加载优惠券</button
      >
      <view class="card coupon" v-for="c in wallet" :key="c.id">
        <view class="row">
          <text class="card-name">{{ c.name }}</text>
          <text class="tag" :class="{ gray: c.state !== 'AVAILABLE' }">{{
            states[c.state || ''] || c.state
          }}</text>
        </view>
        <view v-if="c.kind" class="offer">{{ offer(c) }}</view>
        <view class="muted"
          >{{ c.storeId ? '店铺专用' : '平台通用' }} · 到期 {{ c.endsAt.slice(0, 10) }}</view
        >
      </view>
      <button
        v-if="walletMore"
        class="secondary small-button"
        :loading="walletLoading"
        :disabled="walletLoading"
        @click="walletPage.load(false)"
        >加载更多优惠券</button
      >
      <view v-if="walletPage.loaded.value && !wallet.length" class="empty">{{
        walletState ? '该状态下暂无优惠券。' : '还没有优惠券，领取后会保存在这里。'
      }}</view>
      <view class="section-title">我的收藏</view>
      <view class="category-row">
        <button
          v-for="kind in ['全部', '店铺', '单品', '套餐']"
          :key="kind"
          class="category"
          :class="{ active: favoriteKind === kind }"
          @click="favoriteKind = kind"
          >{{ kind }}</button
        >
      </view>
      <view v-if="!favoritePage.loaded.value && (refreshing || favoriteLoading)" class="muted"
        >正在读取收藏…</view
      >
      <button v-else-if="!favoritePage.loaded.value" class="secondary" @click="favoritePage.load()"
        >重新加载收藏</button
      >
      <view v-if="favoriteMore" class="muted">分类仅展示已加载的收藏。</view>
      <view
        class="card"
        v-for="f in shownFavorites"
        :key="f.storeId + ':' + f.targetType + ':' + f.targetId"
      >
        <view class="card-name">{{ f.name || '已停用商品' }} · {{ f.storeName }}</view>
        <view class="row favorite-actions">
          <text class="tag">{{ favoriteLabel(f) }}</text>
          <button class="secondary small-button" @click="visit(f)">进入店铺</button>
          <button class="secondary small-button" :disabled="removing" @click="remove(f)"
            >取消收藏</button
          >
        </view>
      </view>
      <button
        v-if="favoriteMore"
        class="secondary small-button"
        :loading="favoriteLoading"
        :disabled="favoriteLoading"
        @click="favoritePage.load(false)"
        >加载更多收藏</button
      >
      <view v-if="favoritePage.loaded.value && !shownFavorites.length" class="empty">
        {{
          favorites.length
            ? '已加载的收藏中暂无此类内容。'
            : '还没有收藏，去点餐页收藏喜欢的店铺和餐品吧。'
        }}
      </view>
    </template>
  </view>
</template>
<style scoped>
.account-heading {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: 18rpx;
  margin-bottom: 20rpx;
}
.account-heading,
.card-name {
  overflow-wrap: anywhere;
}
.account-actions {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12rpx;
  margin-bottom: 26rpx;
}
.account-action {
  text-align: left;
  color: #174b39;
  font-size: 27rpx;
  font-weight: 650;
  line-height: 1.4;
  padding: 26rpx 20rpx;
  border-radius: 18rpx;
  margin: 0;
  background: #fff;
}
.account-action::after,
.category::after {
  border: none;
}
.category-row,
.favorite-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
  margin: 18rpx 0;
}
.favorite-actions {
  margin-bottom: 0;
}
.favorite-actions .tag {
  margin-right: auto;
}
.category {
  color: #354f44;
  background: #e6ede6;
  border-radius: 32rpx;
  font-size: 25rpx;
  padding: 0 24rpx;
  margin: 0;
}
.category.active {
  background: #175641;
  color: white;
}
.coupon {
  border-left: 6rpx solid #7ba78d;
}
.coupon .tag,
.coupon .small-button {
  flex-shrink: 0;
}
.offer {
  color: #176346;
  font-size: 29rpx;
  font-weight: 650;
  margin: 12rpx 0;
}
</style>
