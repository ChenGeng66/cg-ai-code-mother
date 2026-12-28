<script setup lang="ts">
import { ref } from 'vue'
import { message } from 'ant-design-vue'
import AppCover from '@/components/AppCover.vue'
import AppIcon from '@/components/AppIcon.vue'
import { removeAppCoverApi, uploadAppCoverApi } from '@/api/app'

/**
 * 应用封面编辑区：上传本地图片作为封面 / 恢复默认统一插画封面。
 * 所有者与管理员共用；上传与移除即时生效。
 */
const props = withDefaults(
  defineProps<{
    appId: number
    name?: string | null
    cover?: string | null
  }>(),
  { name: '', cover: '' },
)

const emit = defineEmits<{
  (e: 'update:cover', value: string | null): void
}>()

const MAX_SIZE = 2 * 1024 * 1024
const ALLOWED_TYPES = ['image/jpeg', 'image/png', 'image/webp', 'image/gif']

const fileInput = ref<HTMLInputElement | null>(null)
const uploading = ref(false)
const removing = ref(false)

function pickFile() {
  if (uploading.value || removing.value) return
  fileInput.value?.click()
}

async function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (!ALLOWED_TYPES.includes(file.type)) {
    message.warning('仅支持 jpg/jpeg/png/webp/gif 格式的图片')
    return
  }
  if (file.size > MAX_SIZE) {
    message.warning('封面图片不能超过 2MB')
    return
  }
  uploading.value = true
  try {
    const url = await uploadAppCoverApi(props.appId, file)
    emit('update:cover', url)
    message.success('封面已上传')
  } catch {
    // 请求层已统一提示错误
  } finally {
    uploading.value = false
  }
}

async function handleReset() {
  if (!props.cover || uploading.value || removing.value) return
  removing.value = true
  try {
    await removeAppCoverApi(props.appId)
    emit('update:cover', null)
    message.success('已恢复默认插画封面')
  } catch {
    // 请求层已统一提示错误
  } finally {
    removing.value = false
  }
}
</script>

<template>
  <div class="cover-editor">
    <AppCover variant="edit" :name="name || ''" :cover="cover || ''">
      <span class="edit-cover-label">封面预览</span>
      <span v-if="uploading" class="cover-editor-mask">
        <span class="mini-spinner"></span>正在上传封面…
      </span>
    </AppCover>
    <div class="cover-editor-bar">
      <button type="button" class="btn btn-primary btn-sm" :disabled="uploading || removing" @click="pickFile">
        <span v-if="uploading" class="mini-spinner"></span>
        <AppIcon v-else name="upload" />
        {{ uploading ? '上传中…' : '上传封面' }}
      </button>
      <button
        type="button"
        class="btn btn-ghost btn-sm"
        :disabled="uploading || removing || !cover"
        @click="handleReset"
      >
        <AppIcon name="refresh" />恢复默认插画
      </button>
      <input
        ref="fileInput"
        class="sr-only"
        type="file"
        accept="image/jpeg,image/png,image/webp,image/gif"
        aria-label="上传封面图片"
        @change="onFileChange"
      />
      <span class="cover-editor-hint">
        从本地选取一张图片作为封面，支持 jpg / png / webp / gif，不超过 2MB；不上传时显示统一的小站插画封面。
      </span>
    </div>
  </div>
</template>
