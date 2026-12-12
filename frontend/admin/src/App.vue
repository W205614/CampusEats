<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { useRouter } from 'vue-router';
import { useSession } from './stores/session';
import { api, body, notifyError } from './api';
import { selectedStore } from './context';
import { homeFor } from './router';
import { useStorePages } from './store-pages';
import { roles, type Session } from '../../contracts/models';
const session = useSession(),
  router = useRouter(),
  username = ref(''),
  password = ref(''),
  busy = ref(false),
  menuOpen = ref(false),
  storeFailed = ref(false),
  storesLoaded = ref(false);
const { stores, storeHasMore, storeLoading, loadStores, clearStores } = useStorePages();
let loadSequence = 0;
const role = computed(() => session.session?.role || '');
async function load() {
  const current = ++loadSequence,
    token = session.session?.token;
  storesLoaded.value = false;
  storeFailed.value = false;
  if (!session.session || session.session.mustChangePassword || role.value === 'DELIVERER') return;
  try {
    if (!(await loadStores(true))) return;
    while (
      selectedStore.value &&
      !stores.value.some((s) => s.id === selectedStore.value) &&
      storeHasMore.value
    ) {
      if (!(await loadStores())) return;
      if (current !== loadSequence || token !== session.session?.token) return;
    }
    if (current !== loadSequence || token !== session.session?.token) return;
    if (!stores.value.some((s) => s.id === selectedStore.value))
      selectedStore.value = stores.value[0]?.id || '';
    storesLoaded.value = true;
  } catch (e) {
    if (current === loadSequence && token === session.session?.token) {
      storeFailed.value = true;
      notifyError(e);
    }
  }
}
watch(
  () => session.session?.token,
  () => {
    menuOpen.value = false;
    clearStores();
    void load();
  },
  { immediate: true },
);
async function moreStores() {
  try {
    await loadStores();
  } catch (e) {
    notifyError(e);
  }
}
watch(selectedStore, (v) => localStorage.setItem('campus-store', v));
async function login() {
  if (busy.value) return;
  busy.value = true;
  try {
    const value = await api<Session>('/auth/login', {
      method: 'POST',
      body: body({ username: username.value, password: password.value }),
    });
    session.set(value);
    password.value = '';
    router.push(value.mustChangePassword ? '/password' : homeFor(value.role));
  } catch (e) {
    notifyError(e);
  } finally {
    busy.value = false;
  }
}
async function logout() {
  try {
    await api('/auth/logout', { method: 'POST' });
  } catch {}
  session.set(null);
  router.push('/');
}
type Section = { name: string; links: [string, string][] };
const sections = computed<Section[]>(() => {
  if (session.session?.mustChangePassword) return [];
  if (role.value === 'DELIVERER')
    return [
      {
        name: '配送',
        links: [
          ['/orders', '抢单与配送'],
          ['/messages', '站内消息'],
        ],
      },
    ];
  const platform = role.value === 'PLATFORM_ADMIN';
  const groups: Section[] = [
    {
      name: '日常工作',
      links: [
        ['/', '校区与店铺'],
        ['/orders', '订单履约'],
        ['/service-operations', '履约异常'],
        ['/operations/aftersales', '售后处理'],
        ['/operations/reviews', '用户评价'],
        ['/messages', '站内消息'],
      ],
    },
  ];
  if (role.value !== 'OPERATOR') {
    groups.push(
      {
        name: '经营管理',
        links: [
          ['/catalog', '商品与配额'],
          ['/marketing', '营销管理'],
          ['/reports', '经营统计'],
        ],
      },
      {
        name: '账务核对',
        links: [
          ['/finance', '模拟账务'],
          ['/channel-payments', '渠道收款与对账'],
          ['/operations/refunds', '退款任务'],
        ],
      },
      {
        name: '人员与系统',
        links: [
          ['/operations/staff', '员工管理'],
          ['/operations/outbox', '通知任务'],
          ['/operations/audit', '操作记录'],
        ],
      },
    );
    if (platform)
      groups[groups.length - 1].links.push(
        ['/operations/buildings', '校区楼栋'],
        ['/users', '用户账号'],
        ['/notification-deliveries', '外部通知'],
      );
  }
  return groups;
});
const currentStore = computed(() => stores.value.find((s) => s.id === selectedStore.value));
const routeTitle = computed(
  () =>
    sections.value
      .flatMap((group) => group.links)
      .find(([path]) => path === router.currentRoute.value.path)?.[1] || '修改密码',
);
watch(
  [routeTitle, () => session.session?.token],
  () => {
    menuOpen.value = false;
    document.title = (session.session ? routeTitle.value : '登录工作台') + ' · CampusEats';
  },
  { immediate: true },
);
</script>
<template>
  <div v-if="!session.session" class="login-shell">
    <div class="login-sheet">
      <section class="login-story">
        <div class="brand"><span class="brand-mark" aria-hidden="true">C</span> CampusEats</div>
        <div class="login-story-copy">
          <p class="login-kicker">校园供餐平台</p>
          <h1>从接单到送达，<br />一起照顾好每一餐。</h1>
          <p>登录后直接进入你的工作区，查看店铺待办或校区配送任务。</p>
        </div>
        <svg class="campus-scene" viewBox="0 0 480 128" fill="none" aria-hidden="true">
          <g stroke="currentColor" stroke-width="2" stroke-linejoin="round">
            <circle cx="395" cy="42" r="32" fill="#f3ca78" stroke="none" />
            <path
              d="M0 116h480M35 116V65h81v51m-81-51 40-28 41 28M125 116V46h119v70M118 46l66-34 67 34zM135 54h99M260 116V76h98v40M251 76l58-31 58 31z"
            />
            <path
              d="M153 116V65m21 51V65m21 51V65m21 51V65M53 81h12v12H53zM85 81h12v12H85zM277 116V91h20v25m19 0V91h19v25"
            />
            <circle cx="184" cy="34" r="5" />
            <path
              d="M398 116V82m0 19c-28 0-16-40 0-40s28 40 0 40zm46 15V90m0 17c-21 0-14-32 0-32s21 32 0 32z"
            />
          </g>
        </svg>
      </section>
      <section class="login-form">
        <h2>登录工作台</h2>
        <p class="muted">平台管理员、店长、运营员及配送员统一登录。</p>
        <el-form label-position="top" @submit.prevent="login">
          <el-form-item label="账户" for="staff-username">
            <el-input
              id="staff-username"
              v-model="username"
              autocomplete="username"
              placeholder="请输入工作账户"
              required
            />
          </el-form-item>
          <el-form-item label="密码" for="staff-password">
            <el-input
              id="staff-password"
              v-model="password"
              type="password"
              show-password
              autocomplete="current-password"
              placeholder="请输入密码"
              required
            />
          </el-form-item>
          <el-button class="wide" type="primary" native-type="submit" :loading="busy"
            >登录工作台</el-button
          >
        </el-form>
        <p class="login-help"
          >首次登录请使用管理员提供的初始密码。若系统提示改密，更新后请用新密码重新登录。</p
        >
        <div class="login-customer">
          <span>想给自己点一餐？</span>
          <a href="/app/">用户点餐 <span aria-hidden="true">→</span> </a>
        </div>
      </section>
    </div>
  </div>
  <div v-else class="workspace">
    <a class="skip-link" href="#workspace-content">跳至工作区</a>
    <aside class="sidebar">
      <div class="nav-header">
        <div class="brand"> <span class="brand-mark" aria-hidden="true">C</span>CampusEats </div>
        <button
          v-if="sections.length"
          type="button"
          class="menu-toggle"
          aria-controls="staff-navigation"
          :aria-expanded="menuOpen"
          @click="menuOpen = !menuOpen"
          >{{ menuOpen ? '收起菜单' : '工作菜单' }}</button
        >
      </div>
      <nav
        v-if="sections.length"
        id="staff-navigation"
        aria-label="工作台导航"
        :class="{ expanded: menuOpen }"
      >
        <div v-for="section in sections" :key="section.name" class="nav-group">
          <span class="group-title">{{ section.name }}</span>
          <router-link
            v-for="[path, label] in section.links"
            :key="path"
            :to="path"
            @click="menuOpen = false"
            >{{ label }}</router-link
          >
        </div>
      </nav>
      <div v-else class="first-access">首次登录<br />请先更新工作账户密码</div>
    </aside>
    <main class="main">
      <header class="topbar">
        <div v-if="session.session.mustChangePassword">首次登录</div>
        <div v-else-if="role !== 'DELIVERER'" class="store-switch">
          <el-select
            v-model="selectedStore"
            aria-label="切换授权店铺"
            filterable
            no-match-text="已加载的店铺中没有匹配项"
            :placeholder="storesLoaded && !stores.length ? '暂无授权店铺' : '选择店铺'"
            :disabled="!storesLoaded || !stores.length"
          >
            <el-option
              v-for="s in stores"
              :key="s.id"
              :value="s.id"
              :label="s.campusName + ' / ' + s.name"
            />
          </el-select>
          <el-button v-if="storeHasMore" :loading="storeLoading" @click="moreStores"
            >加载更多店铺</el-button
          >
          <span
            v-if="currentStore && storesLoaded"
            class="store-state"
            role="status"
            :class="{ inactive: !currentStore.accepting }"
            >{{
              !currentStore.enabled ? '店铺停用' : currentStore.accepting ? '接单中' : '暂不接单'
            }}</span
          >
        </div>
        <span v-else>校区配送工作台</span>
        <div class="account-tools">
          <span>{{ session.session.name }} · {{ roles[role] }}</span>
          <a href="/app/">去点餐</a>
          <el-button
            v-if="!session.session.mustChangePassword"
            text
            @click="router.push('/password')"
            >改密</el-button
          >
          <el-button text @click="logout">退出</el-button>
        </div>
      </header>
      <div id="workspace-content" class="content" tabindex="-1">
        <router-view
          v-if="
            router.currentRoute.value.path === '/password' ||
            (role === 'DELIVERER'
              ? ['/orders', '/messages'].includes(router.currentRoute.value.path)
              : storesLoaded)
          "
          :key="router.currentRoute.value.path + selectedStore"
          @stores-changed="load"
        />
        <section v-else class="panel">
          <p role="status">{{
            storeFailed ? '授权店铺读取失败，请重试。' : '正在读取授权店铺…'
          }}</p>
          <el-button v-if="storeFailed" @click="load">重新加载店铺</el-button>
        </section>
      </div>
    </main>
  </div>
</template>
