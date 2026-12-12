<script setup lang="ts">
import { ref, onUnmounted } from 'vue';
import { onShow } from '@dcloudio/uni-app';
import { api, toast } from '../../api';
import { useSession } from '../../stores/session';
import type { Session } from '../../../../contracts/models';
const store = useSession(),
  busy = ref(false),
  username = ref(''),
  password = ref(''),
  oldPassword = ref(''),
  newPassword = ref(''),
  repeatPassword = ref(''),
  changing = ref(false),
  localAccount = ref(false);
const capabilities = ref({
  demoLoginEnabled: false,
  localLoginEnabled: false,
  wechatLoginEnabled: false,
  mode: 'DEMO',
  paymentMode: 'MOCK',
});
const capabilitiesLoaded = ref(false),
  capabilitiesError = ref(false);
const identity = ref({
  phoneLoginEnabled: false,
  oauthEnabled: false,
  policyVersion: '',
  privacyUrl: '',
  termsUrl: '',
});
const phone = ref(''),
  phoneCode = ref(''),
  consent = ref(false),
  secondsLeft = ref(0);
let countdown: ReturnType<typeof setInterval> | undefined;
function startCountdown() {
  const retryAt = Date.now() + 60000;
  secondsLeft.value = 60;
  countdown = setInterval(() => {
    secondsLeft.value = Math.max(0, Math.ceil((retryAt - Date.now()) / 1000));
    if (!secondsLeft.value) clearInterval(countdown);
  }, 1000);
}
onUnmounted(() => clearInterval(countdown));
function openPolicy() {
  uni.navigateTo({ url: '/pages/privacy/index' });
}
let loadSequence = 0;
async function load() {
  const current = ++loadSequence,
    token = store.session?.token;
  capabilitiesError.value = false;
  try {
    const result = await api<typeof capabilities.value>('/auth/capabilities');
    if (current !== loadSequence) return;
    capabilities.value = result;
    const methods = await api<typeof identity.value>('/auth/identity-capabilities');
    if (current !== loadSequence) return;
    identity.value = methods;
    capabilitiesLoaded.value = true;
    if (token && store.session?.token === token) {
      const profile = await api<{ localAccount: boolean; username: string | null }>(
        '/auth/account',
      );
      if (current !== loadSequence || store.session?.token !== token) return;
      localAccount.value = profile.localAccount;
      if (profile.username) username.value = profile.username;
      changing.value = !!store.session?.mustChangePassword;
    }
  } catch (e) {
    if (current === loadSequence) {
      capabilitiesError.value = true;
      toast(e);
    }
  }
}
onShow(() => {
  void load();
});
async function localLogin() {
  if (busy.value) return;
  busy.value = true;
  try {
    const result = await api<Session>('/auth/login', 'POST', {
      username: username.value,
      password: password.value,
    });
    store.set(result);
    password.value = '';
    localAccount.value = true;
    uni.removeStorageSync('campus-pending-submit');
    changing.value = result.mustChangePassword;
    if (!result.mustChangePassword) uni.switchTab({ url: '/pages/menu/index' });
  } catch (e) {
    toast(e);
  } finally {
    busy.value = false;
  }
}
async function sendPhoneCode() {
  if (busy.value || secondsLeft.value) return;
  busy.value = true;
  try {
    await api('/auth/otp/send', 'POST', { phone: phone.value, purpose: 'LOGIN' });
    startCountdown();
    uni.showToast({ title: '验证码已申请，请查看短信', icon: 'none' });
  } catch (e) {
    toast(e);
  } finally {
    busy.value = false;
  }
}
async function phoneLogin() {
  if (busy.value) return;
  if (!consent.value) {
    toast(new Error('请先阅读并同意隐私政策和用户协议'));
    return;
  }
  busy.value = true;
  try {
    store.set(
      await api<Session>('/auth/otp/login', 'POST', {
        phone: phone.value,
        code: phoneCode.value,
        policyVersion: identity.value.policyVersion,
      }),
    );
    phoneCode.value = '';
    uni.removeStorageSync('campus-pending-submit');
    uni.switchTab({ url: '/pages/menu/index' });
  } catch (e) {
    toast(e);
  } finally {
    busy.value = false;
  }
}
async function changePassword() {
  if (busy.value) return;
  if (newPassword.value !== repeatPassword.value) {
    toast(new Error('两次新密码不一致'));
    return;
  }
  if (newPassword.value.length < 12 || newPassword.value.length > 128) {
    toast(new Error('新密码须为12至128个字符'));
    return;
  }
  busy.value = true;
  try {
    await api('/auth/password', 'POST', {
      oldPassword: oldPassword.value,
      password: newPassword.value,
    });
    store.set(null);
    changing.value = false;
    localAccount.value = false;
    oldPassword.value = newPassword.value = repeatPassword.value = password.value = '';
    uni.removeStorageSync('campus-pending-submit');
    uni.showToast({ title: '密码已更新，请重新登录', icon: 'none' });
  } catch (e) {
    toast(e);
  } finally {
    busy.value = false;
  }
}
async function demo(account: number) {
  if (busy.value) return;
  busy.value = true;
  try {
    store.set(await api<Session>('/auth/demo', 'POST', { account }));
    localAccount.value = false;
    changing.value = false;
    uni.removeStorageSync('campus-pending-submit');
    uni.switchTab({ url: '/pages/menu/index' });
  } catch (e) {
    toast(e);
  } finally {
    busy.value = false;
  }
}
async function wechat() {
  if (process.env.UNI_PLATFORM === 'h5') {
    uni.showToast({
      title:
        capabilities.value.mode === 'PRODUCTION'
          ? '浏览器请使用手机验证码登录；微信内付款时可绑定公众号身份。'
          : '微信登录请使用已配置微信应用的小程序；浏览器可选择演示账户。',
      icon: 'none',
      duration: 4000,
    });
    return;
  }
  if (busy.value) return;
  if (capabilities.value.mode === 'PRODUCTION' && !consent.value) {
    toast(new Error('请先阅读并同意隐私政策和用户协议'));
    return;
  }
  busy.value = true;
  try {
    const login = await new Promise<UniApp.LoginRes>((resolve, reject) =>
      uni.login({ provider: 'weixin', success: resolve, fail: reject }),
    );
    store.set(
      await api<Session>('/auth/wechat', 'POST', {
        code: login.code,
        policyVersion: consent.value ? identity.value.policyVersion : null,
      }),
    );
    uni.switchTab({ url: '/pages/menu/index' });
  } catch (e) {
    toast(e);
  } finally {
    busy.value = false;
  }
}
async function logout() {
  if (busy.value) return;
  busy.value = true;
  try {
    await api('/auth/logout', 'POST');
  } catch {
    uni.showToast({ title: '已退出本机，服务端会话注销结果未确认。', icon: 'none' });
  }
  store.set(null);
  localAccount.value = changing.value = consent.value = false;
  phone.value = phoneCode.value = username.value = '';
  oldPassword.value = newPassword.value = repeatPassword.value = password.value = '';
  uni.removeStorageSync('campus-pending-submit');
  busy.value = false;
}
</script>
<template>
  <view class="screen entry-screen">
    <view class="entry-brand">CampusEats</view>
    <view class="entry-sheet">
      <view class="entry-intro">
        <view class="entry-title">{{ store.session ? '账户与登录' : '登录校园点餐' }}</view>
        <view class="entry-description">{{
          store.session
            ? '在这里管理登录状态，或切换到其他可用账号。'
            : '选择校区和店铺，跨店合单后可分别选择配送或自取。'
        }}</view>
        <view
          v-if="capabilitiesLoaded && capabilities.paymentMode === 'MOCK'"
          class="entry-footnote"
        >
          演示环境 · 支付与退款均为模拟，无真实资金交易。
        </view>
      </view>
      <view class="entry-content">
        <view v-if="store.session" class="entry-current row">
          <view>当前用户：{{ store.session.name }}</view>
          <!-- #ifdef H5 -->
          <component
            :is="'button'"
            type="button"
            class="secondary entry-action entry-logout"
            :disabled="busy"
            :aria-busy="busy"
            @click="logout"
            >退出登录</component
          >
          <!-- #endif -->
          <!-- #ifndef H5 -->
          <button class="secondary small-button" :disabled="busy" :loading="busy" @click="logout"
            >退出登录</button
          >
          <!-- #endif -->
        </view>
        <view v-if="store.session && localAccount" class="entry-password-switch">
          <text class="tap" @click="changing = !changing">{{
            changing ? '收起改密' : '修改独立账号密码'
          }}</text>
        </view>
        <view v-if="store.session && changing" class="entry-local-form">
          <view class="section-title">{{
            store.session.mustChangePassword ? '首次登录，请修改初始密码' : '修改密码'
          }}</view>
          <input
            v-model="oldPassword"
            password
            maxlength="128"
            placeholder="原密码"
            aria-label="原密码"
          />
          <input
            v-model="newPassword"
            password
            maxlength="128"
            placeholder="新密码（12至128个字符）"
            aria-label="新密码"
          />
          <input
            v-model="repeatPassword"
            password
            maxlength="128"
            placeholder="再次输入新密码"
            aria-label="确认新密码"
          />
          <!-- #ifdef H5 -->
          <component
            :is="'button'"
            type="button"
            class="primary entry-action"
            :disabled="busy"
            :aria-busy="busy"
            @click="changePassword"
            >保存新密码</component
          >
          <!-- #endif -->
          <!-- #ifndef H5 -->
          <button class="primary entry-action" :disabled="busy" @click="changePassword"
            >保存新密码</button
          >
          <!-- #endif -->
          <view class="entry-description">改密后旧会话失效，请使用新密码重新登录。</view>
        </view>
        <view v-if="identity.phoneLoginEnabled && !store.session" class="entry-local-form">
          <view class="section-title">手机验证码登录</view>
          <input
            v-model="phone"
            type="number"
            maxlength="11"
            placeholder="手机号"
            aria-label="手机号"
          />
          <input
            v-model="phoneCode"
            type="number"
            maxlength="6"
            placeholder="短信验证码"
            aria-label="短信验证码"
          />
          <button
            class="secondary entry-action"
            :disabled="busy || !!secondsLeft"
            @click="sendPhoneCode"
            >{{ secondsLeft ? secondsLeft + ' 秒后重新获取' : '获取验证码（间隔60秒）' }}</button
          >
          <button class="primary entry-action" :disabled="busy" @click="phoneLogin"
            >登录 / 首次使用自动建号</button
          >
        </view>
        <view
          v-if="!store.session && (identity.phoneLoginEnabled || capabilities.wechatLoginEnabled)"
          class="row entry-consent"
          ><checkbox :checked="consent" color="#176346" @click="consent = !consent" /><text
            >我已阅读并同意</text
          ><text class="tap" @click="openPolicy">隐私政策与用户协议</text></view
        >
        <view v-if="capabilities.localLoginEnabled && !store.session" class="entry-local-form">
          <view class="section-title">独立账号登录</view>
          <view class="entry-description">使用平台开通的账号。忘记密码时，请联系平台重置。</view>
          <input v-model="username" maxlength="32" placeholder="独立账号" aria-label="独立账号" />
          <input
            v-model="password"
            password
            maxlength="128"
            placeholder="账号密码"
            aria-label="账号密码"
            @confirm="localLogin"
          />
          <!-- #ifdef H5 -->
          <component
            :is="'button'"
            type="button"
            class="primary entry-action"
            :disabled="busy"
            :aria-busy="busy"
            @click="localLogin"
            >登录独立账号</component
          >
          <!-- #endif -->
          <!-- #ifndef H5 -->
          <button class="primary entry-action" :disabled="busy" @click="localLogin"
            >登录独立账号</button
          >
          <!-- #endif -->
        </view>
        <view v-if="!capabilitiesLoaded && !capabilitiesError" class="entry-description"
          >正在读取登录方式…</view
        >
        <view v-if="capabilitiesError" class="entry-description"
          >登录信息未能完整加载。<text class="tap" @click="load">重新读取登录方式</text>
        </view>
        <view v-if="capabilities.demoLoginEnabled" class="entry-demo">
          <view class="section-title" style="margin-top: 0">演示登录</view>
          <view class="entry-description">三个账户的购物车、地址和订单彼此独立。</view>
          <view class="entry-accounts">
            <!-- #ifdef H5 -->
            <component
              :is="'button'"
              v-for="n in 3"
              :key="n"
              type="button"
              class="entry-action"
              :class="n === 1 ? 'primary' : 'secondary'"
              :disabled="busy"
              :aria-busy="busy"
              @click="demo(n)"
              >{{ busy ? '正在登录…' : '进入演示用户 ' + n }}</component
            >
            <!-- #endif -->
            <!-- #ifndef H5 -->
            <button
              v-for="n in 3"
              :key="n"
              :class="n === 1 ? 'primary' : 'secondary'"
              :disabled="busy"
              :loading="busy"
              @click="demo(n)"
              >进入演示用户 {{ n }}
            </button>
            <!-- #endif -->
          </view>
        </view>
        <view v-if="capabilities.wechatLoginEnabled" class="entry-wechat">
          <view class="section-title">微信登录</view>
          <!-- #ifdef H5 -->
          <view class="entry-description">{{
            capabilities.mode === 'PRODUCTION'
              ? '浏览器使用手机验证码登录；微信内付款时可绑定公众号身份。'
              : '微信登录需在已配置微信应用的小程序中使用。浏览器可选择上方演示账户。'
          }}</view>
          <component
            v-if="capabilities.mode !== 'PRODUCTION'"
            :is="'button'"
            type="button"
            class="secondary entry-action"
            :disabled="busy"
            :aria-busy="busy"
            @click="wechat"
            >使用微信登录</component
          >
          <!-- #endif -->
          <!-- #ifndef H5 -->
          <view class="entry-description">需要已配置的微信应用，未配置时会明确提示。</view>
          <button class="secondary" :disabled="busy" @click="wechat">使用微信登录</button>
          <!-- #endif -->
        </view>
        <view v-else-if="capabilitiesLoaded" class="entry-wechat entry-unavailable">
          <view class="entry-description">{{
            capabilities.demoLoginEnabled
              ? '当前未配置微信登录，请使用独立测试账号或演示账号。'
              : identity.phoneLoginEnabled
                ? '当前未配置微信登录，请使用手机验证码。'
                : capabilities.localLoginEnabled
                  ? '当前未配置微信登录，请使用独立测试账号。'
                  : '暂无可用登录方式，请联系运营方。'
          }}</view>
        </view>
      </view>
    </view>
    <!-- #ifdef H5 -->
    <view class="entry-workbench">
      <view>
        <view class="entry-workbench-title">商家与工作人员</view>
        <view class="entry-description">店长、运营员、配送员和平台管理员使用工作台登录。</view>
      </view>
      <a href="/admin/" class="entry-workbench-link"
        >进入工作台登录 <span aria-hidden="true">→</span>
      </a>
    </view>
    <!-- #endif -->
  </view>
</template>
<style scoped>
.entry-screen {
  max-width: 1024px;
  padding: 28px 24px 48px;
}
.entry-brand {
  font-size: 25px;
  font-weight: 750;
  color: #173f35;
  margin-bottom: 28px;
  letter-spacing: -1px;
}
.entry-sheet {
  display: grid;
  grid-template-columns: minmax(0, 0.86fr) minmax(0, 1.14fr);
  border-radius: 20px;
  overflow: hidden;
  background: #fff;
}
.entry-intro {
  background: #173f35;
  color: #fff;
  padding: 40px 32px;
  display: flex;
  flex-direction: column;
}
.entry-title {
  font-size: clamp(28px, 3.4vw, 42px);
  font-weight: 750;
  line-height: 1.3;
  margin: 16px 0 24px;
  letter-spacing: -1px;
}
.entry-intro .entry-description {
  color: #dce8df;
}
.entry-description {
  color: #53615a;
  font-size: 15px;
  line-height: 1.7;
}
.entry-footnote {
  margin-top: auto;
  padding-top: 36px;
  line-height: 1.65;
  font-size: 14px;
  color: #dce8df;
}
.entry-content {
  padding: 32px;
}
.entry-content .section-title {
  margin: 0;
  font-size: 20px;
}
.entry-consent {
  flex-wrap: wrap;
  justify-content: flex-start;
  gap: 8px;
  font-size: 14px;
  margin: 12px 0;
}
.entry-consent .tap {
  font-size: 14px;
}
.entry-demo {
  border-top: 1px solid #e2eae4;
  padding-top: 22px;
}
.entry-demo .entry-description {
  margin-top: 8px;
}
.entry-accounts {
  display: grid;
  gap: 12px;
  margin: 14px 0;
}
.entry-accounts button,
.entry-wechat button {
  width: 100%;
  min-height: 46px;
  line-height: 46px;
  font-size: 15px;
}
.entry-unavailable .entry-description {
  color: #58675f;
  font-size: 13px;
}
.entry-wechat {
  margin-top: 16px;
}
.entry-local-form {
  display: grid;
  gap: 12px;
  margin-bottom: 28px;
}
.entry-local-form input {
  background: #f4f7f4;
  border: 1px solid #dbe6dd;
  border-radius: 10px;
  font-size: 16px;
  padding: 14px;
  height: 52px;
  min-height: 52px;
}
.entry-password-switch {
  margin-bottom: 18px;
}
.entry-wechat .section-title {
  margin: 0 0 10px;
}
.entry-wechat button {
  margin-top: 16px;
}
.entry-current {
  background: #e9efe9;
  padding: 12px;
  margin-bottom: 24px;
  flex-wrap: wrap;
}
/* #ifdef H5 */
.entry-action {
  display: block;
  box-sizing: border-box;
  width: 100%;
  min-height: 46px;
  padding: 0 12px;
  border: 0;
  border-radius: 10px;
  font: inherit;
  font-size: 15px;
  line-height: 46px;
  cursor: pointer;
}
.entry-action:disabled {
  cursor: default;
  opacity: 0.55;
}
.entry-action:focus-visible {
  outline: 3px solid #173f35;
  outline-offset: 3px;
}
.entry-logout {
  width: auto;
  font-size: 14px;
}
/* #endif */
.entry-workbench {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 28px;
  padding: 28px 0 0;
}
.entry-workbench-title {
  font-size: 16px;
  font-weight: 650;
  margin-bottom: 6px;
}
.entry-workbench-link {
  color: #173f35;
  font-size: 15px;
  font-weight: 650;
  white-space: nowrap;
  text-decoration: none;
  padding: 12px 0;
}
@media (max-width: 720px) {
  .entry-screen {
    padding: 20px 20px 32px;
  }
  .entry-brand {
    margin-bottom: 20px;
    font-size: 23px;
  }
  .entry-sheet {
    grid-template-columns: 1fr;
  }
  .entry-intro {
    padding: 20px;
  }
  .entry-title {
    margin: 0 0 12px;
    font-size: 28px;
  }
  .entry-footnote {
    padding-top: 12px;
    font-size: 13px;
  }
  .entry-content {
    padding: 20px;
  }
  .entry-workbench {
    flex-direction: column;
    align-items: flex-start;
    gap: 6px;
  }
}
</style>
