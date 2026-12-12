<script setup lang="ts">
import { onBeforeUnmount, ref } from 'vue';
import { api, body, notifyError } from '../api';
import { useSession } from '../stores/session';
import { ElMessage } from 'element-plus';
const oldPassword = ref(''),
  password = ref(''),
  busy = ref(false),
  store = useSession();
function clearPasswords() {
  oldPassword.value = password.value = '';
}
onBeforeUnmount(clearPasswords);
async function save() {
  if (busy.value) return;
  if (password.value.length < 12 || password.value.length > 128) {
    notifyError(new Error('新密码须为12至128个字符'));
    return;
  }
  if (oldPassword.value === password.value) {
    notifyError(new Error('新密码不能与原密码相同'));
    return;
  }
  busy.value = true;
  try {
    await api('/auth/password', {
      method: 'POST',
      body: body({ oldPassword: oldPassword.value, password: password.value }),
    });
    clearPasswords();
    store.set(null);
    ElMessage.success('密码已更新，请重新登录');
  } catch (e) {
    notifyError(e);
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <div class="page-heading">
    <div>
      <h2>修改密码</h2>
      <p class="muted">更新后所有旧会话立即失效，请使用新密码重新登录。</p>
    </div>
  </div>
  <div class="panel" style="max-width: 500px">
    <p v-if="store.session?.mustChangePassword" class="status-note">
      原密码为刚才登录所用的初始密码。完成修改后，即可登录并使用已授权的工作菜单。
    </p>
    <el-form label-position="top" @submit.prevent="save">
      <el-form-item label="原密码">
        <el-input
          v-model="oldPassword"
          autocomplete="current-password"
          type="password"
          show-password
        />
      </el-form-item>
      <el-form-item label="新密码（12至128个字符）">
        <el-input v-model="password" autocomplete="new-password" type="password" show-password />
      </el-form-item>
      <el-button type="primary" native-type="submit" :loading="busy">更新并重新登录</el-button>
    </el-form>
  </div>
</template>
