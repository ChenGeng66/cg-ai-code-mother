<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { Upload, message } from 'ant-design-vue'
import type { UploadProps } from 'ant-design-vue'
import AppIcon from '@/components/AppIcon.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import { updateUserApi, uploadAvatarApi } from '@/api/user'
import { useAppDisplay } from '@/composables/useAppDisplay'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()
const { formatDate } = useAppDisplay()

const saving = ref(false)
const uploading = ref(false)
const formState = reactive({
  userName: userStore.user?.userName ?? '',
  userProfile: userStore.user?.userProfile ?? '',
})

const roleLabel = computed(() =>
  userStore.user?.userRole === 'admin' ? '管理员' : '普通用户',
)

const avatarSrc = computed(() => userStore.user?.userAvatar || mascotAvatar)

async function handleSave() {
  if (saving.value) return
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
    message.success('资料已更新，今天也元气满满！')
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
    message.success('头像上传成功，新头像真好看！')
  } catch (error) {
    options.onError?.(error instanceof Error ? error : new Error('头像上传失败'))
  } finally {
    uploading.value = false
  }
}
</script>

<template>
  <div class="page-narrow">
    <div class="profile-card sticker">
      <div class="profile-banner">
        <span class="tape tape-left"></span>
        <span class="tape tape-right tape-pink"></span>
        <svg class="doodle float-a" style="left: 8%; top: 22%; width: 30px; color: #fff3c4" viewBox="0 0 24 24">
          <use href="#i-star" />
        </svg>
        <svg class="doodle float-b" style="left: 28%; bottom: 18%; width: 24px; color: #fff3c4" viewBox="0 0 24 24">
          <use href="#i-heart" />
        </svg>
        <svg class="doodle float-c" style="right: 9%; top: 24%; width: 32px; color: #fff3c4" viewBox="0 0 24 24">
          <use href="#i-note" />
        </svg>
        <svg class="doodle float-b" style="right: 26%; bottom: 16%; width: 22px; color: #fff3c4" viewBox="0 0 24 24">
          <use href="#i-spark" />
        </svg>
        <span class="banner-word">创作小天地</span>
        <div class="scallop scallop-down cream"></div>
      </div>

      <div class="profile-head">
        <div class="profile-avatar-wrap">
          <div class="profile-avatar">
            <img :src="avatarSrc" :alt="`${userStore.user?.userName || '用户'}的头像`" />
          </div>
          <span class="avatar-sticker"><AppIcon name="spark" /></span>
        </div>
        <div class="profile-meta">
          <div class="profile-name-row">
            <h1>{{ userStore.user?.userName || userStore.user?.userAccount }}</h1>
            <span class="role-tag big" :class="userStore.user?.userRole === 'admin' ? 'gold' : 'blue'">
              {{ roleLabel }}
            </span>
          </div>
          <p class="profile-account">账号：{{ userStore.user?.userAccount }} · 个人主页</p>
          <div class="profile-upload">
            <a-upload
              accept=".jpg,.jpeg,.png,.webp,.gif"
              :show-upload-list="false"
              :before-upload="beforeUpload"
              :custom-request="handleUploadAvatar"
            >
              <button type="button" class="btn btn-primary btn-sm" :disabled="uploading">
                <span v-if="uploading" class="mini-spinner"></span>
                <AppIcon v-else name="upload" />
                {{ uploading ? '上传中…' : '上传头像' }}
              </button>
            </a-upload>
            <span class="upload-tip">支持 jpg / jpeg / png / webp / gif，不超过 2MB</span>
          </div>
        </div>
        <div class="profile-sticker-note">
          <span>今天也要</span><b>开心创作！</b>
        </div>
      </div>

      <div class="profile-body">
        <div class="profile-form-card">
          <h2 class="card-title"><AppIcon name="edit" />基本资料</h2>
          <form novalidate @submit.prevent="handleSave">
            <label class="field">
              <span class="field-label">账号 <em class="field-optional">不可修改</em></span>
              <span class="input-wrap">
                <AppIcon name="lock" class="input-icon" />
                <input class="input" type="text" :value="userStore.user?.userAccount" disabled />
              </span>
            </label>
            <label class="field">
              <span class="field-label">昵称</span>
              <span class="input-wrap">
                <AppIcon name="user" class="input-icon" />
                <input
                  v-model="formState.userName"
                  class="input"
                  type="text"
                  maxlength="256"
                  placeholder="请输入昵称"
                  :disabled="saving"
                />
              </span>
            </label>
            <label class="field">
              <span class="field-label">个人简介</span>
              <textarea
                v-model="formState.userProfile"
                class="textarea"
                rows="4"
                maxlength="512"
                placeholder="介绍一下自己吧"
                :disabled="saving"
              ></textarea>
              <span class="field-hint">最多 512 个字符 · 已输入 {{ formState.userProfile.length }} 个</span>
            </label>
            <button type="submit" class="btn btn-primary btn-lg" :disabled="saving">
              <span v-if="saving" class="mini-spinner"></span>
              <AppIcon v-else name="check" />
              {{ saving ? '保存中…' : '保存资料' }}
            </button>
          </form>
        </div>

        <aside class="profile-side">
          <div class="sticker fact-card">
            <h2 class="card-title"><AppIcon name="star" />账号小档案</h2>
            <ul class="fact-list">
              <li><span>用户 ID</span><b>{{ userStore.user?.id }}</b></li>
              <li>
                <span>角色</span>
                <b :class="userStore.user?.userRole === 'admin' ? 'gold-text' : ''">{{ roleLabel }}</b>
              </li>
              <li><span>账号状态</span><b class="deployed-text">正常</b></li>
              <li><span>加入时间</span><b>{{ formatDate(userStore.user?.createTime) }}</b></li>
            </ul>
            <div class="fact-foot">
              <img :src="avatarSrc" alt="" />
              <span>头像会显示在顶部导航和你的作品旁边</span>
            </div>
          </div>
        </aside>
      </div>
    </div>
  </div>
</template>
