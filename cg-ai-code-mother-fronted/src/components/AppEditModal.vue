<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import AppCoverEditor from '@/components/AppCoverEditor.vue'
import AppIcon from '@/components/AppIcon.vue'
import { updateAdminAppApi, updatePlatformAppApi } from '@/api/app'
import { useUserStore } from '@/stores/user'
import type { PlatformApp } from '@/types/app'

/**
 * 应用信息编辑弹窗：在应用详情弹窗 / 应用详情页内直接修改，不再跳转独立编辑页。
 * 普通用户：改 appName + 上传/恢复默认封面；管理员：改 appName / priority + 上传/恢复默认封面。
 */
const props = defineProps<{
  open: boolean
  app: PlatformApp | null
}>()

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void
  (e: 'saved', value: PlatformApp): void
}>()

const userStore = useUserStore()
const isAdmin = computed(() => userStore.isAdmin)
const saving = ref(false)

const form = reactive({
  appName: '',
  cover: '',
  priority: 0,
})

const visible = computed({
  get: () => props.open,
  set: (value: boolean) => emit('update:open', value),
})

function resetForm() {
  if (!props.app) return
  form.appName = props.app.appName || ''
  form.cover = props.app.cover || ''
  form.priority = props.app.priority || 0
}

watch(
  () => props.open,
  (open) => {
    if (open) resetForm()
  },
  { immediate: true },
)

/** 封面即时生效（上传/恢复默认后立即写库）：同步本地状态并通知父页面刷新 */
function onCoverChange(cover: string | null) {
  form.cover = cover || ''
  if (props.app) {
    emit('saved', { ...props.app, cover: cover })
  }
}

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
  if (saving.value || !props.app) return
  const appId = props.app.id
  const appName = form.appName.trim()
  if (!appName) {
    message.warning('应用名称不能为空')
    return
  }
  if (appName.length > 256) {
    message.warning('应用名称不能超过 256 个字符')
    return
  }
  if (isAdmin.value && (!Number.isInteger(form.priority) || form.priority < 0)) {
    message.warning('优先级必须是大于等于 0 的整数')
    return
  }
  if (isAdmin.value && form.priority > 0 && props.app.deployStatus !== 'DEPLOYED') {
    message.warning('设为精选前应用必须已部署上线；取消精选可设为 0')
    return
  }
  saving.value = true
  try {
    const cover = form.cover.trim() || null
    if (isAdmin.value) {
      // 封面已通过上传/恢复默认接口即时生效，这里只提交名称与优先级
      await updateAdminAppApi(appId, { appName, priority: form.priority })
      emit('saved', { ...props.app, appName, cover, priority: form.priority })
    } else {
      // 普通用户显式只提交名称，避免越权字段进入请求
      await updatePlatformAppApi(appId, { appName })
      emit('saved', { ...props.app, appName, cover })
    }
    message.success('应用信息已保存')
    visible.value = false
  } catch {
    // 请求层已统一提示错误
  } finally {
    saving.value = false
  }
}

function handleCancel() {
  if (saving.value) return
  visible.value = false
}
</script>

<template>
  <a-modal
    v-model:open="visible"
    title="修改应用信息"
    :footer="null"
    width="920px"
    wrap-class-name="app-edit-modal"
    :mask-closable="!saving"
    :closable="!saving"
  >
    <form v-if="app" class="edit-form" novalidate @submit.prevent="handleSubmit">
      <AppCoverEditor
        :app-id="app.id"
        :name="form.appName || app.appName"
        :cover="form.cover"
        @update:cover="onCoverChange"
      />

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
        <button type="submit" class="btn btn-primary btn-sm" :disabled="saving">
          <span v-if="saving" class="mini-spinner"></span>
          <AppIcon v-else name="check" />
          {{ saving ? '保存中…' : '保存修改' }}
        </button>
        <button type="button" class="btn btn-ghost btn-sm" :disabled="saving" @click="handleCancel">
          取消
        </button>
      </div>
    </form>
  </a-modal>
</template>
