<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { onShow, onHide, onUnload } from '@dcloudio/uni-app';
import { api, toast, loggedIn, confirm, base, ApiError } from '../../api';
import { useSession } from '../../stores/session';
import FulfillmentProgress from '../order-detail/FulfillmentProgress.vue';
import { readPages } from '../../../../contracts/paging';
import { startPayment, paymentQr, type PaymentView } from '../../payments';
import {
  cents,
  states,
  orderStatus,
  fulfillmentStageLabels,
  type Order,
  type Checkout,
  type CheckoutSummary,
  type Aftersale,
  type HistoryFilters,
  historyQuery,
  validateHistoryFilters,
  aftersaleStates,
} from '../../../../contracts/platform';
const session = useSession(),
  orders = ref<Order[]>([]),
  checkouts = ref<CheckoutSummary[]>([]),
  requests = ref<Aftersale[]>([]),
  chosen = ref<Order>(),
  mode = ref(''),
  reason = ref(''),
  rating = ref(5),
  content = ref(''),
  quantities = ref<Record<string, number>>({}),
  images = ref<string[]>([]),
  busy = ref(false),
  loading = ref(false),
  hasMore = ref(false),
  sessionError = ref(''),
  orderError = ref(false),
  requestError = ref(false);
const tabs = ['全部', '待付款', '进行中', '已完成', '已取消', '售后'];
const filter = ref('全部');
const pending = computed(() =>
  ['全部', '待付款'].includes(filter.value)
    ? checkouts.value.filter((c) => c.state === 'PENDING')
    : [],
);
const visibleOrders = computed(() => {
  switch (filter.value) {
    case '待付款':
      return orders.value.filter((o) => o.status === 1);
    case '进行中':
      return orders.value.filter((o) => [2, 3, 4].includes(o.status));
    case '已完成':
      return orders.value.filter((o) => o.status === 5);
    case '已取消':
      return orders.value.filter((o) => o.status === 6);
    case '售后':
      return [];
    default:
      return orders.value;
  }
});
const requestKinds: Record<string, string> = {
  CANCEL: '取消订单',
  PARTIAL: '部分退款',
  FULL: '整单退款',
};
const orderGroups = computed(() => {
  const groups = new Map<string, { key: string; checkoutId?: string; orders: Order[] }>();
  for (const order of visibleOrders.value) {
    const checkoutId = order.checkoutId || undefined;
    const key = checkoutId ? 'checkout-' + checkoutId : 'order-' + order.id;
    let group = groups.get(key);
    if (!group) {
      group = { key, checkoutId, orders: [] };
      groups.set(key, group);
    }
    group.orders.push(order);
  }
  return [...groups.values()];
});
const paymentMode = ref(''),
  activePayment = ref<PaymentView>(),
  qrImage = ref('');
const paymentStateLabels: Record<string, string> = {
  NEW: '准备支付',
  PENDING: '待支付',
  UNKNOWN: '结果确认中',
  REVIEW: '平台核对中',
  CLOSING: '正在关闭',
  CLOSED: '已关闭',
  SUCCEEDED: '支付已确认',
};
let loadedPages = 1;
const emptyFilters = (): HistoryFilters => ({ state: '', orderNumber: '', begin: '', end: '' });
const requestStateLabels = ['全部状态', ...aftersaleStates.map((state) => states[state] || state)];
const requestFilters = ref(emptyFilters()),
  appliedRequestFilters = ref(emptyFilters());
const requestsLoading = ref(false),
  requestsHaveMore = ref(false);
const orderActionPending = computed(() => busy.value || loading.value || requestsLoading.value);
let requestPages = 1,
  requestSequence = 0;
let sessionVersion = 0,
  loadSequence = 0,
  visible = false;
watch(
  () => session.session?.token,
  () => {
    sessionVersion++;
    loadSequence++;
    orders.value = [];
    sessionError.value = '';
    orderError.value = requestError.value = false;
    filter.value = '全部';
    activePayment.value = undefined;
    qrImage.value = '';
    checkouts.value = [];
    requests.value = [];
    chosen.value = undefined;
    reason.value = '';
    content.value = '';
    quantities.value = {};
    images.value = [];
    loadedPages = 1;
    hasMore.value = false;
    loading.value = false;
    busy.value = false;
    requestSequence++;
    requestPages = 1;
    requestFilters.value = emptyFilters();
    appliedRequestFilters.value = emptyFilters();
    requestsLoading.value = false;
    requestsHaveMore.value = false;
  },
  { flush: 'sync' },
);
let timer: ReturnType<typeof setInterval> | undefined;
async function load(pages = loadedPages, afterAction = false) {
  if (!visible || !loggedIn() || loading.value || (busy.value && !afterAction)) return;
  const owner = sessionVersion,
    sequence = ++loadSequence;
  loading.value = true;
  try {
    const [orderResult, checkoutResult] = await Promise.allSettled([
      readPages(
        (before, limit) =>
          api<Order[]>('/orders?limit=' + limit + (before ? '&beforeId=' + before : '')),
        pages,
        () => visible && owner === sessionVersion && sequence === loadSequence,
      ),
      readPages(
        (before, limit) =>
          api<CheckoutSummary[]>(
            '/checkouts?limit=' + limit + (before ? '&beforeId=' + before : ''),
          ),
        pages,
        () => visible && owner === sessionVersion && sequence === loadSequence,
      ),
      loadRequests(requestPages, afterAction),
    ]);
    if (orderResult.status === 'rejected') throw orderResult.reason;
    if (checkoutResult.status === 'rejected') throw checkoutResult.reason;
    if (owner !== sessionVersion || sequence !== loadSequence) return;
    const orderPages = orderResult.value,
      checkoutPages = checkoutResult.value;
    orderError.value = false;
    orders.value = orderPages.items;
    checkouts.value = checkoutPages.items;
    if (activePayment.value) {
      const current = await api<PaymentView>(
        '/checkouts/' + activePayment.value.checkoutId + '/payment',
      );
      if (owner !== sessionVersion || sequence !== loadSequence) return;
      activePayment.value = current;
      if (current.action.type !== 'qrCode') qrImage.value = '';
    }
    hasMore.value = orderPages.hasMore || checkoutPages.hasMore;
    loadedPages = pages;
    if (chosen.value) chosen.value = orders.value.find((o) => o.id === chosen.value?.id);
  } catch (e) {
    if (visible && !session.session && e instanceof ApiError && e.status === 401) {
      sessionError.value = e.message;
    } else if (visible && owner === sessionVersion && sequence === loadSequence) {
      orderError.value = true;
      toast(e);
    }
  } finally {
    if (owner === sessionVersion && sequence === loadSequence) loading.value = false;
  }
}
async function loadRequests(pages = requestPages, afterAction = false) {
  if (!visible || !session.session || requestsLoading.value || (busy.value && !afterAction)) return;
  const owner = sessionVersion,
    sequence = ++requestSequence;
  const filters = { ...appliedRequestFilters.value };
  requestsLoading.value = true;
  try {
    const result = await readPages(
      (before, limit) => api<Aftersale[]>('/aftersales' + historyQuery(filters, before, limit)),
      pages,
      () => visible && owner === sessionVersion && sequence === requestSequence,
    );
    if (owner !== sessionVersion || sequence !== requestSequence) return;
    requestError.value = false;
    requests.value = result.items;
    requestsHaveMore.value = result.hasMore;
    requestPages = pages;
  } catch (e) {
    if (owner === sessionVersion && sequence === requestSequence) {
      requestError.value = true;
      toast(e);
    }
  } finally {
    if (owner === sessionVersion && sequence === requestSequence) requestsLoading.value = false;
  }
}
async function searchRequests(clear = false) {
  if (busy.value) return;
  try {
    if (clear) requestFilters.value = emptyFilters();
    validateHistoryFilters(requestFilters.value);
    appliedRequestFilters.value = { ...requestFilters.value };
    requestSequence++;
    requestPages = 1;
    requests.value = [];
    requestsHaveMore.value = false;
    requestsLoading.value = false;
    await loadRequests();
  } catch (e) {
    toast(e);
  }
}
const loadMore = () => load(loadedPages + 1);
async function loadPaymentMode() {
  const owner = sessionVersion;
  try {
    const value = await api<{ paymentMode: string }>('/auth/capabilities');
    if (owner !== sessionVersion) return;
    if (!['MOCK', 'WECHAT'].includes(value.paymentMode)) throw new Error('支付配置响应不正确');
    paymentMode.value = value.paymentMode;
  } catch (e) {
    if (owner === sessionVersion) toast(e);
  }
}
function refresh() {
  if (!paymentMode.value) void loadPaymentMode();
  void load(1);
}
function openMessages() {
  if (loggedIn()) uni.navigateTo({ url: '/pages/messages/index' });
}
async function pay(c: CheckoutSummary) {
  if (!visible || busy.value || loading.value || requestsLoading.value || !paymentMode.value)
    return;
  const owner = sessionVersion;
  busy.value = true;
  try {
    if (paymentMode.value === 'WECHAT') {
      const result = await startPayment(c.id, c.version);
      if (owner !== sessionVersion) return;
      activePayment.value = result;
      qrImage.value = result.action.type === 'qrCode' ? await paymentQr(result.action.url!) : '';
      uni.showToast({
        title: result.state === 'SUCCEEDED' ? '支付已确认' : '请等待服务端确认结果',
        icon: 'none',
      });
      await load(loadedPages, true);
      return;
    }
    const result = await api<Checkout>('/checkouts/' + c.id + '/pay', 'POST', {
      version: c.version,
    });
    if (owner !== sessionVersion) return;
    if (result.state !== 'PAID') throw new Error('结算单已过期或取消');
    uni.showToast({ title: '模拟支付成功', icon: 'success' });
    await load(loadedPages, true);
  } catch (e) {
    if (owner === sessionVersion) {
      toast(e);
      await load(loadedPages, true);
    }
  } finally {
    if (owner === sessionVersion) busy.value = false;
  }
}
async function mutateOrder(operation: () => Promise<unknown>) {
  if (!visible || orderActionPending.value) return;
  const owner = sessionVersion;
  busy.value = true;
  try {
    await operation();
    if (owner === sessionVersion) await load(loadedPages, true);
  } catch (e) {
    if (owner === sessionVersion) toast(e);
  } finally {
    if (owner === sessionVersion) busy.value = false;
  }
}
async function cancelCheckout(c: CheckoutSummary) {
  const owner = sessionVersion;
  if (!(await confirm('取消该结算单的全部未支付订单？'))) return;
  if (owner !== sessionVersion) return;
  await mutateOrder(() => api('/checkouts/' + c.id + '/cancel', 'POST', { version: c.version }));
}
function show(o: Order, m: string) {
  chosen.value = o;
  mode.value = m;
  reason.value = '';
  content.value = '';
  quantities.value = {};
  images.value = [];
}
async function submit() {
  if (!visible || !chosen.value || busy.value || loading.value || requestsLoading.value) return;
  const owner = sessionVersion;
  busy.value = true;
  try {
    const o = chosen.value;
    if (mode.value === 'REVIEW')
      await api('/orders/' + o.id + '/review', 'POST', {
        rating: rating.value,
        content: content.value,
      });
    else if (mode.value === 'DIRECT')
      await api('/orders/' + o.id + '/actions/cancel', 'POST', {
        version: o.version,
        reason: reason.value,
      });
    else
      await api('/orders/' + o.id + '/aftersales', 'POST', {
        kind: mode.value,
        reason: reason.value,
        items:
          mode.value === 'PARTIAL'
            ? Object.entries(quantities.value)
                .filter(([, n]) => n > 0)
                .map(([detailId, quantity]) => ({ detailId, quantity: Number(quantity) }))
            : null,
        evidenceIds: images.value,
      });
    if (owner !== sessionVersion) return;
    chosen.value = undefined;
    await load(loadedPages, true);
    if (owner === sessionVersion) uni.showToast({ title: '已提交', icon: 'success' });
  } catch (e) {
    if (owner === sessionVersion) {
      if (e instanceof ApiError && e.code === 'REVIEW_EXISTS') {
        chosen.value = undefined;
        await load(loadedPages, true);
      }
      toast(e);
    }
  } finally {
    if (owner === sessionVersion) busy.value = false;
  }
}
async function upload() {
  if (
    !visible ||
    !chosen.value ||
    images.value.length >= 3 ||
    busy.value ||
    loading.value ||
    requestsLoading.value
  )
    return;
  busy.value = true;
  const owner = sessionVersion,
    orderId = chosen.value.id,
    token = session.session?.token;
  try {
    const result = await new Promise<UniApp.ChooseImageSuccessCallbackResult>((resolve, reject) =>
      uni.chooseImage({ count: 3 - images.value.length, success: resolve, fail: reject }),
    );
    for (const filePath of result.tempFilePaths) {
      if (owner !== sessionVersion || chosen.value?.id !== orderId) return;
      const data = await new Promise<{ id: string }>((resolve, reject) =>
        uni.uploadFile({
          url: base() + '/api/v1/user/orders/' + orderId + '/evidence',
          filePath,
          name: 'file',
          header: { Authorization: 'Bearer ' + token },
          success: (r) => {
            try {
              const value = JSON.parse(r.data);
              if (r.statusCode >= 300) reject(new Error(value.message));
              else resolve(value.data);
            } catch (e) {
              reject(e);
            }
          },
          fail: reject,
        }),
      );
      if (owner !== sessionVersion || chosen.value?.id !== orderId) return;
      images.value.push(data.id);
    }
  } catch (e) {
    if (owner === sessionVersion) toast(e);
  } finally {
    if (owner === sessionVersion) busy.value = false;
  }
}
function canAppeal(a: Aftersale) {
  if (a.appealed) return false;
  if (a.kind === 'CANCEL' && a.orderStatus !== 3) return false;
  if (a.state === 'REJECTED') return true;
  if (a.state !== 'PENDING') return false;
  // Local server timestamps use Shanghai time; preserve explicit ISO offsets.
  const createdAt = /(?:Z|[+-]\d{2}:?\d{2})$/i.test(a.createdAt)
    ? a.createdAt
    : a.createdAt + '+08:00';
  return Date.now() - Date.parse(createdAt) >= 48 * 60 * 60 * 1000;
}
async function appeal(a: Aftersale) {
  if (!canAppeal(a)) return;
  await mutateOrder(() => api('/aftersales/' + a.id + '/appeal', 'POST', { version: a.version }));
}
async function withdraw(a: Aftersale) {
  await mutateOrder(() => api('/aftersales/' + a.id + '/withdraw', 'POST', { version: a.version }));
}
function quantityChanged(id: string, event: { detail: unknown }) {
  const d = event.detail;
  quantities.value[id] = Number(d && typeof d === 'object' && 'value' in d ? d.value : d) || 0;
}
async function reorder(o: Order) {
  if (!visible || busy.value || loading.value || requestsLoading.value) return;
  busy.value = true;
  const owner = sessionVersion;
  try {
    const cart = await api<{ cartVersion: string }>('/stores/' + o.storeId + '/cart');
    if (owner !== sessionVersion) return;
    const result = await api<{ skipped: string[] }>('/orders/' + o.id + '/reorder', 'POST', {
      version: cart.cartVersion,
    });
    if (owner !== sessionVersion) return;
    if (result.skipped.length)
      uni.showModal({
        title: '部分餐品需重新选择',
        content: result.skipped.join('；'),
        showCancel: false,
      });
    else uni.showToast({ title: '已加入原店购物车', icon: 'none' });
  } catch (e) {
    if (owner === sessionVersion) toast(e);
  } finally {
    if (owner === sessionVersion) busy.value = false;
  }
}
async function remind(o: Order) {
  if (!visible || busy.value || loading.value || requestsLoading.value) return;
  busy.value = true;
  const owner = sessionVersion;
  try {
    await api('/orders/' + o.id + '/reminder', 'POST');
    if (owner === sessionVersion) uni.showToast({ title: '已通知店铺', icon: 'success' });
  } catch (e) {
    if (owner === sessionVersion) toast(e);
  } finally {
    if (owner === sessionVersion) busy.value = false;
  }
}
function stop() {
  visible = false;
  sessionVersion++;
  loadSequence++;
  requestSequence++;
  loading.value = false;
  requestsLoading.value = false;
  busy.value = false;
  if (timer) clearInterval(timer);
  timer = undefined;
}
onShow(() => {
  stop();
  visible = true;
  filter.value = '全部';
  paymentMode.value = '';
  void loadPaymentMode();
  void load();
  timer = setInterval(() => void load(), 15000);
});
onHide(stop);
onUnload(stop);
</script>
<template>
  <view class="screen">
    <view class="row">
      <view class="title">我的订单</view>
      <view class="order-header-actions">
        <button class="secondary small-button" @click="openMessages">站内消息</button>
        <text class="tap" @click="refresh">重新加载</text>
      </view>
    </view>
    <view class="subtitle"
      >合单支付，店铺分别履约。{{
        paymentMode === 'MOCK' ? '支付和退款均为模拟。' : '付款结果以服务端确认状态为准。'
      }}</view
    >
    <view class="order-tabs" aria-label="订单状态">
      <button
        v-for="tab in tabs"
        :key="tab"
        class="order-tab"
        :class="{ selected: filter === tab }"
        :aria-pressed="filter === tab"
        @click="filter = tab"
        >{{ tab }}</button
      >
    </view>
    <view v-if="sessionError" class="notice">{{ sessionError }}</view>
    <template v-if="session.session && filter !== '售后'">
      <view v-if="hasMore" class="muted history-scope">
        仅筛选已加载的 {{ orders.length }} 笔店铺订单。可在列表末尾加载更早记录。
      </view>
      <view v-if="orderError" class="notice">订单更新失败，请重新加载后核对最新状态。</view>
      <view v-if="activePayment" class="card" aria-live="polite">
        <view>支付状态：{{ paymentStateLabels[activePayment.state] || activePayment.state }}</view>
        <view
          v-if="
            activePayment.closeRequested && !['SUCCEEDED', 'CLOSED'].includes(activePayment.state)
          "
          >取消处理中，确认渠道未付款后释放库存和优惠。</view
        >
        <image v-if="qrImage" :src="qrImage" style="width: 280px; height: 280px" mode="aspectFit" />
        <view v-if="qrImage">请使用微信扫码付款，付款后点击重新加载确认。</view>
      </view>
      <view v-if="pending.length && !paymentMode && !loading" class="notice">
        支付方式尚未就绪，可点击上方「重新加载」。
      </view>
      <view v-for="c in pending" :key="c.id" class="card payment-card">
        <view class="row">
          <text>{{ c.paymentCloseRequested ? '取消处理中' : '待支付结算单' }} {{ c.id }}</text>
          <text class="price">¥{{ cents(c.totalCents) }}</text>
        </view>
        <view v-if="c.paymentState" class="muted">
          {{ paymentStateLabels[c.paymentState] || c.paymentState }}
        </view>
        <view class="row" style="margin-top: 20rpx">
          <button
            class="secondary small-button"
            :disabled="busy || !!c.paymentCloseRequested"
            @click="cancelCheckout(c)"
            >取消整批</button
          >
          <button
            class="primary small-button"
            :disabled="busy || !paymentMode || !!c.paymentCloseRequested"
            @click="pay(c)"
          >
            {{ paymentMode === 'MOCK' ? '整批模拟支付' : '整批付款' }}
          </button>
        </view>
      </view>
      <view
        v-for="group in orderGroups"
        :key="group.key"
        :class="{ 'order-group': group.checkoutId }"
      >
        <view v-if="group.checkoutId" class="section-title">合并订单 · {{ group.checkoutId }}</view>
        <view v-for="o in group.orders" :key="o.id" class="card order-store">
          <view class="row">
            <text>{{ o.campusName }} · {{ o.storeName }}</text>
            <text class="tag">{{
              (o.stage && fulfillmentStageLabels[o.stage]) || orderStatus[o.status]
            }}</text>
          </view>
          <view class="order-meta">
            <text class="muted"
              >{{ o.number }} · {{ o.fulfillment === 'PICKUP' ? '自取' : '配送' }}</text
            >
            <navigator :url="'/pages/order-detail/index?id=' + o.id" class="tap"
              >查看详情</navigator
            >
          </view>
          <FulfillmentProgress :order="o" />
          <view v-for="d in o.details" :key="d.id" style="margin-top: 14rpx"
            >{{ d.name }} × {{ d.number }}</view
          >
          <view class="row" style="margin-top: 20rpx">
            <text v-if="o.status === 1">应付 ¥{{ o.amount }}</text>
            <text v-else-if="o.status === 6">订单金额 ¥{{ o.amount }}</text>
            <text v-else>实付 ¥{{ cents(o.paidCents) }}</text>
            <text v-if="Number(o.refundedCents)">已退 ¥{{ cents(o.refundedCents) }}</text>
          </view>
          <view class="notice" v-if="o.stageOverdue && o.stage && fulfillmentStageLabels[o.stage]">
            {{
              o.stage === 'SELF_PICKUP'
                ? '已超过取餐时限，可先向店铺确认'
                : fulfillmentStageLabels[o.stage] + ' · 已超时'
            }}
            <navigator v-if="o.stage === 'SELF_PICKUP'" url="/pages/privacy/index" class="tap"
              >运营方联系方式</navigator
            >
          </view>
          <view class="row" style="margin-top: 24rpx; flex-wrap: wrap; gap: 12rpx">
            <button
              v-if="[2, 3, 4].includes(o.status)"
              class="secondary small-button"
              @click="remind(o)"
              >催单</button
            >
            <button
              v-if="[5, 6].includes(o.status)"
              class="secondary small-button"
              @click="reorder(o)"
              >再来一单</button
            >
            <button v-if="o.status === 2" class="secondary small-button" @click="show(o, 'DIRECT')">
              取消订单</button
            >
            <button v-if="o.status === 3" class="secondary small-button" @click="show(o, 'CANCEL')">
              申请取消</button
            >
            <template v-if="o.status === 5">
              <button class="secondary small-button" @click="show(o, 'PARTIAL')">部分退款</button>
              <button class="secondary small-button" @click="show(o, 'FULL')">整单退款</button>
              <text v-if="o.reviewed" class="muted">已评价</text>
              <button v-else class="secondary small-button" @click="show(o, 'REVIEW')">
                评价订单
              </button>
            </template>
          </view>
          <view class="muted" v-for="r in o.refunds" :key="r.id"
            >退款 ¥{{ cents(r.amountCents) }} · {{ states[r.state] || r.state }}</view
          >
        </view>
      </view>
      <view v-if="loading && !orders.length" class="empty">正在读取订单…</view>
      <view v-else-if="!orderError && !visibleOrders.length && !pending.length" class="empty">
        <view v-if="filter === '全部'">还没有订单，先去看看校园好店吧。</view>
        <view v-else>{{ hasMore ? '已加载的订单中' : '当前' }}没有符合条件的订单。</view>
        <navigator
          v-if="filter === '全部'"
          open-type="switchTab"
          url="/pages/menu/index"
          class="tap"
          >去点餐</navigator
        >
      </view>
      <button v-if="hasMore" class="secondary" :disabled="loading" @click="loadMore"
        >加载更早订单与结算单</button
      >
    </template>
    <template v-if="session.session && (filter === '全部' || filter === '售后')">
      <view class="section-title">售后进度</view>
      <view class="card" aria-label="售后记录筛选">
        <picker
          :range="requestStateLabels"
          :value="aftersaleStates.indexOf(requestFilters.state) + 1"
          @change="requestFilters.state = aftersaleStates[Number($event.detail.value) - 1] || ''"
        >
          <view class="field-label"
            >售后状态：{{ states[requestFilters.state] || '全部状态' }} ▾</view
          >
        </picker>
        <input v-model="requestFilters.orderNumber" placeholder="筛选完整订单号" maxlength="64" />
        <view class="row">
          <picker
            mode="date"
            :value="requestFilters.begin"
            @change="requestFilters.begin = $event.detail.value"
          >
            <view class="tap">开始日期：{{ requestFilters.begin || '未选择' }}</view>
          </picker>
          <picker
            mode="date"
            :value="requestFilters.end"
            @change="requestFilters.end = $event.detail.value"
          >
            <view class="tap">结束日期：{{ requestFilters.end || '未选择' }}</view>
          </picker>
        </view>
        <view class="muted">上海日期包含首尾，最多366天；刷新保留已加载历史。</view>
        <view class="row">
          <button class="primary small-button" :disabled="requestsLoading" @click="searchRequests()"
            >筛选售后</button
          >
          <button
            class="secondary small-button"
            :disabled="requestsLoading"
            @click="searchRequests(true)"
            >清空售后筛选</button
          >
        </view>
      </view>
      <view class="card" v-for="a in requests" :key="a.id">
        <view class="row">
          <text>申请 {{ a.id }}</text>
          <text>{{ states[a.state] || a.state }}</text>
        </view>
        <view>{{ a.reason }} · ¥{{ cents(a.amountCents) }}</view>
        <view class="muted">{{ requestKinds[a.kind] || a.kind }} · 订单 ID {{ a.orderId }}</view>
        <view class="muted" v-if="a.decision">处理说明：{{ a.decision }}</view>
        <view class="row" style="margin-top: 20rpx">
          <button
            v-if="a.state === 'PENDING'"
            class="secondary small-button"
            :disabled="orderActionPending"
            @click="withdraw(a)"
          >
            撤销申请</button
          >
          <button
            v-if="canAppeal(a)"
            class="secondary small-button"
            :disabled="orderActionPending"
            @click="appeal(a)"
          >
            申请平台介入
          </button>
        </view>
        <view
          v-if="a.kind === 'CANCEL' && a.orderStatus !== 3 && a.state === 'REJECTED' && !a.appealed"
          class="muted"
          >订单已不在备餐阶段，无法介入取消；已完成订单可在7天内申请退款。</view
        >
        <view v-else-if="a.state === 'PENDING' && !a.appealed && !canAppeal(a)" class="muted"
          >商家拒绝或超过48小时未处理时可申请平台介入</view
        >
      </view>
      <view v-if="requestError" class="notice">售后进度更新失败，请重新加载后查看。</view>
      <view v-else-if="requestsLoading && !requests.length" class="muted">正在读取售后进度…</view>
      <button
        v-if="requestsHaveMore"
        class="secondary"
        :disabled="requestsLoading"
        @click="loadRequests(requestPages + 1)"
        >加载更早售后</button
      >
      <view v-else-if="!requestsLoading && !requestError" class="muted">
        {{ requests.length ? '已展示全部匹配售后' : '暂无符合条件的售后申请' }}
      </view>
    </template>
    <view class="modal" v-if="chosen" @click="chosen = undefined">
      <view class="card" @click.stop>
        <scroll-view scroll-y style="max-height: 75vh">
          <view class="row">
            <text class="section-title">{{
              mode === 'REVIEW' ? '评价订单' : mode === 'DIRECT' ? '取消订单' : '售后申请'
            }}</text>
            <text class="tap" @click="chosen = undefined">关闭</text>
          </view>
          <template v-if="mode === 'REVIEW'">
            <picker
              :range="[1, 2, 3, 4, 5]"
              :value="rating - 1"
              @change="rating = Number($event.detail.value) + 1"
            >
              <view class="field-label">评分：{{ rating }} 星 ▾</view>
            </picker>
            <textarea v-model="content" placeholder="分享这次用餐感受" maxlength="1000" />
          </template>
          <template v-else>
            <view v-if="mode === 'DIRECT'" class="notice"
              >店铺尚未接单，请确认是否取消此订单。</view
            >
            <view v-else-if="mode === 'CANCEL'" class="notice"
              >店铺已接单，提交后请等待店铺处理取消申请。</view
            >
            <view v-else class="notice"
              >完成后7天内可售后，按原实付退款；部分退款不退配送及包装费。</view
            >
            <view v-if="mode === 'PARTIAL'">
              <view class="row" v-for="d in chosen.details" :key="d.id">
                <view
                  >{{ d.name
                  }}<view class="muted"
                    >剩余可退 {{ d.number - d.refundedQuantity - d.reservedQuantity }} 份</view
                  >
                </view>
                <input
                  type="number"
                  :value="quantities[d.id] || 0"
                  @input="quantityChanged(d.id, $event)"
                  style="width: 100rpx; border: 1px solid #ddd; padding: 12rpx"
                />
              </view>
            </view>
            <textarea v-model="reason" placeholder="请说明原因" maxlength="200" />
            <button v-if="mode !== 'DIRECT'" class="secondary" @click="upload">
              添加举证图片（{{ images.length }} / 3）
            </button>
          </template>
          <button
            class="primary"
            :disabled="busy || (mode === 'REVIEW' ? !content.trim() : !reason.trim())"
            :loading="busy"
            @click="submit"
          >
            确认提交
          </button>
        </scroll-view>
      </view>
    </view>
  </view>
</template>

<style scoped>
.order-tabs {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  margin: 22rpx 0;
  padding: 6rpx;
  background: #e5eee7;
  border-radius: 20rpx;
}
.order-tab {
  padding: 0;
  margin: 0;
  background: transparent;
  color: #365849;
  border-radius: 14rpx;
  line-height: 72rpx;
  font-size: 25rpx;
}
.order-tab::after {
  border: 0;
}
.order-tab.selected {
  background: #175641;
  color: white;
  font-weight: 650;
}
.history-scope {
  margin: 18rpx 0;
}
.payment-card {
  border: 1px solid #b6cfbf;
}
.order-store {
  overflow-wrap: anywhere;
}
.order-store .tag {
  flex-shrink: 0;
}
.order-meta {
  display: flex;
  justify-content: space-between;
  gap: 12rpx;
  flex-wrap: wrap;
  margin-top: 10rpx;
}

.order-header-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 16rpx;
}
.order-group {
  border-left: 4rpx solid #c9d9ce;
  padding-left: 16rpx;
  margin: 24rpx 0;
}
</style>
