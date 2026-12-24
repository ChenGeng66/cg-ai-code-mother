<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import AppCover from '@/components/AppCover.vue'
import AppIcon from '@/components/AppIcon.vue'
import mascotImg from '@/assets/mascot.jpg'
import {
  getAdminAppApi,
  getPlatformAppApi,
  updateAdminAppApi,
  updatePlatformAppApi,
} from '@/api/app'
import { useAppDisplay } from '@/composables/useAppDisplay'
import { useUserStore } from '@/stores/user'
import type { PlatformApp } from '@/types/app'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const { deployText, deployClass } = useAppDisplay()
const appId = Number(route.params.id)
const loading = ref(false)
const saving = ref(false)
const loaded = ref(false)
const app = ref<PlatformApp | null>(null)

const form = reactive({
  appName: '',
  cover: '',
  priority: 0,
})

const isAdmin = computed(() => userStore.isAdmin)
const backPath = computed(() => {
  if (route.query.from === 'chat') return `/app/chat/${appId}`
  return isAdmin.value ? '/admin/app' : `/app/chat/${appId}`
})

const coverPreview = computed(() => {
  if (!app.value) return ''
  return isAdmin.value ? form.cover.trim() : app.value.cover || ''
})

onMounted(async () => {
  if (!appId || Number.isNaN(appId)) {
    message.error('应用 ID 非法')
    router.replace('/')
    return
  }
  loading.value = true
  try {
    const detail = isAdmin.value ? await getAdminAppApi(appId) : await getPlatformAppApi(appId)
    app.value = detail
    form.appName = detail.appName
    form.cover = detail.cover || ''
    form.priority = detail.priority || 0
    loaded.value = true
  } catch {
    // 请求层已统一提示错误
  } finally {
    loading.value = false
  }
})

function stepPriority(delta: number) {
  const current = Number.isInteger(form.priority) ? form.priority : 0
  form.priority = Math.min(99, Math.max(0, current + delta))
}

function onPriorityInput(event: Event) {
  const target = event.target as HTMLInputElement | null
  normalizePriority(target?.value ?? '0')
}

function normalizePriority(value: string) {
  const num = Number(value)
  if (!Number.isFinite(num)) {
    form.priority = 0
    return
  }
  form.priority = Math.min(99, Math.max(0, Math.trunc(num)))
}

async function handleSubmit() {
  if (saving.value) return
  const appName = form.appName.trim()
  if (!appName) {
    message.warning('应用名称不能为空')
    return
  }
  if (appName.length > 256) {
    message.warning('应用名称不能超过 256 个字符')
    return
  }
  if (isAdmin.value && form.cover.trim().length > 512) {
    message.warning('封面 URL 不能超过 512 个字符')
    return
  }
  if (isAdmin.value && (!Number.isInteger(form.priority) || form.priority < 0)) {
    message.warning('优先级必须是大于等于 0 的整数')
    return
  }
  saving.value = true
  try {
    if (isAdmin.value) {
      await updateAdminAppApi(appId, {
        appName,
        cover: form.cover.trim(),
        priority: form.priority,
      })
    } else {
      // 普通用户显式只提交名称，避免越权字段进入请求
      await updatePlatformAppApi(appId, { appName })
    }
    message.success('应用信息已保存')
    router.replace(backPath.value)
  } catch {
    // 请求层已统一提示错误
  } finally {
    saving.value = false
  }
}

function handleCancel() {
  router.replace(backPath.value)
}
</script>

<template>
  <div class="page-narrow page-narrow-sm">
    <div class="page-head">
      <button type="button" class="round-btn" aria-label="返回" @click="handleCancel">
        <AppIcon name="arrow-l" />
      </button>
      <div class="page-head-text">
        <h1 class="page-title">{{ isAdmin ? '编辑应用信息' : '修改应用名称' }}</h1>
        <p class="page-sub">
          {{ isAdmin ? '管理员可修改应用名称、封面与精选优先级' : '普通用户仅可修改自己应用的应用名称' }}
        </p>
      </div>
      <span v-if="app" class="status-tag big" :class="deployClass(app.deployStatus)">
        <i></i>{{ deployText(app.deployStatus) }}
      </span>
    </div>

    <div v-if="loading" class="page-loading">
      <span class="mini-spinner"></span>正在加载应用信息…
    </div>

    <div v-else-if="loaded && app" class="edit-layout">
      <div class="edit-card sticker">
        <span class="tape tape-left"></span>
        <span class="tape tape-right tape-blue"></span>

        <AppCover
          variant="edit"
          :name="form.appName || app.appName"
          :cover="coverPreview"
          :seed="app.id"
        >
          <span class="edit-cover-label">封面预览</span>
        </AppCover>

        <form class="edit-form" novalidate @submit.prevent="handleSubmit">
          <label class="field">
            <span class="field-label">应用名称</span>
            <span class="input-wrap">
              <AppIcon name="edit" class="input-icon" />
              <input
                v-model="form.appName"
                class="input"
                type="text"
                maxlength="256"
                placeholder="请输入应用名称"
                :disabled="saving"
              />
            </span>
            <span class="field-hint">还能输入 {{ 256 - form.appName.length }} 个字符</span>
          </label>

          <template v-if="isAdmin">
            <label class="field">
              <span class="field-label">封面 URL <em class="field-optional">选填</em></span>
              <span class="input-wrap">
                <AppIcon name="globe" class="input-icon" />
                <input
                  v-model="form.cover"
                  class="input"
                  type="url"
                  maxlength="512"
                  placeholder="https://example.com/cover.jpg"
                  :disabled="saving"
                />
              </span>
              <span class="field-hint">留空时使用应用名称首字生成彩色占位封面</span>
            </label>

            <label class="field">
              <span class="field-label">精选优先级 <em class="field-optional">大于 0 即设为精选</em></span>
              <div class="priority-row">
                <button
                  type="button"
                  class="step-btn"
                  aria-label="减少优先级"
                  :disabled="saving"
                  @click="stepPriority(-1)"
                >
                  −
                </button>
                <div class="priority-display">
                  <AppIcon name="star" />
                  <input
                    class="priority-input"
                    type="number"
                    min="0"
                    max="99"
                    step="1"
                    aria-label="精选优先级"
                    :value="form.priority"
                    :disabled="saving"
                    @input="onPriorityInput"
                  />
                </div>
                <button
                  type="button"
                  class="step-btn"
                  aria-label="增加优先级"
                  :disabled="saving"
                  @click="stepPriority(1)"
                >
                  +
                </button>
                <span class="priority-hint">数值越大，精选列表排得越靠前</span>
              </div>
              <span class="field-hint">设为精选前应用必须已部署；取消精选可设为 0</span>
            </label>
          </template>

          <div class="edit-actions">
            <button type="submit" class="btn btn-primary btn-lg" :disabled="saving">
              <span v-if="saving" class="mini-spinner"></span>
              <AppIcon v-else name="check" />
              {{ saving ? '保存中…' : '保存修改' }}
            </button>
            <button type="button" class="btn btn-ghost btn-lg" :disabled="saving" @click="handleCancel">
              取消
            </button>
          </div>
        </form>
      </div>

      <aside class="edit-side">
        <div class="tip-card sticker pink">
          <img :src="mascotImg" alt="LULU 小提示" />
          <b>LULU 小提示</b>
          <p>普通用户只能修改自己应用的名字；管理员还能设置封面和精选优先级，让好作品被更多人看到。</p>
        </div>
      </aside>
    </div>
  </div>
</template>
