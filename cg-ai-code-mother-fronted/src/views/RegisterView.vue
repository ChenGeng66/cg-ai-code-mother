<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import AppIcon from '@/components/AppIcon.vue'
import mascotImg from '@/assets/mascot.jpg'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const userStore = useUserStore()

const loading = ref(false)
const formState = reactive({
  userAccount: '',
  userPassword: '',
  checkPassword: '',
})

type FieldKey = 'userAccount' | 'userPassword' | 'checkPassword'
const errors = reactive<Record<FieldKey, string>>({
  userAccount: '',
  userPassword: '',
  checkPassword: '',
})
const shakeField = ref<'' | FieldKey>('')
let shakeTimer: ReturnType<typeof setTimeout> | undefined

function shake(field: FieldKey) {
  shakeField.value = ''
  if (shakeTimer) clearTimeout(shakeTimer)
  requestAnimationFrame(() => {
    shakeField.value = field
    shakeTimer = setTimeout(() => {
      shakeField.value = ''
    }, 420)
  })
}

function validate() {
  errors.userAccount = ''
  errors.userPassword = ''
  errors.checkPassword = ''
  const account = formState.userAccount.trim()
  if (!account) {
    errors.userAccount = '请输入账号'
  } else if (!/^[A-Za-z0-9_]{4,32}$/.test(account)) {
    errors.userAccount = '账号须为 4~32 位字母、数字或下划线'
  }
  if (!formState.userPassword) {
    errors.userPassword = '请输入密码'
  } else if (formState.userPassword.length < 8 || formState.userPassword.length > 32) {
    errors.userPassword = '密码须为 8~32 位'
  }
  if (!formState.checkPassword) {
    errors.checkPassword = '请再次输入密码'
  } else if (formState.checkPassword !== formState.userPassword) {
    errors.checkPassword = '两次输入的密码不一致'
  }
  const first = (Object.keys(errors) as FieldKey[]).find((key) => errors[key])
  if (first) {
    shake(first)
    return false
  }
  return true
}

async function handleSubmit() {
  if (loading.value) return
  if (!validate()) return
  loading.value = true
  try {
    await userStore.register({ ...formState })
    message.success('注册成功，请登录')
    await router.push({ path: '/login', query: { account: formState.userAccount.trim() } })
  } catch {
    // 错误已由请求拦截器统一提示
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-wrap">
    <svg class="doodle float-a c-honey" style="left: 8%; top: 15%; width: 34px" viewBox="0 0 24 24">
      <use href="#i-star" />
    </svg>
    <svg class="doodle float-b c-pink" style="left: 12%; bottom: 16%; width: 26px" viewBox="0 0 24 24">
      <use href="#i-heart" />
    </svg>
    <svg class="doodle float-c c-orange" style="right: 10%; top: 18%; width: 30px" viewBox="0 0 24 24">
      <use href="#i-spark" />
    </svg>
    <svg class="doodle float-a c-blue" style="right: 14%; bottom: 14%; width: 32px" viewBox="0 0 24 24">
      <use href="#i-note" />
    </svg>

    <div class="auth-card auth-card-register sticker">
      <div class="auth-art auth-art-register">
        <div class="auth-scallop"></div>
        <span class="auth-badge blue">欢迎加入</span>
        <div class="auth-art-photo">
          <span class="tape tape-blue"></span>
          <img :src="mascotImg" alt="LULU 欢迎新朋友" />
        </div>
        <div class="auth-bubble">新朋友你好！<br />一起把脑洞变成网站吧～</div>
        <svg
          class="doodle float-b c-pink"
          style="left: 10%; top: 12%; width: 28px; color: #ff9db2"
          viewBox="0 0 24 24"
        >
          <use href="#i-heart" />
        </svg>
        <svg
          class="doodle float-c c-blue"
          style="right: 10%; bottom: 10%; width: 28px; color: #8dc4ff"
          viewBox="0 0 24 24"
        >
          <use href="#i-note" />
        </svg>
      </div>

      <div class="auth-form">
        <h1 class="auth-title">注册</h1>
        <p class="auth-sub">创建账号，把脑子里的好点子都做出来</p>

        <form novalidate @submit.prevent="handleSubmit">
          <label class="field" :class="{ shake: shakeField === 'userAccount' }">
            <span class="field-label">账号</span>
            <span class="input-wrap">
              <AppIcon name="user" class="input-icon" />
              <input
                v-model="formState.userAccount"
                class="input"
                type="text"
                placeholder="4~32 位字母、数字或下划线"
                autocomplete="username"
                @input="errors.userAccount = ''"
              />
            </span>
            <span v-if="errors.userAccount" class="field-hint is-error">{{ errors.userAccount }}</span>
          </label>
          <label class="field" :class="{ shake: shakeField === 'userPassword' }">
            <span class="field-label">密码</span>
            <span class="input-wrap">
              <AppIcon name="lock" class="input-icon" />
              <input
                v-model="formState.userPassword"
                class="input"
                type="password"
                placeholder="8~32 位密码"
                autocomplete="new-password"
                @input="errors.userPassword = ''"
              />
            </span>
            <span v-if="errors.userPassword" class="field-hint is-error">{{ errors.userPassword }}</span>
          </label>
          <label class="field" :class="{ shake: shakeField === 'checkPassword' }">
            <span class="field-label">确认密码</span>
            <span class="input-wrap">
              <AppIcon name="check" class="input-icon" />
              <input
                v-model="formState.checkPassword"
                class="input"
                type="password"
                placeholder="再输入一次密码"
                autocomplete="new-password"
                @input="errors.checkPassword = ''"
              />
            </span>
            <span v-if="errors.checkPassword" class="field-hint is-error">{{ errors.checkPassword }}</span>
          </label>
          <p class="field-hint">注册即代表同意做个友善又可爱的创作者</p>
          <button class="btn btn-primary btn-lg btn-block" type="submit" :disabled="loading">
            <template v-if="loading">
              <span class="mini-spinner"></span>正在注册…
            </template>
            <template v-else>
              注册，开启创作<AppIcon name="arrow-r" />
            </template>
          </button>
        </form>

        <p class="auth-switch">
          已经有账号了？<button class="link-btn" type="button" @click="router.push('/login')">
            直接登录
          </button>
        </p>
      </div>
    </div>
  </div>
</template>
