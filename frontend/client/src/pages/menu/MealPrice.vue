<script setup lang="ts">
import { computed } from 'vue';
import { cents, type Product } from '../../../../contracts/platform';

const props = defineProps<{ product: Product }>();
const discounted = computed(() => {
  const { promotion, price } = props.product;
  return promotion && Number(promotion.priceCents) < Math.round(Number(price) * 100);
});
</script>
<template>
  <view class="meal-price">
    <text class="price"
      >¥{{
        discounted && product.promotion ? cents(product.promotion.priceCents) : product.price
      }}</text
    >
    <text v-if="discounted" class="muted previous">¥{{ product.price }}</text>
  </view>
</template>
<style scoped>
.meal-price {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 6px;
}
.previous {
  text-decoration: line-through;
}
</style>
