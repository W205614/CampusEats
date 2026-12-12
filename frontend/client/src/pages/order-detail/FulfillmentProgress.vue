<script setup lang="ts">
import { computed } from 'vue';
import type { Order } from '../../../../contracts/platform';

const props = defineProps<{ order: Order }>();
const pickup = computed(() => props.order.fulfillment === 'PICKUP');
const ready = computed(() => pickup.value && props.order.status === 3 && !!props.order.pickupCode);
const steps = computed(() => ['付款', '接单', '备餐', pickup.value ? '到店取餐' : '送餐', '完成']);
const current = computed(() => {
  const order = props.order;
  if (order.status === 3 && (ready.value || order.stage === 'SELF_PICKUP')) return 3;
  return order.status - 1;
});
</script>

<template>
  <view v-if="order.status !== 6" class="fulfillment">
    <view v-if="order.status < 5" class="progress">
      <view
        v-for="(step, index) in steps"
        :key="step"
        class="milestone"
        :class="{ reached: index <= current, current: index === current }"
        >{{ step }}</view
      >
    </view>
    <view v-if="pickup" :class="ready ? 'pickup-pass' : 'muted'">
      <view v-if="ready" class="pass-label">取餐码</view>
      <view v-if="ready" class="pickup-code">{{ order.pickupCode }}</view>
      <view>取餐点：{{ order.pickupPoint || '取餐点未配置' }}</view>
      <view v-if="ready" class="pass-hint">到店后向员工出示，核销后完成订单。</view>
    </view>
  </view>
</template>

<style scoped>
.fulfillment {
  margin-top: 16rpx;
}
.progress {
  display: flex;
  gap: 6rpx;
  margin: 20rpx 0;
}
.milestone {
  flex: 1;
  border-top: 6rpx solid #e5ece7;
  color: #627168;
  padding-top: 10rpx;
  font-size: 22rpx;
  text-align: center;
}
.reached {
  border-color: #83b098;
  color: #235740;
}
.current {
  border-color: #176346;
  font-weight: 700;
}
.pickup-pass {
  padding: 24rpx;
  background: #154c3e;
  color: #fff;
  border-radius: 20rpx;
  text-align: center;
  overflow-wrap: anywhere;
}
.pass-label,
.pass-hint {
  font-size: 24rpx;
  color: #d1e8db;
}
.pass-hint {
  margin-top: 8rpx;
}
.pickup-code {
  font-size: 56rpx;
  font-weight: 750;
  line-height: 1.45;
  letter-spacing: 5rpx;
  font-variant-numeric: tabular-nums;
}
</style>
