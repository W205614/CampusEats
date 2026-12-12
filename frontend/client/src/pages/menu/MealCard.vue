<script setup lang="ts">
import { ref, watch } from 'vue';
import { image } from '../../api';
import { type Product } from '../../../../contracts/platform';
import MealPrice from './MealPrice.vue';

const props = defineProps<{ product: Product; shop?: string; closed: boolean }>();
defineEmits<{ choose: []; favorite: [] }>();
const broken = ref(false);
watch(
  () => props.product.image,
  () => (broken.value = false),
);
</script>

<template>
  <view class="card menu-product">
    <image
      v-if="product.image && !broken"
      class="picture"
      :src="image(product.image)"
      mode="aspectFill"
      @error="broken = true"
    />
    <view v-else class="picture no-picture">{{
      product.itemType === 'SETMEAL' ? '套餐' : '单品'
    }}</view>
    <view class="details">
      <view v-if="shop" class="muted">{{ shop }}</view>
      <view class="card-name">{{ product.name }}</view>
      <view v-if="product.description" class="muted description">{{ product.description }}</view>
      <view class="row stock">
        <text class="muted">{{
          product.remaining ? '剩余' + product.remaining + '份' : '今日售罄'
        }}</text>
        <button class="save" @click="$emit('favorite')">收藏餐品</button>
      </view>
      <view class="row actions">
        <MealPrice :product="product" />
        <button
          class="primary small-button"
          :disabled="!product.remaining || closed"
          @click="$emit('choose')"
        >
          {{ !product.remaining ? '售罄' : closed ? '休息中' : '选餐' }}
        </button>
      </view>
    </view>
  </view>
</template>

<style scoped>
.card.menu-product {
  display: flex;
  gap: 14px;
  padding: 15px;
  align-items: flex-start;
  margin: 0;
}
.picture {
  width: 31%;
  height: auto;
  aspect-ratio: 1;
  border-radius: 11px;
  flex: none;
  background: #f5f2e8;
}
.no-picture {
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  color: #706653;
}
.details {
  flex: 1;
  min-width: 0;
}
.description {
  margin-top: 3px;
}
.stock,
.actions {
  flex-wrap: wrap;
}
.stock {
  margin-bottom: 5px;
}
.save {
  padding: 6px 0;
  line-height: 1.6;
  font-size: 13px;
  color: #176047;
  background: transparent;
  margin: 0;
}
.save::after {
  border: 0;
}
.actions .primary {
  margin-left: auto;
  font-size: 14px;
  line-height: 20px;
  padding: 10px 16px;
  border-radius: 11px;
}
@media (max-width: 359px) {
  .card.menu-product {
    padding: 12px;
    gap: 10px;
  }
  .actions .primary {
    padding: 10px 12px;
  }
}
</style>
