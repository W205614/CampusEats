<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { onShow, onHide } from '@dcloudio/uni-app';
import { api, toast, loggedIn, ApiError } from '../../api';
import { useStoreReviews } from './store-reviews';
import { useSession } from '../../stores/session';
import {
  type Campus,
  type Store,
  type Product,
  type Cart,
  type CursorPage,
  mergeRecords,
} from '../../../../contracts/platform';
import MealCard from './MealCard.vue';
import MealPrice from './MealPrice.vue';

const session = useSession(),
  campuses = ref<Campus[]>([]),
  stores = ref<Store[]>([]),
  campus = ref(''),
  store = ref<Store>(),
  products = ref<(Product & { storeName?: string })[]>([]),
  categories = ref<{ id: string; name: string }[]>([]),
  category = ref(''),
  openFilter = ref(0),
  stockOnly = ref(false),
  maxPrice = ref(''),
  campusSearch = ref(false),
  matchedStores = ref<Store[]>([]),
  query = ref(''),
  chosen = ref<Product>(),
  flavors = ref<Record<string, string>>({}),
  cart = ref<Cart>(),
  busy = ref(false),
  menuLoading = ref(false),
  failure = ref<'campuses' | 'stores' | 'menu' | 'search'>(),
  validation = ref(''),
  storesMore = ref(false),
  storesLoading = ref(false),
  searchMore = ref(false),
  matchedMore = ref(false),
  searchLoading = ref(false),
  matchedLoading = ref(false);
let menuSequence = 0,
  storeSequence = 0,
  searchSequence = 0,
  loadSequence = 0,
  active = true;
let storeCursor: string | null = null,
  searchCursor: string | null = null,
  matchedCursor: string | null = null;
let loadedCampus = '',
  appliedSearch = '';
const loadingCampuses = ref(false);
const loading = computed(
  () =>
    loadingCampuses.value ||
    (storesLoading.value && !stores.value.length) ||
    menuLoading.value ||
    (searchLoading.value && !products.value.length),
);
const itemCount = computed(() => cart.value?.items.reduce((n, item) => n + item.quantity, 0) || 0);
const campusName = computed(() => campuses.value.find((c) => c.id === campus.value)?.name);
function retry() {
  if (failure.value === 'campuses') return load();
  if (failure.value === 'stores') return loadStores();
  if (failure.value === 'search') return searchCampus();
  return menu();
}
function clearFilters() {
  query.value = category.value = maxPrice.value = validation.value = '';
  openFilter.value = 0;
  stockOnly.value = false;
}
function reset() {
  clearFilters();
  void menu();
}
function confirmQuery() {
  if (campusSearch.value) void searchCampus();
  else void menu();
}
function goToCart() {
  uni.switchTab({ url: '/pages/cart/index' });
}
const currentSession = () => session.session?.token || '';
const {
  reviews,
  reviewsMore,
  reviewsLoading,
  reviewsFailed,
  showReviews,
  openReviews,
  closeReviews,
} = useStoreReviews(store, currentSession);
function invalidate() {
  menuSequence++;
  storeSequence++;
  searchSequence++;
  loadSequence++;
  closeReviews();
  loadingCampuses.value = menuLoading.value = false;
  storesLoading.value = false;
  searchLoading.value = false;
  matchedLoading.value = false;
}
watch(
  currentSession,
  (token) => {
    if (!token && loadingCampuses.value) {
      menuSequence++;
      storeSequence++;
      searchSequence++;
      storesLoading.value = false;
      searchLoading.value = matchedLoading.value = false;
    } else invalidate();
    stores.value = [];
    matchedStores.value = [];
    products.value = [];
    cart.value = undefined;
    store.value = undefined;
    chosen.value = undefined;
    storeCursor = searchCursor = matchedCursor = null;
    storesMore.value = searchMore.value = matchedMore.value = false;
    if (active && (token || !loadingCampuses.value)) void load();
  },
  { flush: 'sync' },
);
async function load() {
  const sequence = ++loadSequence,
    token = currentSession();
  loadingCampuses.value = true;
  failure.value = undefined;
  try {
    const rows = await api<Campus[]>('/campuses');
    if (!active || sequence !== loadSequence || (token !== currentSession() && currentSession()))
      return;
    loadingCampuses.value = false;
    campuses.value = rows;
    campus.value = String(
      uni.getStorageSync('campus-choice') || campus.value || campuses.value[0]?.id || '',
    );
    if (!campuses.value.some((c) => c.id === campus.value))
      campus.value = campuses.value[0]?.id || '';
    if (!campus.value) {
      stores.value = [];
      products.value = [];
      store.value = cart.value = undefined;
      return;
    }
    await loadStores();
  } catch (e) {
    if (active && sequence === loadSequence) {
      failure.value = 'campuses';
      toast(e);
    }
  } finally {
    if (sequence === loadSequence) loadingCampuses.value = false;
  }
}
async function loadStores(reset = true) {
  if (!reset && (storesLoading.value || !storesMore.value)) return;
  const sequence = ++storeSequence,
    token = currentSession(),
    targetCampus = campus.value;
  storesLoading.value = true;
  if (reset) failure.value = undefined;
  if (loadedCampus !== targetCampus) {
    stores.value = [];
    categories.value = [];
    products.value = [];
    matchedStores.value = [];
    cart.value = undefined;
    campusSearch.value = false;
    store.value = undefined;
    storeCursor = null;
    storesMore.value = false;
    loadedCampus = targetCampus;
  }
  try {
    uni.setStorageSync('campus-choice', campus.value);
    const params =
      'campusId=' +
      encodeURIComponent(targetCampus) +
      '&limit=50' +
      (!reset && storeCursor ? '&cursor=' + encodeURIComponent(storeCursor) : '');
    const result = await api<CursorPage<Store>>('/stores/page?' + params);
    if (
      !active ||
      sequence !== storeSequence ||
      campus.value !== targetCampus ||
      token !== currentSession()
    )
      return;
    let rows = mergeRecords(reset ? [] : stores.value, result.records, (row) => row.id);
    if (reset) {
      const previous = String(uni.getStorageSync('store-choice') || store.value?.id || '');
      let selected = rows.find((s) => s.id === previous);
      if (previous && !selected) {
        try {
          const detail = await api<Store>('/stores/' + previous);
          if (detail.campusId === targetCampus) {
            selected = detail;
            rows = mergeRecords(rows, [detail], (row) => row.id);
          }
        } catch (e) {
          if (!(e instanceof ApiError && e.status === 404)) throw e;
        }
      }
      if (
        !active ||
        sequence !== storeSequence ||
        token !== currentSession() ||
        campus.value !== targetCampus
      )
        return;
      const next = selected || rows[0];
      if (store.value?.id !== next?.id) {
        clearFilters();
        categories.value = [];
        products.value = [];
        cart.value = undefined;
      }
      store.value = next;
    }
    stores.value = rows;
    storeCursor = result.nextCursor;
    storesMore.value = result.hasMore;
    if (reset) await menu();
  } catch (e) {
    if (active && sequence === storeSequence && token === currentSession()) {
      if (reset) failure.value = 'stores';
      toast(e);
    }
  } finally {
    if (active && sequence === storeSequence && token === currentSession())
      storesLoading.value = false;
  }
}
async function menu() {
  searchSequence++;
  failure.value = undefined;
  validation.value = maxPrice.value = '';
  stockOnly.value = false;
  openFilter.value = 0;
  searchLoading.value = false;
  matchedLoading.value = false;
  if (campusSearch.value) {
    products.value = [];
    cart.value = undefined;
  }
  campusSearch.value = false;
  matchedStores.value = [];
  const target = store.value;
  if (!target) {
    products.value = [];
    cart.value = undefined;
    return;
  }
  const sequence = ++menuSequence,
    token = currentSession();
  chosen.value = undefined;
  menuLoading.value = true;
  uni.setStorageSync('store-choice', target.id);
  try {
    const params =
      'query=' +
      encodeURIComponent(query.value) +
      (category.value ? '&categoryId=' + category.value : '');
    const [items, currentCart, groups] = await Promise.all([
      api<Product[]>('/stores/' + target.id + '/products' + '?' + params),
      session.session ? api<Cart>('/stores/' + target.id + '/cart') : Promise.resolve(undefined),
      api<typeof categories.value>('/stores/' + target.id + '/categories'),
    ]);
    if (
      !active ||
      sequence !== menuSequence ||
      store.value?.id !== target.id ||
      token !== currentSession()
    )
      return;
    products.value = items;
    cart.value = currentCart;
    categories.value = groups;
  } catch (e) {
    if (active && sequence === menuSequence && token === currentSession()) {
      failure.value = 'menu';
      toast(e);
    }
  } finally {
    if (sequence === menuSequence) menuLoading.value = false;
  }
}

function campusChanged(e: { detail: { value: unknown } }) {
  invalidate();
  campus.value = campuses.value[Number(e.detail.value)]!.id;
  store.value = undefined;
  clearFilters();
  products.value = [];
  matchedStores.value = [];
  cart.value = undefined;
  loadStores();
}
function storeChanged(e: { detail: { value: unknown } }) {
  store.value = stores.value[Number(e.detail.value)];
  clearFilters();
  categories.value = [];
  products.value = [];
  cart.value = undefined;
  menu();
}
function pick(p: Product) {
  if (!loggedIn()) return;
  if (!store.value?.accepting) {
    toast(new Error('当前店铺不在营业时间'));
    return;
  }
  chosen.value = p;
  flavors.value = {};
  for (const f of p.flavors || []) flavors.value[f.name] = f.values[0] || '';
}
async function add() {
  if (!store.value || !chosen.value || !cart.value || busy.value) return;
  busy.value = true;
  const sequence = menuSequence,
    token = currentSession();
  try {
    const updated = await api<Cart>('/stores/' + store.value.id + '/cart/items', 'POST', {
      cartVersion: cart.value.cartVersion,
      itemType: chosen.value.itemType,
      itemId: chosen.value.id,
      flavors: flavors.value,
      delta: 1,
    });
    if (sequence !== menuSequence || token !== currentSession()) return;
    cart.value = updated;
    chosen.value = undefined;
    uni.showToast({ title: '已加入该店购物车', icon: 'none' });
  } catch (e) {
    if (sequence === menuSequence && token === currentSession()) {
      toast(e);
      await menu();
    }
  } finally {
    busy.value = false;
  }
}
async function favorite(type: string, id: string, storeId = store.value?.id) {
  if (!loggedIn() || !storeId) return;
  try {
    await api('/stores/' + storeId + '/favorites/' + type + '/' + id, 'POST');
    uni.showToast({ title: '已收藏', icon: 'success' });
  } catch (e) {
    toast(e);
  }
}
function searchParams(products = true) {
  return (
    'campusId=' +
    encodeURIComponent(campus.value) +
    '&query=' +
    encodeURIComponent(query.value.trim()) +
    '&limit=50' +
    (openFilter.value ? '&open=' + String(openFilter.value === 1) : '') +
    (products && stockOnly.value ? '&inStock=true' : '') +
    (products && maxPrice.value.trim()
      ? '&maxPriceCents=' + Math.round(Number(maxPrice.value) * 100)
      : '')
  );
}
async function searchCampus() {
  if (maxPrice.value.trim() && !/^\d{1,8}(\.\d{1,2})?$/.test(maxPrice.value.trim())) {
    validation.value = '请输入有效的餐品价格上限，最多两位小数';
    return;
  }
  menuSequence++;
  menuLoading.value = false;
  validation.value = category.value = '';
  failure.value = undefined;
  const sequence = ++searchSequence,
    token = currentSession(),
    scope = searchParams();
  if (!campusSearch.value || scope !== appliedSearch) {
    products.value = [];
    matchedStores.value = [];
    searchCursor = matchedCursor = null;
    searchMore.value = matchedMore.value = false;
  }
  appliedSearch = scope;
  campusSearch.value = true;
  chosen.value = undefined;
  searchLoading.value = matchedLoading.value = true;
  try {
    const [results, shops] = await Promise.all([
      api<CursorPage<Product & { storeName?: string }>>('/search/page?' + scope),
      api<CursorPage<Store>>('/stores/page?' + searchParams(false)),
    ]);
    if (active && sequence === searchSequence && token === currentSession()) {
      products.value = mergeRecords(
        [],
        results.records,
        (row) => row.storeId + ':' + row.itemType + ':' + row.id,
      );
      matchedStores.value = mergeRecords([], shops.records, (row) => row.id);
      searchCursor = results.nextCursor;
      searchMore.value = results.hasMore;
      matchedCursor = shops.nextCursor;
      matchedMore.value = shops.hasMore;
    }
  } catch (e) {
    if (active && sequence === searchSequence && token === currentSession()) {
      failure.value = 'search';
      toast(e);
    }
  } finally {
    if (active && sequence === searchSequence && token === currentSession())
      searchLoading.value = matchedLoading.value = false;
  }
}
async function moreSearch(shops = false) {
  if (!campusSearch.value) return;
  if (searchParams() !== appliedSearch) {
    await searchCampus();
    return;
  }
  const loading = shops ? matchedLoading : searchLoading,
    more = shops ? matchedMore : searchMore;
  const cursor = shops ? matchedCursor : searchCursor;
  if (loading.value || !more.value || !cursor) return;
  const sequence = searchSequence,
    token = currentSession(),
    scope = appliedSearch;
  loading.value = true;
  try {
    const path =
      (shops ? '/stores/page?' + searchParams(false) : '/search/page?' + scope) +
      '&cursor=' +
      encodeURIComponent(cursor);
    if (shops) {
      const page = await api<CursorPage<Store>>(path);
      if (
        !active ||
        sequence !== searchSequence ||
        token !== currentSession() ||
        scope !== searchParams()
      )
        return;
      matchedStores.value = mergeRecords(matchedStores.value, page.records, (row) => row.id);
      matchedCursor = page.nextCursor;
      matchedMore.value = page.hasMore;
    } else {
      const page = await api<CursorPage<Product & { storeName?: string }>>(path);
      if (
        !active ||
        sequence !== searchSequence ||
        token !== currentSession() ||
        scope !== searchParams()
      )
        return;
      products.value = mergeRecords(
        products.value,
        page.records,
        (row) => row.storeId + ':' + row.itemType + ':' + row.id,
      );
      searchCursor = page.nextCursor;
      searchMore.value = page.hasMore;
    }
  } catch (e) {
    if (active && sequence === searchSequence && token === currentSession()) toast(e);
  } finally {
    if (active && sequence === searchSequence && token === currentSession()) loading.value = false;
  }
}
async function searchPick(p: Product) {
  if (campusSearch.value || p.storeId !== store.value?.id) {
    const sequence = searchSequence,
      token = currentSession(),
      targetCampus = campus.value;
    try {
      const selected =
        stores.value.find((s) => s.id === p.storeId) || (await api<Store>('/stores/' + p.storeId));
      if (
        !active ||
        sequence !== searchSequence ||
        token !== currentSession() ||
        selected.campusId !== targetCampus
      )
        return;
      stores.value = mergeRecords(stores.value, [selected], (row) => row.id);
      store.value = selected;
      category.value = '';
      query.value = '';
      await menu();
      if (!active || failure.value || store.value?.id !== selected.id || token !== currentSession())
        return;
      const fresh = products.value.find((item) => item.itemType === p.itemType && item.id === p.id);
      if (!fresh?.remaining) {
        toast(new Error('餐品已下架或售罄，请重新选餐'));
        return;
      }
      pick(fresh);
    } catch (e) {
      if (active && sequence === searchSequence && token === currentSession()) toast(e);
    }
  } else pick(p);
}
function visitStore(s: Store) {
  stores.value = mergeRecords(stores.value, [s], (row) => row.id);
  store.value = s;
  category.value = '';
  query.value = '';
  menu();
}
const nav = (url: string) => uni.navigateTo({ url });
onShow(() => {
  active = true;
  void load();
});
onHide(() => {
  active = false;
  invalidate();
});
</script>
<template>
  <view class="screen menu-screen">
    <view class="row menu-nav">
      <view class="menu-brand">CampusEats</view>
      <!-- #ifdef H5 -->
      <a href="/admin/" class="tap" style="text-decoration: none">商家/配送工作台</a>
      <!-- #endif -->
      <!-- #ifdef H5 -->
      <a
        class="menu-login"
        :href="session.session ? '/app/pages/account/index' : '/app/pages/login/index'"
        >{{ session.session?.name || '登录点餐' }}</a
      >
      <!-- #endif -->
      <!-- #ifndef H5 -->
      <button
        class="menu-login"
        @click="nav(session.session ? '/pages/account/index' : '/pages/login/index')"
      >
        {{ session.session?.name || '登录点餐' }}
      </button>
      <!-- #endif -->
    </view>
    <view class="welcome">
      <view>
        <view class="welcome-title">校园好店，跨店合单</view>
        <view class="welcome-details">一次付款，各店可选配送或自取</view>
      </view>
      <!-- #ifdef H5 -->
      <image class="meal-art" src="/static/campus-meal.svg" mode="aspectFit" />
      <!-- #endif -->
    </view>
    <view v-if="campuses.length" class="card discovery">
      <view class="places">
        <picker
          :range="campuses.map((c) => c.name)"
          :value="campuses.findIndex((c) => c.id === campus)"
          @change="campusChanged"
        >
          <view class="place">
            <text class="muted">校区</text>
            <text class="tap">{{ campusName || '请选择' }} ▾</text>
          </view>
        </picker>
        <picker
          :range="stores.map((s) => s.name)"
          :value="stores.findIndex((s) => s.id === store?.id)"
          :disabled="!stores.length"
          @change="storeChanged"
        >
          <view class="place">
            <text class="muted">店铺</text>
            <text class="tap">{{ store?.name || (storesLoading ? '加载中…' : '暂无店铺') }} ▾</text>
          </view>
        </picker>
      </view>
      <button
        v-if="storesMore"
        class="secondary small-button"
        :loading="storesLoading"
        :disabled="storesLoading"
        @click="loadStores(false)"
        >加载更多店铺</button
      >
      <view class="query-box">
        <input
          v-model="query"
          aria-label="搜索餐品或店铺名称"
          placeholder="搜索餐品或店铺名称"
          confirm-type="search"
          @confirm="confirmQuery"
        />
        <button
          class="scope"
          :class="{ current: !campusSearch }"
          :aria-pressed="!campusSearch"
          :disabled="!store"
          @click="menu"
          >搜本店</button
        >
        <button
          class="scope"
          :class="{ current: campusSearch }"
          :aria-pressed="campusSearch"
          @click="searchCampus"
          >搜本校区</button
        >
      </view>
      <view class="filter-row">
        <picker
          :range="['本店全部分类', ...categories.map((c) => c.name)]"
          :value="Math.max(0, categories.findIndex((c) => c.id === category) + 1)"
          :disabled="!store"
          @change="
            category = categories[Number($event.detail.value) - 1]?.id || '';
            menu();
          "
        >
          <view class="filter-label" :class="{ applied: category }"
            >分类：{{ categories.find((c) => c.id === category)?.name || '本店全部分类' }} ▾</view
          >
        </picker>
        <picker
          :range="['本校区全部店铺', '仅营业中', '仅休息中']"
          :value="openFilter"
          @change="
            openFilter = Number($event.detail.value);
            searchCampus();
          "
        >
          <view class="filter-label" :class="{ applied: openFilter }"
            >校区筛选：{{ ['本校区全部店铺', '仅营业中', '仅休息中'][openFilter] }} ▾</view
          >
        </picker>
      </view>
      <view class="discovery-filters">
        <button
          class="stock-filter"
          :class="{ applied: stockOnly }"
          :aria-pressed="stockOnly"
          @click="
            stockOnly = !stockOnly;
            searchCampus();
          "
          >{{ stockOnly ? '仅有货 ✓' : '仅有货' }}</button
        >
        <input
          class="search-input"
          v-model="maxPrice"
          type="digit"
          maxlength="11"
          aria-label="餐品价格上限（元）"
          placeholder="校区餐品最高价（元）"
          confirm-type="search"
          @confirm="searchCampus"
          @input="validation = ''"
        />
        <button class="link-action" @click="reset">重置</button>
      </view>
      <view v-if="validation" class="invalid" aria-live="polite">{{ validation }}</view>
    </view>
    <view v-if="failure" class="notice row" aria-live="polite">
      <text>{{
        failure === 'search'
          ? '搜索失败'
          : failure === 'menu'
            ? '菜单加载失败'
            : '校区或店铺加载失败'
      }}</text>
      <button class="secondary small-button" @click="retry">重新加载</button>
    </view>
    <view v-else-if="loading" class="loading-menu" aria-live="polite"
      >正在加载{{ campusSearch ? '搜索结果' : '菜单' }}…</view
    >
    <view v-else-if="!campuses.length" class="empty">暂无开放校区</view>
    <template v-else>
      <template v-if="campusSearch">
        <view class="row">
          <view class="section-title">店铺搜索结果</view>
          <button v-if="store" class="link-action" @click="reset">返回本店菜单</button>
        </view>
        <view class="shops">
          <view class="card row" v-for="s in matchedStores" :key="s.id">
            <view>
              <view class="card-name">{{ s.name }}</view>
              <view class="muted"
                >{{ s.accepting ? '营业中' : '休息中' }} · {{ s.hours.join(' / ') }}</view
              >
              <view class="muted">配送 ¥{{ s.deliveryFee }} · 包装 ¥{{ s.packagingFee }}/件</view>
              <view v-if="s.pickupPoint" class="muted">取餐点：{{ s.pickupPoint }}</view>
            </view>
            <button class="link-action" @click="visitStore(s)">进入店铺</button>
          </view>
        </view>
        <view v-if="!matchedStores.length && !matchedLoading" class="muted">没有匹配的店铺。</view>
        <button
          v-if="matchedMore"
          class="secondary small-button"
          :loading="matchedLoading"
          :disabled="matchedLoading"
          @click="moreSearch(true)"
          >加载更多匹配店铺</button
        >
        <view class="section-title">餐品搜索结果</view>
      </template>
      <view v-else-if="store" class="store-summary">
        <view class="row">
          <view class="store-hours">
            <text class="tag" :class="{ gray: !store.accepting }">{{
              store.accepting ? '营业中' : '休息中'
            }}</text>
            <text class="muted">{{ store.hours?.join(' / ') }}</text>
          </view>
          <button class="link-action" @click="favorite('STORE', store.id)">收藏店铺</button>
        </view>
        <view class="muted"
          >每单配送费 ¥{{ store.deliveryFee }} · 每件包装费 ¥{{ store.packagingFee }}</view
        >
        <view class="muted">取餐点：{{ store.pickupPoint || '取餐点未配置' }}</view>
        <view class="row">
          <button class="link-action" @click="nav('/pages/account/index')">领券与我的收藏</button>
          <button class="link-action" :disabled="reviewsLoading" @click="openReviews()"
            >店铺评价</button
          >
        </view>
      </view>
      <view class="meals">
        <MealCard
          v-for="p in products"
          :key="p.storeId + ':' + p.itemType + ':' + p.id"
          :product="p"
          :closed="!campusSearch && !store?.accepting"
          :shop="
            campusSearch ? p.storeName || stores.find((s) => s.id === p.storeId)?.name : undefined
          "
          @choose="searchPick(p)"
          @favorite="favorite(p.itemType, p.id, p.storeId)"
        />
      </view>
      <button
        v-if="campusSearch && searchMore"
        class="secondary small-button"
        :loading="searchLoading"
        :disabled="searchLoading"
        @click="moreSearch()"
        >加载更多餐品</button
      >
      <view v-if="!products.length && !searchLoading" class="empty">
        <view>暂无餐品，请切换店铺或搜索条件。</view>
        <button v-if="campusSearch || category || query" class="link-action" @click="reset"
          >清除筛选</button
        >
      </view>
      <button
        v-if="itemCount && !campusSearch && !chosen && !showReviews"
        class="cart-link"
        @click="goToCart"
      >
        <text>本店已选 {{ itemCount }} 件</text>
        <text>去购物车合并结算 ›</text>
      </button>
    </template>
    <view class="modal" v-if="chosen" @click="!busy && (chosen = undefined)">
      <view class="card" @click.stop>
        <view class="row">
          <view class="section-title">{{ chosen.name }}</view>
          <button class="link-action" :disabled="busy" @click="chosen = undefined">关闭</button>
        </view>
        <view class="row">
          <text class="muted">{{ store?.name }} · 剩余{{ chosen.remaining }}份</text>
          <MealPrice :product="chosen" />
        </view>
        <view v-for="f in chosen.flavors || []" :key="f.name">
          <view class="field-label">{{ f.name }} · 已选{{ flavors[f.name] }}</view>
          <view class="options">
            <button
              v-for="v in f.values"
              :key="v"
              class="option"
              :class="{ selected: flavors[f.name] === v }"
              :aria-pressed="flavors[f.name] === v"
              :disabled="busy"
              @click="flavors[f.name] = v"
              >{{ v }}</button
            >
          </view>
        </view>
        <button class="primary add-meal" :loading="busy" :disabled="busy" @click="add"
          >加入本店购物车</button
        >
      </view>
    </view>
    <view class="modal" v-if="showReviews" @click="closeReviews">
      <view class="card" @click.stop>
        <view class="row">
          <text>店铺评价</text>
          <text class="tap" @click="closeReviews">关闭</text>
        </view>
        <scroll-view scroll-y style="max-height: 60vh">
          <view class="card" v-for="r in reviews" :key="r.id">
            <text>{{ r.rating }} 星</text>
            <view>{{ r.content }}</view>
            <view class="muted" v-if="r.reply">商家回复：{{ r.reply }}</view>
          </view>
          <view v-if="reviewsLoading && !reviews.length" class="empty">正在加载评价…</view>
          <button v-else-if="reviewsFailed" class="secondary" @click="openReviews(!!reviews.length)"
            >重新加载评价</button
          >
          <view v-else-if="!reviews.length" class="empty">暂无评价</view>
          <button
            v-if="reviewsMore && !reviewsFailed"
            class="secondary"
            :loading="reviewsLoading"
            @click="openReviews(true)"
            >加载更早评价</button
          >
        </scroll-view>
      </view>
    </view>
  </view>
</template>

<style scoped>
.screen.menu-screen {
  padding: 0 15px 24px;
  max-width: 1060px;
  font-size: 15px;
}
.menu-nav {
  min-height: 60px;
  gap: 10px;
}
.menu-brand {
  font-size: 21px;
  font-weight: 800;
  letter-spacing: -0.8px;
  margin-right: auto;
}
.menu-nav a,
.menu-login {
  font-size: 13px;
  min-height: 40px;
  display: flex;
  align-items: center;
}
.menu-login {
  color: #16563e;
  border-radius: 10px;
  margin: 0;
  padding: 0 12px;
  background: #dfebe1;
  line-height: 1.5;
  text-decoration: none;
  max-width: 32%;
}
.welcome {
  position: relative;
  overflow: hidden;
  background: #164e3d;
  border-radius: 18px;
  padding: 19px 17px;
  margin-bottom: 12px;
  color: #fffaf0;
}
.welcome-title {
  font-size: 22px;
  font-weight: 750;
  line-height: 1.35;
  letter-spacing: -0.5px;
}
.welcome-details {
  font-size: 13px;
  color: #d7e9d8;
  margin-top: 6px;
}
.meal-art {
  position: absolute;
  height: 94%;
  width: 31%;
  right: 2%;
  top: 3%;
}
.menu-screen .card.discovery {
  padding: 12px 14px;
  margin: 0;
}
.places,
.filter-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.25fr);
  gap: 10px;
}
.place,
.store-hours,
.query-box,
.discovery-filters {
  display: flex;
  align-items: center;
  gap: 8px;
}
.place {
  min-height: 38px;
}
.place .muted {
  flex: none;
}
.place .tap {
  font-weight: 650;
  font-size: 15px;
}
.query-box {
  border-radius: 11px;
  padding: 4px 5px 4px 10px;
  background: #f3f6f2;
  gap: 0;
  margin: 6px 0;
}
.query-box input,
.discovery-filters input {
  min-width: 0;
  flex: 1;
  font-size: 14px;
  min-height: 36px;
}
.query-box input {
  font-size: 13px;
}
.scope,
.link-action,
.stock-filter {
  font-size: 13px;
  margin: 0;
  background: transparent;
  color: #176047;
  line-height: 1.45;
  padding: 9px;
  border-radius: 8px;
  flex: none;
}
.current {
  color: white;
  background: #176047;
}
.filter-label {
  font-size: 13px;
  padding: 10px 0;
  color: #365649;
}
.link-action {
  font-size: 14px;
  padding: 10px 0;
  font-weight: 550;
}
.stock-filter {
  background: #e9f0e9;
}
.search-input {
  padding: 0 8px;
  border: 1px solid #dfe7df;
  border-radius: 8px;
}
.applied {
  color: #145039;
  font-weight: 700;
}
.stock-filter.applied {
  background: #cce8d8;
}
.invalid {
  color: #973727;
  font-size: 14px;
  margin-top: 8px;
}
.store-summary {
  padding: 6px 4px 2px;
}
.shops,
.meals {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 12px;
}
.shops .card {
  margin: 0;
}
.cart-link {
  position: sticky;
  bottom: 10px;
  margin-top: 12px;
  background: #164e3d;
  color: #fff;
  font-size: 15px;
  display: flex;
  justify-content: space-between;
  padding: 14px;
  line-height: 1.5;
  border-radius: 14px;
  z-index: 2;
}
.loading-menu {
  padding: 32px 0;
  text-align: center;
  color: #506457;
}
.menu-screen button::after {
  border: 0;
}
.options .option {
  margin: 0;
  line-height: 1.5;
  background: white;
}
.options .option.selected {
  background: #e4efe6;
}
.add-meal {
  margin-top: 22px;
}
@media (max-width: 382px) {
  .screen.menu-screen {
    padding: 0 10px 22px;
  }
  .menu-brand {
    font-size: 18px;
  }
  .menu-nav {
    gap: 6px;
  }
  .menu-login {
    padding: 0 8px;
  }
  .welcome-title {
    font-size: 19px;
  }
  .welcome-details {
    font-size: 12px;
  }
  .meal-art {
    width: 26%;
  }
  .scope {
    padding: 9px 5px;
  }
  .filter-row {
    grid-template-columns: 44fr 56fr;
    gap: 2px;
  }
  .filter-label {
    font-size: 12px;
    letter-spacing: -0.2px;
  }
  .menu-screen .card.discovery {
    padding: 10px;
  }
}
/* #ifdef H5 */
@media (min-width: 760px) {
  .screen.menu-screen {
    padding: 0 24px 38px;
  }
  .welcome {
    padding: 24px 28px;
  }
  .welcome-title {
    font-size: 28px;
  }
  .welcome-details {
    font-size: 15px;
  }
  .meal-art {
    width: 160px;
    right: 3%;
  }
  .menu-screen .card.discovery {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1.15fr);
    align-items: center;
    gap: 6px 26px;
    padding: 15px 22px;
  }
  .places,
  .filter-row {
    grid-column: 1;
  }
  .query-box {
    grid-column: 2;
    grid-row: 1;
    margin: 0;
  }
  .discovery-filters {
    grid-column: 2;
    grid-row: 2;
  }
  .filter-label,
  .scope,
  .query-box input {
    font-size: 14px;
  }
  .meals,
  .shops {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 16px;
  }
  .store-summary {
    display: grid;
    grid-template-columns: 1fr 1fr;
    align-items: center;
    padding: 8px 6px 14px;
    column-gap: 32px;
  }
  .store-summary > .row:first-child {
    grid-column: 1;
    grid-row: 1;
    justify-content: start;
    gap: 18px;
  }
  .store-summary > .row:last-child {
    grid-column: 2;
    grid-row: 1;
    justify-content: end;
    gap: 24px;
  }
  .store-summary > .muted:nth-child(3) {
    text-align: right;
  }
}
@media (min-width: 760px) and (max-width: 884px) {
  .menu-screen .card.discovery {
    grid-template-columns: 1fr 1fr;
    column-gap: 16px;
    padding: 14px;
  }
  .filter-label {
    font-size: 13px;
    letter-spacing: -0.2px;
  }
}
/* #endif */
</style>
