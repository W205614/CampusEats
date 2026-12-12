<script setup lang="ts">
import { computed } from 'vue';
import { cents, type Quote } from '../../../../contracts/platform';

const props = defineProps<{ quote: Quote; previous?: Quote }>();
const fields = [
  ['subtotalCents', '商品小计'],
  ['shopDiscountCents', '店铺优惠'],
  ['platformDiscountCents', '平台优惠'],
  ['deliveryCents', '配送费'],
  ['packagingCents', '包装费'],
] as const;
function differenceLabel(before: string, after: string) {
  const difference = Number(after) - Number(before);
  if (difference === 0) return '金额不变';
  return (difference > 0 ? '多付 ¥' : '少付 ¥') + cents(Math.abs(difference));
}
const changes = computed(() => {
  const before = props.previous,
    after = props.quote;
  if (!before || before.quoteHash === after.quoteHash) return;
  const remaining = new Map(before.stores.map((part) => [part.storeId, part]));
  const stores = after.stores.flatMap((part) => {
    const old = remaining.get(part.storeId);
    remaining.delete(part.storeId);
    const details = old
      ? fields
          .filter(([key]) => part[key] !== old[key])
          .map(([key, name]) => name + ' ¥' + cents(old[key]) + ' → ¥' + cents(part[key]))
      : [];
    if (old && !details.length && old.totalCents === part.totalCents) return [];
    return [
      {
        id: part.storeId,
        name: part.storeName,
        campusName: part.campusName,
        before: old?.totalCents ?? '0',
        after: part.totalCents,
        status: old ? '' : '本次加入',
        details,
      },
    ];
  });
  for (const part of remaining.values()) {
    stores.push({
      id: part.storeId,
      name: part.storeName,
      campusName: part.campusName,
      before: part.totalCents,
      after: '0',
      status: '本次不结算',
      details: [],
    });
  }
  return { before: before.totalCents, after: after.totalCents, stores };
});
</script>

<template>
  <view class="card bill">
    <view class="bill-title">报价明细</view>
    <view v-if="changes" class="notice quote-changes" aria-live="polite">
      <view class="strong">报价已更新，请核对后提交</view>
      <view v-for="store in changes.stores" :key="store.id" class="quote-store-change">
        <view>
          <text class="strong">{{ store.name }}</text>
          <text> · {{ store.campusName }}</text>
          <text v-if="store.status"> · {{ store.status }}</text>
        </view>
        <view v-for="detail in store.details" :key="detail">{{ detail }}</view>
        <view class="quote-difference">
          <text>¥{{ cents(store.before) }} → ¥{{ cents(store.after) }}</text>
          <text class="strong">{{ differenceLabel(store.before, store.after) }}</text>
        </view>
      </view>
      <view class="quote-difference">
        <text>原合计 ¥{{ cents(changes.before) }}，现合计 ¥{{ cents(changes.after) }}</text>
        <text class="strong">合计{{ differenceLabel(changes.before, changes.after) }}</text>
      </view>
    </view>
    <view v-for="p in quote.stores" :key="p.storeId" class="part">
      <view class="row">
        <text class="strong">{{ p.storeName }}</text>
        <text class="tag fulfillment">{{
          p.fulfillment === 'PICKUP' ? '到店自取' : '校区配送'
        }}</text>
      </view>
      <view class="muted">{{ p.campusName }}</view>
      <view v-if="p.fulfillment === 'PICKUP'" class="muted"
        >取餐点：{{ p.pickupPoint || '取餐点未配置' }}</view
      >
      <view class="row charge">
        <text>商品小计</text><text>¥{{ cents(p.subtotalCents) }}</text>
      </view>
      <view class="row charge">
        <text>配送费</text><text>¥{{ cents(p.deliveryCents) }}</text>
      </view>
      <view class="row charge">
        <text>包装费</text><text>¥{{ cents(p.packagingCents) }}</text>
      </view>
      <view v-if="Number(p.shopDiscountCents)" class="row charge discount">
        <text>店铺优惠</text><text>−¥{{ cents(p.shopDiscountCents) }}</text>
      </view>
      <view v-if="Number(p.platformDiscountCents)" class="row charge discount">
        <text>平台优惠</text><text>−¥{{ cents(p.platformDiscountCents) }}</text>
      </view>
      <view class="store-due strong">本店应付 ¥{{ cents(p.totalCents) }}</view>
    </view>
    <view class="row total">
      <text>合计</text>
      <text class="price">¥{{ cents(quote.totalCents) }}</text>
    </view>
  </view>
</template>

<style scoped>
.bill {
  margin-top: 24rpx;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
.bill-title,
.total {
  font-size: 32rpx;
  font-weight: 700;
}
.quote-changes {
  margin: 20rpx 0 0;
  background: #fff5e0;
  color: #775019;
}
.quote-store-change {
  border-bottom: 1px solid #ead9b8;
  padding: 14rpx 0;
  margin-bottom: 12rpx;
}
.strong {
  font-weight: 650;
}
.quote-difference {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 4rpx 16rpx;
}
.part {
  padding: 24rpx 0;
  border-bottom: 1px solid #e2ebe4;
}
.fulfillment {
  flex-shrink: 0;
}
.charge {
  font-size: 25rpx;
  color: #506159;
  margin-top: 12rpx;
}
.discount {
  color: #166145;
}
.store-due {
  text-align: right;
  margin-top: 16rpx;
}
.total {
  margin-top: 22rpx;
}
.total .price {
  font-size: 40rpx;
}
/* #ifdef H5 */
.bill {
  margin-top: 16px;
}
.bill-title,
.total {
  font-size: 18px;
}
.part {
  padding: 16px 0;
}
.charge {
  font-size: 14px;
  margin-top: 7px;
}
.bill .total .price {
  font-size: 23px;
}
/* #endif */
</style>
