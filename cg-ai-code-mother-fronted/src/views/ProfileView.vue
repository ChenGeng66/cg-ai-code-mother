<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { Upload, message } from 'ant-design-vue'
import type { UploadProps } from 'ant-design-vue'
import { updateUserApi, uploadAvatarApi } from '@/api/user'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()

const saving = ref(false)
const uploading = ref(false)
const formState = reactive({
  userName: userStore.user?.userName ?? '',
  userProfile: userStore.user?.userProfile ?? '',
})

const roleLabel = computed(() =>
  userStore.user?.userRole === 'admin' ? '管理员' : '普通用户',
)

const avatarText = computed(() => {
  const name = userStore.user?.userName || userStore.user?.userAccount || 'U'
  return name.slice(0, 1).toUpperCase()
})

async function handleSave() {
  if (formState.userName.length > 256) {
    message.error('昵称长度不能超过 256')
    return
  }
  if (formState.userProfile.length > 512) {
    message.error('简介长度不能超过 512')
    return
  }
  saving.value = true
  try {
    const updated = await updateUserApi({
      userName: formState.userName,
      userProfile: formState.userProfile,
    })
    userStore.setUser(updated)
    message.success('资料已更新')
  } catch {
    // 错误已由请求拦截器统一提示
  } finally {
    saving.value = false
  }
}

const beforeUpload: UploadProps['beforeUpload'] = (file) => {
  const ext = file.name.split('.').pop()?.toLowerCase() ?? ''
  const allowedExt = ['jpg', 'jpeg', 'png', 'webp', 'gif']
  const allowedMime = ['image/jpeg', 'image/png', 'image/webp', 'image/gif']
  if (!allowedExt.includes(ext) || (file.type && !allowedMime.includes(file.type))) {
    message.error('仅支持 jpg/jpeg/png/webp/gif 格式的图片')
    return Upload.LIST_IGNORE
  }
  if (file.size > 2 * 1024 * 1024) {
    message.error('头像不能超过 2MB')
    return Upload.LIST_IGNORE
  }
  return true
}

const handleUploadAvatar: UploadProps['customRequest'] = async (options) => {
  const file = options.file
  if (!(file instanceof File)) {
    options.onError?.(new Error('无效的文件'))
    return
  }
  uploading.value = true
  try {
    const url = await uploadAvatarApi(file)
    await userStore.fetchCurrent()
    options.onSuccess?.(url)
    message.success('头像上传成功')
  } catch (error) {
    options.onError?.(error instanceof Error ? error : new Error('头像上传失败'))
  } finally {
    uploading.value = false
  }
}
</script>

<template>
  <div class="profile-page">
    <a-card title="个人资料" :bordered="false">
      <div class="profile-head">
        <a-avatar :size="80" :src="userStore.user?.userAvatar || undefined" class="profile-avatar">
          {{ avatarText }}
        </a-avatar>
        <div class="profile-meta">
          <div class="profile-name">
            {{ userStore.user?.userName || userStore.user?.userAccount }}
          </div>
          <a-space>
            <a-tag :color="userStore.user?.userRole === 'admin' ? 'gold' : 'blue'">
              {{ roleLabel }}
            </a-tag>
            <span class="profile-account">账号：{{ userStore.user?.userAccount }}</span>
          </a-space>
          <div class="profile-upload">
            <a-upload
              accept=".jpg,.jpeg,.png,.webp,.gif"
              :show-upload-list="false"
              :before-upload="beforeUpload"
              :custom-request="handleUploadAvatar"
            >
              <a-button size="small" :loading="uploading">上传头像</a-button>
            </a-upload>
            <span class="upload-tip">支持 jpg/jpeg/png/webp/gif，不超过 2MB</span>
          </div>
        </div>
      </div>

      <a-divider />

      <a-form layout="vertical" :model="formState" @finish="handleSave">
        <a-form-item label="账号">
          <a-input :value="userStore.user?.userAccount" disabled />
        </a-form-item>
        <a-form-item label="昵称">
          <a-input
            v-model:value="formState.userName"
            :maxlength="256"
            show-count
            placeholder="请输入昵称"
          />
        </a-form-item>
        <a-form-item label="简介">
          <a-textarea
            v-model:value="formState.userProfile"
            :maxlength="512"
            :rows="4"
            show-count
            placeholder="介绍一下自己"
          />
        </a-form-item>
        <a-button type="primary" html-type="submit" :loading="saving">保存资料</a-button>
      </a-form>
    </a-card>
  </div>
</template>

<style scoped>
.profile-page {
  max-width: 720px;
  margin: 0 auto;
}

.profile-head {
  display: flex;
  align-items: center;
  gap: 24px;
}

.profile-avatar {
  flex-shrink: 0;
  background: #1677ff;
  font-size: 28px;
}

.profile-meta {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.profile-name {
  font-size: 20px;
  font-weight: 600;
}

.profile-account {
  color: #666;
}

.profile-upload {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 4px;
}

.upload-tip {
  color: #999;
  font-size: 12px;
}

@media (max-width: 576px) {
  .profile-head {
    flex-direction: column;
    align-items: flex-start;
  }

  .profile-upload {
    flex-wrap: wrap;
  }
}
</style>
