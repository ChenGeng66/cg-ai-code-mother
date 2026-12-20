<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message, type FormInstance } from 'ant-design-vue'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const userStore = useUserStore()

const formRef = ref<FormInstance>()
const loading = ref(false)
const formState = reactive({
  userAccount: '',
  userPassword: '',
  checkPassword: '',
})

const rules = {
  userAccount: [
    { required: true, message: '请输入账号', trigger: 'blur' },
    {
      pattern: /^[A-Za-z0-9_]{4,32}$/,
      message: '账号须为 4~32 位字母、数字或下划线',
      trigger: 'blur',
    },
  ],
  userPassword: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, max: 32, message: '密码须为 8~32 位', trigger: 'blur' },
  ],
  checkPassword: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: async (_rule: unknown, value: string) => {
        if (!value) {
          return Promise.reject(new Error('请再次输入密码'))
        }
        if (value !== formState.userPassword) {
          return Promise.reject(new Error('两次输入的密码不一致'))
        }
        return Promise.resolve()
      },
      trigger: 'blur',
    },
  ],
}

async function handleSubmit() {
  try {
    await formRef.value?.validate()
    await handleFinish()
  } catch {
    // 表单校验未通过，错误信息由表单展示
  }
}

async function handleFinish() {
  loading.value = true
  try {
    await userStore.register({ ...formState })
    message.success('注册成功，请登录')
    await router.push({ path: '/login', query: { account: formState.userAccount } })
  } catch {
    // 错误已由请求拦截器统一提示
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <a-card class="auth-card" :bordered="false">
      <a-typography-title :level="3" class="auth-title">注册</a-typography-title>
      <a-typography-paragraph type="secondary" class="auth-subtitle">
        账号 4~32 位字母/数字/下划线，密码 8~32 位
      </a-typography-paragraph>
      <a-form
        ref="formRef"
        :model="formState"
        :rules="rules"
        layout="vertical"
        @finish="handleFinish"
      >
        <a-form-item label="账号" name="userAccount">
          <a-input
            v-model:value="formState.userAccount"
            placeholder="请输入账号"
            allow-clear
            @press-enter="handleSubmit"
          />
        </a-form-item>
        <a-form-item label="密码" name="userPassword">
          <a-input-password
            v-model:value="formState.userPassword"
            placeholder="请输入密码（8~32 位）"
            @press-enter="handleSubmit"
          />
        </a-form-item>
        <a-form-item label="确认密码" name="checkPassword">
          <a-input-password
            v-model:value="formState.checkPassword"
            placeholder="请再次输入密码"
            @press-enter="handleSubmit"
          />
        </a-form-item>
        <a-button type="primary" html-type="submit" block :loading="loading">注册</a-button>
      </a-form>
      <div class="auth-footer">
        已有账号？<router-link to="/login">去登录</router-link>
      </div>
    </a-card>
  </div>
</template>

<style scoped>
.auth-page {
  display: flex;
  justify-content: center;
  padding: 24px 0;
}

.auth-card {
  width: 100%;
  max-width: 420px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.06);
}

.auth-title {
  margin-bottom: 4px;
  text-align: center;
}

.auth-subtitle {
  text-align: center;
  margin-bottom: 24px;
}

.auth-footer {
  margin-top: 16px;
  text-align: center;
  color: #666;
}
</style>
