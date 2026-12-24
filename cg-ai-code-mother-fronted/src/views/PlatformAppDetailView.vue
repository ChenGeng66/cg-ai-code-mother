<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import AppIcon from '@/components/AppIcon.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import {
  getAdminAppApi,
  getPlatformAppApi,
  getPlatformPreviewApi,
  listFeaturedApi,
} from '@/api/app'
import { useAppDisplay } from '@/composables/useAppDisplay'
import { useUserStore } from '@/stores/user'
import type { PlatformApp } from '@/types/app'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const { formatTime, modeText, deployText, deployClass } = useAppDisplay()
const appId = Number(route.params.id)
const loading = ref(false)
const app = ref<PlatformApp | null>(null)
const previewHtml = ref('')
const previewUrl = ref('')
const previewKey = ref(0)

const isOwner = computed(() => Boolean(userStore.user && app.value?.userId === userStore.user.id))
const canPreview = computed(() => Boolean(previewHtml.value || previewUrl.value))

const ownerName = computed(() => {
  if (isOwner.value) return userStore.user?.userName || userStore.user?.userAccount || '我'
  return `用户 ${app.value?.userId ?? '-'}`
})

const addressText = computed(() => {
  if (previewUrl.value) return previewUrl.value
  if (previewHtml.value) return 'your-app.preview / 实时预览'
  return '等待生成或部署'
})

const noteText = computed(() => {
  if (previewUrl.value) return '这是应用部署后的真实页面效果，已经可以直接分享给朋友啦。'
  if (previewHtml.value) return '这是当前生成的最新效果，部署之后就能把链接分享给朋友啦。'
  return '这个应用还没有可预览的页面，进入对话工作台和 LULU 聊聊吧。'
})

const priority = computed(() => Math.max(0, app.value?.priority ?? 0))

onMounted(async () => {
  if (!appId || Number.isNaN(appId)) {
    message.error('应用 ID 非法')
    router.replace('/')
    return
  }
  loading.value = true
  try {
    if (userStore.isAdmin) {
      app.value = await getAdminAppApi(appId)
    } else {
      // 先查精选列表，避免普通用户查看他人精选应用时触发受限详情接口
      app.value = (await findFeaturedApp(appId)) || (await getPlatformAppApi(appId))
    }
    if (!app.value) throw new Error('应用不存在或无权查看')
    if (app.value.deployUrl && app.value.deployStatus === 'DEPLOYED') {
      previewUrl.value = app.value.deployUrl
    } else if (isOwner.value && app.value.generated === 1) {
      const preview = await getPlatformPreviewApi(appId)
      previewHtml.value = preview.html
    }
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载应用失败')
    router.replace('/')
  } finally {
    loading.value = false
  }
})

async function findFeaturedApp(id: number) {
  let pageNum = 1
  while (true) {
    const result = await listFeaturedApi(undefined, pageNum, 20)
    const found = result.records.find((item) => item.id === id)
    if (found) return found
    if (pageNum * 20 >= result.total || result.records.length === 0) return null
    pageNum += 1
  }
}

function refreshPreview() {
  previewKey.value += 1
  message.success('预览已刷新')
}

async function copyLink() {
  if (!app.value?.deployUrl) return
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(app.value.deployUrl)
    } else {
      const textarea = document.createElement('textarea')
      textarea.value = app.value.deployUrl
      textarea.style.position = 'fixed'
      textarea.style.opacity = '0'
      document.body.appendChild(textarea)
      textarea.select()
      document.execCommand('copy')
      document.body.removeChild(textarea)
    }
    message.success('链接已复制，快去分享给朋友吧')
  } catch {
    message.warning('复制失败，请手动选中链接复制')
  }
}

function enterChat() {
  router.push(`/app/chat/${appId}`)
}

function editApp() {
  router.push(`/app/edit/${appId}`)
}

function goBack() {
  router.push(userStore.isAdmin ? '/admin/app' : '/')
}
</script>

<template>
  <div class="page-narrow">
    <div class="page-head">
      <button type="button" class="round-btn" aria-label="返回" @click="goBack">
        <AppIcon name="arrow-l" />
      </button>
      <div class="page-head-text">
        <h1 class="page-title">应用详情</h1>
      </div>
      <span v-if="app" class="status-tag big" :class="deployClass(app.deployStatus)">
        <i></i>{{ deployText(app.deployStatus) }}
      </span>
    </div>

    <div v-if="loading" class="page-loading">
      <span class="mini-spinner"></span>正在加载应用…
    </div>

    <div v-else-if="app" class="detail-layout">
      <div class="detail-main">
        <div class="browser sticker">
          <div class="browser-bar">
            <div class="browser-dots"><i></i><i></i><i></i></div>
            <div class="address-pill">
              <AppIcon name="globe" />
              {{ addressText }}
            </div>
            <button
              type="button"
              class="browser-refresh"
              :disabled="!canPreview"
              aria-label="刷新预览"
              @click="refreshPreview"
            >
              <AppIcon name="refresh" />
            </button>
          </div>
          <div class="browser-body detail-browser-body">
            <iframe
              v-if="previewHtml"
              :key="previewKey"
              class="preview-frame"
              :srcdoc="previewHtml"
              sandbox="allow-scripts"
              :title="`${app.appName} 预览`"
            />
            <iframe
              v-else-if="previewUrl"
              :key="previewUrl"
              class="preview-frame"
              :src="previewUrl"
              sandbox="allow-scripts"
              :title="`${app.appName} 在线预览`"
            />
            <div v-else class="no-preview">
              <img :src="mascotAvatar" alt="LULU" />
              <h3>{{ app.generated === 1 ? '应用还没部署上线' : '应用还没有生成网站' }}</h3>
              <p>
                {{
                  app.generated === 1
                    ? '部署之后这里就会显示线上效果，还能把链接分享给朋友。'
                    : '进入对话工作台，和 LULU 聊聊你想要什么样的网站吧。'
                }}
              </p>
              <button v-if="isOwner" type="button" class="btn btn-primary btn-sm" @click="enterChat">
                <AppIcon name="msg" />进入对话工作台
              </button>
            </div>
          </div>
        </div>

        <div class="detail-note sticker">
          <img :src="mascotAvatar" alt="" />
          <p><b>LULU 说：</b>{{ noteText }}</p>
          <span class="tape tape-left tape-pink"></span>
        </div>
      </div>

      <aside class="detail-side">
        <div class="info-card sticker">
          <span class="tape"></span>
          <div v-if="priority > 0" class="featured-ribbon solo">
            <AppIcon name="star" />精选应用
          </div>
          <div class="info-head">
            <span class="info-icon"><img :src="mascotAvatar" alt="" /></span>
            <div>
              <h2>{{ app.appName }}</h2>
              <p class="info-owner">所有者：{{ ownerName }}（ID {{ app.userId }}）</p>
            </div>
          </div>
          <p class="info-desc">{{ app.initPrompt || '暂无应用描述' }}</p>

          <dl class="meta-list">
            <div>
              <dt>生成模式</dt>
              <dd>
                <span class="type-pill" :class="app.codeGenType === 'multi' ? 'multi' : 'single'">
                  {{ modeText(app.codeGenType) }}
                </span>
              </dd>
            </div>
            <div>
              <dt>部署状态</dt>
              <dd>
                <span class="status-tag sm" :class="deployClass(app.deployStatus)">
                  <i></i>{{ deployText(app.deployStatus) }}
                </span>
              </dd>
            </div>
            <div>
              <dt>精选优先级</dt>
              <dd class="meta-stars">
                <AppIcon v-for="n in Math.min(priority, 5)" :key="n" name="star" />
                {{ priority }}
              </dd>
            </div>
            <div>
              <dt>创建时间</dt>
              <dd>{{ formatTime(app.createTime) }}</dd>
            </div>
            <div>
              <dt>更新时间</dt>
              <dd>{{ formatTime(app.updateTime || app.editTime) }}</dd>
            </div>
          </dl>

          <div v-if="app.deployUrl && app.deployStatus === 'DEPLOYED'" class="link-box">
            <span class="link-box-label">线上访问地址</span>
            <div class="link-box-row">
              <code>{{ app.deployUrl }}</code>
              <button type="button" class="mini-icon-btn copy-mini" aria-label="复制链接" @click="copyLink">
                <AppIcon name="copy" />
              </button>
            </div>
          </div>

          <div v-if="!isOwner && !userStore.isAdmin" class="permission-note">
            <AppIcon name="info" />
            <span>精选应用仅展示效果，不提供源码与管理操作。</span>
          </div>

          <div class="info-actions">
            <a
              v-if="app.deployUrl && app.deployStatus === 'DEPLOYED'"
              class="btn btn-primary btn-block"
              :href="app.deployUrl"
              target="_blank"
              rel="noopener noreferrer"
            >
              <AppIcon name="globe" />访问线上网站
            </a>
            <button v-if="isOwner" type="button" class="btn btn-ghost btn-block" @click="enterChat">
              <AppIcon name="msg" />进入对话工作台
            </button>
            <button
              v-if="isOwner || userStore.isAdmin"
              type="button"
              class="btn btn-ghost btn-block"
              @click="editApp"
            >
              <AppIcon name="edit" />编辑应用信息
            </button>
            <button type="button" class="btn btn-ghost btn-block" @click="goBack">
              <AppIcon name="arrow-l" />返回{{ userStore.isAdmin ? '应用管理' : '首页' }}
            </button>
          </div>
        </div>
      </aside>
    </div>
  </div>
</template>
