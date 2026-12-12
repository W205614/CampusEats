<script setup lang="ts">
import { ElRadioButton } from 'element-plus';
import { onMounted, ref, watch } from 'vue';
import { request } from '../platform-api';
import { selectedStore } from '../context';
import { useSession } from '../stores/session';
import { notifyError } from '../api';
import { usePagedList } from '../paged-list';
import type { components } from '../../../contracts/openapi';

type Statement = Required<components['schemas']['ChannelStatement']>;
type Difference = Required<components['schemas']['ChannelDifference']>;
type PaymentException = Required<components['schemas']['PaymentExceptionView']>;

const updatedAtFormatter = new Intl.DateTimeFormat('zh-CN', {
  dateStyle: 'short',
  timeStyle: 'medium',
  timeZone: 'Asia/Shanghai',
});

const session = useSession(),
  merchant = ref({ subMchid: '', enabled: false, version: '0' }),
  differenceState = ref('OPEN'),
  busy = ref(false);
const day = ref(
    new Date(Date.now() - 86400000).toLocaleDateString('sv-SE', { timeZone: 'Asia/Shanghai' }),
  ),
  coupon = ref(''),
  participants = ref('');
const integrations = ref<Record<string, unknown>[]>([]);
const statements = usePagedList<Statement>(
  () => '/merchant/stores/' + selectedStore.value + '/channel-reconciliations/page',
  (row) => row.id,
);
const differences = usePagedList<Difference>(
  () =>
    '/merchant/stores/' +
    selectedStore.value +
    '/channel-differences/page' +
    (differenceState.value ? '?state=' + differenceState.value : ''),
  (row) => row.id,
);
const exceptions = usePagedList<PaymentException>(
  () => '/platform/payment-exceptions/page',
  (row) => row.id,
);
watch(differenceState, () => void differences.load());

let sequence = 0;
async function load() {
  const current = ++sequence,
    store = selectedStore.value;
  const jobs: Promise<unknown>[] = [];
  if (store) {
    jobs.push(
      statements.load(),
      differences.load(),
      request<typeof merchant.value>('/merchant/stores/' + store + '/payment-config').then(
        (value) => {
          if (current === sequence) merchant.value = value;
        },
      ),
    );
  }
  if (session.session?.role === 'PLATFORM_ADMIN') {
    jobs.push(
      exceptions.load(),
      request<typeof integrations.value>('/platform/integrations').then((value) => {
        if (current === sequence) integrations.value = value;
      }),
    );
  }
  try {
    await Promise.all(jobs);
  } catch (e) {
    if (current === sequence) notifyError(e);
  }
}
onMounted(load);
async function run(action: () => Promise<unknown>) {
  if (busy.value) return;
  busy.value = true;
  try {
    await action();
    await load();
  } catch (e) {
    notifyError(e);
  } finally {
    busy.value = false;
  }
}
async function review(row: Difference) {
  const reason = window.prompt('填写人工核对依据（不会自动改账）');
  if (reason?.trim())
    await run(() =>
      request(
        `/platform/stores/${selectedStore.value}/channel-differences/${row.id}/review`,
        'POST',
        { reason },
      ),
    );
}
</script>
<template>
  <section class="page-head">
    <div>
      <h1>渠道收款与对账</h1>
      <p class="muted">商家独立收款，平台不抽佣。核对渠道账单与差异不会产生资金划转。</p>
    </div>
    <el-button :disabled="busy" @click="load">刷新</el-button>
  </section>
  <section v-if="session.session?.role === 'PLATFORM_ADMIN'" class="panel">
    <h2>接入状态</h2>
    <el-table :data="integrations"
      ><el-table-column prop="provider" label="服务" /><el-table-column
        prop="status"
        label="验证状态" /><el-table-column
        prop="connectivityEvidence"
        label="渠道响应记录" /><el-table-column prop="acceptanceEvidence" label="人工验收证据"
    /></el-table>
  </section>
  <section v-if="selectedStore" class="panel">
    <h2>店铺收款配置</h2>
    <el-form inline @submit.prevent
      ><el-form-item label="微信子商户号"
        ><el-input
          v-model="merchant.subMchid"
          :disabled="session.session?.role !== 'PLATFORM_ADMIN'" /></el-form-item
      ><el-form-item label="启用收款"
        ><el-switch
          v-model="merchant.enabled"
          :disabled="session.session?.role !== 'PLATFORM_ADMIN'" /></el-form-item
      ><el-button
        v-if="session.session?.role === 'PLATFORM_ADMIN'"
        :disabled="busy || !selectedStore"
        @click="
          run(() => request(`/platform/stores/${selectedStore}/payment-config`, 'PUT', merchant))
        "
        >保存收款配置</el-button
      ></el-form
    >
    <p class="muted"
      >收款配置使用已完成进件和授权的子商户号。已有交易保留原收款主体，用于退款及核对。</p
    >
  </section>
  <section v-if="selectedStore" class="panel">
    <h2>店铺渠道账单</h2>
    <el-form inline @submit.prevent
      ><el-form-item label="渠道账单日期"><el-input v-model="day" type="date" /></el-form-item
      ><el-button
        :disabled="busy || !selectedStore"
        @click="
          run(() =>
            request(`/merchant/stores/${selectedStore}/channel-reconciliations`, 'POST', {
              businessDate: day,
            }),
          )
        "
        >下载并对账</el-button
      ></el-form
    >
    <el-table :data="statements.records.value"
      ><el-table-column prop="businessDate" label="日期" /><el-table-column
        prop="state"
        label="结果" /><el-table-column prop="tradeCount" label="交易记录" /><el-table-column
        prop="differenceCount"
        label="差异数" /><el-table-column prop="feeCents" label="渠道手续费/分"
    /></el-table>
    <el-button
      v-if="statements.hasMore.value"
      :loading="statements.loading.value"
      @click="statements.load(false)"
      >加载更多账单</el-button
    >
  </section>
  <section v-if="selectedStore" class="panel">
    <h2>渠道差异</h2>
    <p class="muted">核对本地金额与渠道金额，记录核对依据后可切换到已核对列表查看。</p>
    <el-radio-group v-model="differenceState" aria-label="差异处理状态" :disabled="busy">
      <el-radio-button value="OPEN">待核对</el-radio-button>
      <el-radio-button value="REVIEWED">已核对</el-radio-button>
      <el-radio-button value="">全部差异</el-radio-button>
    </el-radio-group>
    <el-table :data="differences.records.value"
      ><el-table-column prop="reference" label="渠道单号" min-width="180" /><el-table-column
        prop="kind"
        label="差异类型"
      /><el-table-column prop="expectedCents" label="本地金额/分" /><el-table-column
        prop="actualCents"
        label="渠道金额/分"
      /><el-table-column prop="state" label="处理状态" /><el-table-column
        prop="resolution"
        label="核对依据"
      /><el-table-column v-if="session.session?.role === 'PLATFORM_ADMIN'"
        ><template #default="{ row }"
          ><el-button
            v-if="row.state === 'OPEN'"
            :disabled="busy || differences.loading.value"
            @click="review(row)"
            >记录核对</el-button
          ></template
        ></el-table-column
      ></el-table
    >
    <el-button
      v-if="differences.hasMore.value"
      :loading="differences.loading.value"
      @click="differences.load(false)"
      >加载更多差异</el-button
    >
  </section>
  <template v-if="session.session?.role === 'PLATFORM_ADMIN'">
    <section class="panel">
      <h2>待核对支付</h2>
      <p class="muted">全平台支付异常，时间按北京时间显示。重新查单沿用原支付请求。</p>
      <el-table :data="exceptions.records.value"
        ><el-table-column prop="checkoutId" label="结算单" min-width="160" /><el-table-column
          prop="state"
          label="状态"
        /><el-table-column prop="lastError" label="错误码" min-width="160" />
        <el-table-column prop="attempts" label="处理失败次数" />
        <el-table-column label="最近更新时间" min-width="176">
          <template #default="{ row }">{{
            updatedAtFormatter.format(new Date(row.updatedAt))
          }}</template>
        </el-table-column>
        <el-table-column label="已请求关单">
          <template #default="{ row }">{{ row.closeRequested ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column
          ><template #default="{ row }"
            ><el-button
              v-if="row.state === 'REVIEW'"
              :disabled="busy || exceptions.loading.value"
              @click="run(() => request(`/platform/payment-exceptions/${row.id}/retry`, 'POST'))"
              >重新查单</el-button
            ></template
          ></el-table-column
        ></el-table
      >
      <el-button
        v-if="exceptions.hasMore.value"
        :loading="exceptions.loading.value"
        @click="exceptions.load(false)"
        >加载更多待核对支付</el-button
      >
    </section>
    <section class="panel">
      <h2>跨店联合优惠参与范围</h2>
      <p class="muted">在优惠尚未领取时配置，列出的商家共同承担减免。</p>
      <el-form inline @submit.prevent
        ><el-form-item label="优惠模板ID"><el-input v-model="coupon" /></el-form-item
        ><el-form-item label="参与店铺ID，逗号分隔"
          ><el-input v-model="participants" /></el-form-item
        ><el-button
          :disabled="busy"
          @click="
            run(() =>
              request(`/platform/coupons/${coupon}/participants`, 'PUT', {
                stores: participants.split(',').map((x) => x.trim()),
              }),
            )
          "
          >保存参与范围</el-button
        ></el-form
      >
    </section>
  </template>
</template>
