<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { onLoad, onShow } from '@dcloudio/uni-app';
import FulfillmentProgress from './FulfillmentProgress.vue';
import { api, loggedIn } from '../../api';
import { useSession } from '../../stores/session';
import {
  cents,
  fulfillmentStageLabels,
  orderStatus,
  states,
  type Order,
} from '../../../../contracts/platform';

const session = useSession();
const order = ref<Order>();
const target = ref('');
const refundId = ref('');
const loading = ref(false);
const error = ref('');
let id = '';
let sequence = 0;
const refunds = computed(() => order.value?.refunds ?? []);
const displayedRefunds = computed(() =>
  refundId.value ? refunds.value.filter((r) => r.id === refundId.value) : refunds.value,
);

async function load() {
  if (!/^[1-9][0-9]*$/.test(id)) {
    error.value = '订单链接无效';
    return;
  }
  if (!loggedIn()) {
    error.value = '请登录后查看订单';
    return;
  }
  const request = ++sequence;
  loading.value = true;
  error.value = '';
  try {
    const result = await api<Order>('/orders/' + id);
    if (request === sequence) order.value = result;
  } catch (failure) {
    if (request === sequence)
      error.value = failure instanceof Error ? failure.message : '订单读取失败';
  } finally {
    if (request === sequence) loading.value = false;
  }
}
watch(
  () => session.session?.token,
  (token) => {
    sequence++;
    order.value = undefined;
    loading.value = false;
    if (token && id) void load();
    else error.value = '请登录后查看订单';
  },
  { flush: 'sync' },
);
onLoad((query) => {
  id = query?.id || '';
  target.value = query?.target || '';
  refundId.value = query?.refundId || '';
});
onShow(() => {
  void load();
});
</script>

<template>
  <view class="screen">
    <view v-if="loading" class="muted">正在加载订单</view>
    <view v-else-if="error" class="card">
      <view>{{ error }}</view>
      <button class="secondary" @click="load">重新加载</button>
    </view>
    <template v-else-if="order">
      <view class="row">
        <view class="title">订单详情</view>
        <button class="secondary small-button" @click="load">刷新订单</button>
      </view>
      <view class="card">
        <view class="card-name">{{ order.campusName }} · {{ order.storeName }}</view>
        <view class="muted"
          >{{ order.number }} · {{ order.fulfillment === 'PICKUP' ? '自取' : '配送' }}</view
        >
        <view class="tag">{{
          (order.stage && fulfillmentStageLabels[order.stage]) || orderStatus[order.status]
        }}</view>
        <template v-if="target !== 'refund'">
          <FulfillmentProgress :order="order" />
          <view v-if="order.stageOverdue" class="notice"
            >当前环节已超时，建议联系店铺确认进度。</view
          >
          <view v-if="order.status === 1" class="notice">
            付款按结算单统一处理。
            <navigator class="tap" open-type="switchTab" url="/pages/orders/index"
              >查看待付款订单</navigator
            >
          </view>
        </template>
      </view>
      <view v-if="target === 'refund' || displayedRefunds.length" class="card">
        <view class="section-title">{{ refundId ? '本次退款' : '退款记录' }}</view>
        <view v-for="refund in displayedRefunds" :key="refund.id" class="refund">
          <view
            >退款 ¥{{ cents(refund.amountCents) }} ·
            {{ states[refund.state] || refund.state }}</view
          >
          <view v-for="(item, index) in refund.items" :key="index" class="muted"
            >{{ item.name }} × {{ item.quantity }}</view
          >
        </view>
        <view v-if="!displayedRefunds.length" class="muted">
          {{ refundId ? '暂未找到这笔退款，请刷新订单确认。' : '暂无退款记录' }}
        </view>
      </view>
      <view v-if="target !== 'refund'" class="card">
        <view class="section-title">餐品</view>
        <view v-for="item in order.details" :key="item.id" class="line">
          <view>{{ item.name }} × {{ item.number }}</view>
          <view v-if="item.refundedQuantity" class="muted"
            >已退 {{ item.refundedQuantity }} 份</view
          >
          <view v-if="item.reservedQuantity" class="muted"
            >售后处理中 {{ item.reservedQuantity }} 份</view
          >
        </view>
        <view class="row amount">
          <text>订单金额</text>
          <text class="price">¥{{ order.amount }}</text>
        </view>
        <view v-if="Number(order.refundedCents)" class="row">
          <text>累计已退</text>
          <text>¥{{ cents(order.refundedCents) }}</text>
        </view>
      </view>
    </template>
  </view>
</template>

<style scoped>
.card {
  overflow-wrap: anywhere;
}
.card .section-title {
  margin-top: 0;
}
.amount,
.tag {
  margin-top: 20rpx;
}
.refund + .refund {
  margin-top: 24rpx;
}
</style>
