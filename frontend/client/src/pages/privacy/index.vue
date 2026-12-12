<script setup lang="ts">
import { ref } from 'vue';
import { onShow } from '@dcloudio/uni-app';
import { api, toast } from '../../api';
const policy = ref<{
  version: string;
  operator: string;
  contact: string;
  privacyText: string;
  termsText: string;
} | null>(null);
const loading = ref(false);
async function load() {
  if (loading.value) return;
  loading.value = true;
  policy.value = null;
  try {
    policy.value = await api('/auth/privacy-policy');
  } catch (e) {
    toast(e);
  } finally {
    loading.value = false;
  }
}
onShow(load);
</script>
<template>
  <view class="screen">
    <view class="title">隐私政策与用户协议</view>
    <view v-if="loading" class="muted">正在读取协议…</view>
    <view v-else-if="!policy" class="notice">
      暂时无法读取协议，请重试后再确认条款。
      <button class="secondary" @click="load">重新加载协议</button>
    </view>
    <template v-else>
      <view class="notice">
        <view>版本 {{ policy.version }} · {{ policy.operator }}</view>
        <text selectable>联系方式：{{ policy.contact }}</text>
      </view>
      <view class="section-title">隐私政策</view
      ><view class="card policy-text">{{ policy.privacyText }}</view>
      <view class="section-title">用户协议</view
      ><view class="card policy-text">{{ policy.termsText }}</view>
    </template>
  </view>
</template>
<style scoped>
.notice,
.policy-text {
  overflow-wrap: anywhere;
}
.policy-text {
  white-space: pre-wrap;
  line-height: 1.9;
}
</style>
