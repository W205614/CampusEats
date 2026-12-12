<script setup lang="ts">
import { ref, watch } from 'vue';
import { onShow } from '@dcloudio/uni-app';
import { api, toast, loggedIn, confirm } from '../../api';
import { useSession } from '../../stores/session';
import type { Campus, Address } from '../../../../contracts/platform';

const session = useSession();
const campuses = ref<Campus[]>([]),
  campus = ref(''),
  buildings = ref<{ id: string; name: string }[]>([]),
  addresses = ref<Address[]>([]),
  editing = ref<string | null>(null),
  dialog = ref(false),
  loading = ref(false),
  failed = ref(false),
  busy = ref(false),
  loadingBuildings = ref(false),
  buildingsFailed = ref(false);
const newAddress = () => ({ buildingId: '', room: '', consignee: '', phone: '' });
const form = ref(newAddress());
let sequence = 0,
  buildingSequence = 0;
watch(
  () => session.session?.token,
  () => {
    sequence++;
    buildingSequence++;
    dialog.value = loading.value = busy.value = false;
    addresses.value = [];
    form.value = newAddress();
  },
  { flush: 'sync' },
);

async function load() {
  if (!loggedIn()) return;
  const current = ++sequence;
  loading.value = true;
  failed.value = false;
  try {
    const [sites, saved] = await Promise.all([
      api<Campus[]>('/campuses'),
      api<Address[]>('/addresses'),
    ]);
    if (current !== sequence) return;
    campuses.value = sites;
    addresses.value = saved;
    if (!sites.some((s) => s.id === campus.value)) campus.value = sites[0]?.id || '';
  } catch (e) {
    if (current === sequence) {
      failed.value = true;
      toast(e);
    }
  } finally {
    if (current === sequence) loading.value = false;
  }
}
async function loadBuildings() {
  const current = ++buildingSequence;
  buildings.value = [];
  buildingsFailed.value = false;
  loadingBuildings.value = true;
  try {
    const result = await api<typeof buildings.value>('/campuses/' + campus.value + '/buildings');
    if (current === buildingSequence) buildings.value = result;
  } catch (e) {
    if (current === buildingSequence) {
      buildingsFailed.value = true;
      toast(e);
    }
  } finally {
    if (current === buildingSequence) loadingBuildings.value = false;
  }
}
function edit(a?: Address) {
  if (busy.value || loading.value) return;
  editing.value = a?.id || null;
  if (a) {
    campus.value = a.campusId;
    form.value = { buildingId: a.buildingId, room: a.room, consignee: a.consignee, phone: a.phone };
  } else form.value = newAddress();
  void loadBuildings();
  dialog.value = true;
}
async function update(path: string, method: 'PUT' | 'POST' | 'DELETE', data?: unknown) {
  if (busy.value || !session.session) return;
  const token = session.session.token;
  busy.value = true;
  try {
    await api(path, method, data);
    if (session.session?.token !== token) return;
    dialog.value = false;
    await load();
  } catch (e) {
    if (session.session?.token === token) toast(e);
  } finally {
    if (session.session?.token === token) busy.value = false;
  }
}
function save() {
  return update(
    '/addresses' + (editing.value ? '/' + editing.value : ''),
    editing.value ? 'PUT' : 'POST',
    form.value,
  );
}
async function remove(a: Address) {
  const token = session.session?.token;
  if ((await confirm('删除这个地址？历史订单地址不受影响。')) && token === session.session?.token)
    await update('/addresses/' + a.id, 'DELETE');
}
onShow(load);
</script>
<template>
  <view class="screen">
    <view class="title">校园收货地址</view>
    <view class="subtitle">每家店只能配送到所在校区；跨校区合单可逐店选择地址。</view>
    <button class="primary new-address" :disabled="!campus || busy || loading" @click="edit()"
      >新增地址</button
    >
    <view v-if="!session.session" class="notice">请登录后管理地址。</view>
    <view v-else-if="failed" class="notice">
      地址更新失败，请确认最新信息后再操作。
      <button class="secondary" @click="load">重新加载地址</button>
    </view>
    <view v-else-if="loading" class="muted">正在读取地址…</view>
    <view v-else-if="!campuses.length" class="empty">暂时没有可选校区。</view>
    <view v-else-if="!addresses.length" class="empty"
      >还没有收货地址，可添加常用的宿舍或教学楼。</view
    >
    <view class="card" v-for="a in addresses" :key="a.id">
      <view class="card-name"
        >{{ campuses.find((c) => c.id === a.campusId)?.name || '历史校区' }} · {{ a.buildingName }}
        {{ a.room }}</view
      >
      <view class="muted">{{ a.consignee }} {{ a.phone }}</view>
      <view class="address-actions">
        <text v-if="a.isDefault" class="tag">默认地址</text>
        <text v-if="a.enabled === false" class="muted">楼栋暂停配送</text>
        <button
          v-else-if="!a.isDefault"
          class="secondary small-button"
          :disabled="busy || loading"
          @click="update('/addresses/' + a.id + '/default', 'POST')"
          >设为默认</button
        >
        <button class="secondary small-button" :disabled="busy || loading" @click="edit(a)"
          >编辑</button
        >
        <button class="secondary small-button delete" :disabled="busy || loading" @click="remove(a)"
          >删除</button
        >
      </view>
    </view>
    <view class="modal" v-if="dialog" @click="!busy && (dialog = false)">
      <view class="card" @click.stop>
        <view class="row">
          <text class="section-title">{{ editing ? '编辑地址' : '新增地址' }}</text>
          <text class="tap" @click="!busy && (dialog = false)">关闭</text>
        </view>
        <picker
          :range="campuses.map((c) => c.name)"
          :value="campuses.findIndex((c) => c.id === campus)"
          @change="
            campus = campuses[Number($event.detail.value)]!.id;
            form.buildingId = '';
            loadBuildings();
          "
        >
          <view class="field-label tap"
            >校区：{{ campuses.find((c) => c.id === campus)?.name }} ▾</view
          >
        </picker>
        <view v-if="loadingBuildings" class="field-label">正在读取楼栋…</view>
        <button v-else-if="buildingsFailed" class="secondary" @click="loadBuildings"
          >重新加载楼栋</button
        >
        <view v-else-if="!buildings.length" class="field-label">该校区暂无可配送楼栋</view>
        <picker
          v-else
          :range="buildings.map((b) => b.name)"
          :value="buildings.findIndex((b) => b.id === form.buildingId)"
          @change="form.buildingId = buildings[Number($event.detail.value)]!.id"
        >
          <view class="field-label tap"
            >楼栋：{{ buildings.find((b) => b.id === form.buildingId)?.name || '请选择' }} ▾</view
          >
        </picker>
        <input
          class="field"
          aria-label="房间号"
          v-model="form.room"
          placeholder="房间号"
          maxlength="32"
        />
        <input
          class="field"
          aria-label="收货人"
          v-model="form.consignee"
          placeholder="收货人"
          maxlength="32"
        />
        <input
          class="field"
          type="number"
          aria-label="手机号码"
          v-model="form.phone"
          placeholder="手机号码"
          maxlength="11"
        />
        <button
          class="primary"
          :disabled="
            busy ||
            !buildings.some((b) => b.id === form.buildingId) ||
            !form.room.trim() ||
            !form.consignee.trim() ||
            !form.phone
          "
          @click="save"
        >
          保存地址
        </button>
      </view>
    </view>
  </view>
</template>

<style scoped>
.new-address,
.field {
  margin: 20rpx 0;
}
.address-actions {
  margin-top: 20rpx;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 14rpx;
}
.delete {
  color: #93382a;
}
.card-name {
  overflow-wrap: anywhere;
}
</style>
