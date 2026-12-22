<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message, Modal } from 'ant-design-vue'
import {
  chatToGenCodeApi,
  deployAppApi,
  getDeployStatusApi,
  getMessagesApi,
  getPlatformAppApi,
  getPlatformPreviewApi,
  offlineAppApi,
} from '@/api/app'
import type {
  ChatMessage,
  DeployStatus,
  DeployVO,
  PlatformApp,
  SseCode,
  SseStatus,
} from '@/types/app'

const route = useRoute()
const router = useRouter()
const appId = Number(route.params.id)

const app = ref<PlatformApp | null>(null)
const messages = ref<ChatMessage[]>([])
const input = ref('')
const generating = ref(false)
const stageText = ref('')
const errorText = ref('')

/** 本轮逐字生成的代码，按文件名累积（首次/继续都会重新填充） */
const genFiles = ref<Record<string, string>>({})
const activeTab = ref('code')
const activeFile = ref('index.html')
const fileNames = computed(() => Object.keys(genFiles.value))
const previewHtml = ref('')
const showCode = ref(false)

/* ========== 部署状态（/app/deploy） ========== */
const deployStatus = ref<DeployStatus>('NOT_DEPLOYED')
const deployUrl = ref('')
const deployedTime = ref<string | null>(null)
const deploying = ref(false)
let pollTimer: number | null = null
let pollCount = 0

const deployStatusText = computed(() => {
  switch (deployStatus.value) {
    case 'DEPLOYING':
      return '部署中'
    case 'DEPLOYED':
      return '已部署'
    case 'FAILED':
      return '部署失败'
    default:
      return '未部署'
  }
})
const deployStatusColor = computed(() => {
  switch (deployStatus.value) {
    case 'DEPLOYING':
      return 'processing'
    case 'DEPLOYED':
      return 'success'
    case 'FAILED':
      return 'error'
    default:
      return 'default'
  }
})
const deployActionText = computed(() => {
  if (deployStatus.value === 'DEPLOYED') return '重新部署'
  if (deployStatus.value === 'FAILED') return '重试部署'
  return '部署'
})
/** 已生成代码且不在部署中 / 生成中才可发起部署 */
const canDeploy = computed(
  () => app.value?.generated === 1 && deployStatus.value !== 'DEPLOYING' && !generating.value,
)

const stageMap: Record<string, string> = {
  GENERATING: 'AI 正在生成代码...',
  SAVING: '正在保存代码...',
  RETRY: '校验未通过，正在重新生成...',
}

onMounted(async () => {
  if (!appId || Number.isNaN(appId)) {
    message.error('应用 id 非法')
    router.push('/app/list')
    return
  }
  try {
    const [detail, history] = await Promise.all([
      getPlatformAppApi(appId),
      getMessagesApi(appId),
    ])
    app.value = detail
    messages.value = history
    // 已有代码：拉一次预览，展示最新生成结果
    if (detail.codeGenType) {
      try {
        previewHtml.value = (await getPlatformPreviewApi(appId)).html
      } catch {
        // 尚未生成过代码，预览为空属正常
      }
    }
    // 拉一次部署状态（上次若停在 DEPLOYING 会自动续上轮询）
    await loadDeploy()
  } catch (e) {
    message.error(e instanceof Error ? e.message : '加载应用失败')
  }
})

onUnmounted(() => {
  stopPolling()
})

async function send() {
  const text = input.value.trim()
  if (!text) {
    message.warning('请输入你的需求')
    return
  }
  if (generating.value) {
    message.warning('正在生成中，请稍候')
    return
  }
  generating.value = true
  errorText.value = ''
  stageText.value = stageMap.GENERATING || 'AI 正在生成代码...'
  genFiles.value = {}
  previewHtml.value = ''
  showCode.value = true

  // 立即把用户消息显示在对话区（后端会落库，刷新后以历史为准）
  messages.value.push({
    id: -Date.now(),
    appId,
    role: 'user',
    content: text,
    createTime: new Date().toISOString(),
  })
  input.value = ''

  await chatToGenCodeApi(appId, text, {
    onStatus: (s: SseStatus) => {
      stageText.value = stageMap[s.stage] || s.message
      if (s.stage === 'RETRY') {
        genFiles.value = {} // 重试：清空上一轮不完整代码
      }
    },
    onCode: (code: SseCode) => {
      if (!code.path) return
      genFiles.value = {
        ...genFiles.value,
        [code.path]: (genFiles.value[code.path] || '') + code.text,
      }
      activeFile.value = code.path
      scrollCodeToEnd()
    },
    onResult: async (result) => {
      stageText.value = '生成完成'
      // 成功后重新拉历史（拿到后端落库的 user + assistant 两条，去掉本地临时消息）
      try {
        messages.value = await getMessagesApi(appId)
      } catch {
        /* 保留本地消息 */
      }
      // 拉预览 HTML
      try {
        previewHtml.value = (await getPlatformPreviewApi(appId)).html
      } catch {
        // 预览获取失败不影响生成成功
      }
      // 刷新应用详情：generated 置 1 后部署按钮才可用
      try {
        app.value = await getPlatformAppApi(appId)
      } catch {
        /* 忽略 */
      }
      if (deployStatus.value === 'DEPLOYED') {
        message.success('生成完成：代码已更新，重新部署后线上才会生效')
      } else {
        message.success(result.summary ? `生成完成：${result.summary}` : '生成完成')
      }
    },
    onError: (err) => {
      errorText.value = `生成失败（${err.code}）：${err.message}`
      message.error(errorText.value)
    },
    onDone: () => {
      generating.value = false
    },
  })
}

function scrollCodeToEnd() {
  nextTick(() => {
    const el = document.getElementById('code-pre') as HTMLElement | null
    if (el) el.scrollTop = el.scrollHeight
  })
}

function goBack() {
  router.push('/app/list')
}

/* ========== 部署交互 ========== */

function applyDeploy(vo: DeployVO) {
  deployStatus.value = vo.deployStatus || 'NOT_DEPLOYED'
  deployUrl.value = vo.deployUrl || ''
  deployedTime.value = vo.deployedTime || null
}

async function loadDeploy() {
  try {
    applyDeploy(await getDeployStatusApi(appId))
  } catch {
    // 状态拉取失败不影响页面其它区域
    return
  }
  if (deployStatus.value === 'DEPLOYING') {
    deploying.value = true
    startPolling()
  }
}

function stopPolling() {
  if (pollTimer !== null) {
    window.clearInterval(pollTimer)
    pollTimer = null
  }
}

/** 轮询部署状态：1.5s 一次，直到 DEPLOYED / FAILED，最多 40 次（约 60s） */
function startPolling() {
  stopPolling()
  pollCount = 0
  pollTimer = window.setInterval(async () => {
    pollCount += 1
    try {
      const vo = await getDeployStatusApi(appId)
      applyDeploy(vo)
      if (vo.deployStatus === 'DEPLOYED') {
        stopPolling()
        deploying.value = false
        message.success('部署成功，线上链接已可用')
        return
      }
      if (vo.deployStatus === 'FAILED') {
        stopPolling()
        deploying.value = false
        message.error('部署失败，可点击「重试部署」再试一次')
        return
      }
    } catch {
      // 单次轮询失败继续下一次
    }
    if (pollCount >= 40) {
      stopPolling()
      deploying.value = false
      message.warning('部署仍在进行中，请稍后刷新查看状态')
    }
  }, 1500)
}

async function handleDeploy() {
  if (!canDeploy.value || deploying.value) return
  deploying.value = true
  try {
    const vo = await deployAppApi(appId)
    applyDeploy(vo)
    if (vo.deployStatus === 'DEPLOYING') {
      message.info('正在部署，请稍候...')
      startPolling()
    } else {
      deploying.value = false
      if (vo.deployStatus === 'DEPLOYED') message.success('部署成功')
    }
  } catch {
    // 错误提示已由请求拦截器统一弹出（40011 未生成 / 40902 部署中）
    deploying.value = false
  }
}

function handleOffline() {
  Modal.confirm({
    title: '确认取消部署',
    content: '下线后访问链接立即失效，应用回到未部署状态。确认继续？',
    okText: '下线',
    okType: 'danger',
    cancelText: '取消',
    async onOk() {
      try {
        applyDeploy(await offlineAppApi(appId))
        stopPolling()
        deploying.value = false
        message.success('已下线，访问链接已失效')
      } catch {
        // 错误提示已由请求拦截器统一弹出
      }
    },
  })
}
</script>

<template>
  <div class="chat-page">
    <a-card class="chat-card">
      <template #title>
        <div class="chat-title">
          <a-button type="text" @click="goBack">← 返回</a-button>
          <span>{{ app?.appName || '应用对话' }}</span>
          <a-tag :color="app?.codeGenType === 'multi' ? 'blue' : 'green'">
            {{ app?.codeGenType === 'multi' ? '多文件' : '单文件' }}
          </a-tag>
        </div>
      </template>

      <template #extra>
        <a-space>
          <a-tag :color="deployStatusColor">{{ deployStatusText }}</a-tag>
          <a-button
            v-if="deployStatus === 'DEPLOYED' || deployStatus === 'DEPLOYING'"
            danger
            :disabled="deployStatus === 'DEPLOYING'"
            @click="handleOffline"
          >
            下线
          </a-button>
          <a-tooltip :title="app?.generated === 1 ? undefined : '请先生成代码再部署'">
            <span>
              <a-button
                type="primary"
                :loading="deploying"
                :disabled="!canDeploy"
                @click="handleDeploy"
              >
                {{ deploying ? '部署中...' : deployActionText }}
              </a-button>
            </span>
          </a-tooltip>
        </a-space>
      </template>

      <!-- 部署信息条 -->
      <div v-if="deployStatus === 'DEPLOYED' && deployUrl" class="deploy-bar">
        <a-tag color="success">已部署</a-tag>
        <span class="deploy-label">线上地址：</span>
        <a :href="deployUrl" target="_blank" rel="noopener noreferrer" class="deploy-link">
          {{ deployUrl }}
        </a>
      </div>
      <a-alert
        v-else-if="deployStatus === 'FAILED'"
        type="error"
        show-icon
        class="deploy-alert"
        message="部署失败：可点击「重试部署」重新发布"
      />

      <div class="chat-body">
        <!-- 左：对话区 -->
        <div class="chat-left">
          <div class="message-list">
            <div v-if="!messages.length" class="empty-hint">
              输入你的需求，AI 将为你生成网站。首次生成会自动使用创建时的初始提示词。
            </div>
            <div
              v-for="msg in messages"
              :key="msg.id"
              class="message-item"
              :class="msg.role"
            >
              <div class="message-role">{{ msg.role === 'user' ? '我' : 'AI' }}</div>
              <div class="message-content">{{ msg.content }}</div>
            </div>
          </div>

          <div class="composer">
            <a-textarea
              v-model:value="input"
              :rows="3"
              :maxlength="2000"
              show-count
              placeholder="描述你想要生成或修改的网站，例如：加一个深色模式切换按钮"
              :disabled="generating"
              @press-enter="send"
            />
            <div class="composer-actions">
              <span class="stage-text">{{ stageText }}</span>
              <a-button type="primary" :loading="generating" :disabled="!input.trim()" @click="send">
                {{ generating ? '生成中...' : '发送' }}
              </a-button>
            </div>
            <a-alert v-if="errorText" type="error" :message="errorText" show-icon class="gen-error" />
          </div>
        </div>

        <!-- 右：代码 + 预览 -->
        <div class="chat-right">
          <a-tabs v-model:activeKey="activeTab">
            <a-tab-pane key="code" tab="代码">
              <div class="code-status">
                <a-spin v-if="generating" size="small" />
                <span>{{ stageText }}</span>
              </div>
              <a-tabs v-if="fileNames.length" v-model:activeKey="activeFile" size="small">
                <a-tab-pane v-for="name in fileNames" :key="name" :tab="name">
                  <pre id="code-pre" class="code-block"><code>{{ genFiles[name] }}</code></pre>
                </a-tab-pane>
              </a-tabs>
              <div v-else class="code-placeholder">代码将在这里逐字显示...</div>
            </a-tab-pane>
            <a-tab-pane key="preview" tab="预览">
              <div v-if="previewHtml" class="preview-wrap">
                <iframe :srcdoc="previewHtml" sandbox="allow-scripts" class="preview-frame" />
              </div>
              <div v-else class="code-placeholder">生成完成后可在此预览效果</div>
            </a-tab-pane>
          </a-tabs>
        </div>
      </div>
    </a-card>
  </div>
</template>

<style scoped>
.chat-page {
  padding: 16px 0;
}
.chat-card {
  min-height: 70vh;
}
.chat-title {
  display: flex;
  align-items: center;
  gap: 12px;
}
.deploy-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
  padding: 8px 12px;
  background: #f6ffed;
  border: 1px solid #b7eb8f;
  border-radius: 6px;
}
.deploy-label {
  color: rgba(0, 0, 0, 0.65);
  font-size: 13px;
}
.deploy-link {
  word-break: break-all;
}
.deploy-alert {
  margin-bottom: 12px;
}
.chat-body {
  display: grid;
  grid-template-columns: minmax(320px, 5fr) minmax(360px, 6fr);
  gap: 16px;
}
.chat-left {
  display: flex;
  flex-direction: column;
  min-height: 60vh;
}
.message-list {
  flex: 1;
  overflow-y: auto;
  max-height: 48vh;
  padding: 12px;
  border: 1px solid #f0f0f0;
  border-radius: 8px;
  background: #fafafa;
}
.empty-hint {
  color: #999;
  text-align: center;
  padding: 32px 12px;
  line-height: 1.6;
}
.message-item {
  margin-bottom: 12px;
  display: flex;
  flex-direction: column;
}
.message-item.user {
  align-items: flex-end;
}
.message-role {
  font-size: 12px;
  color: #999;
  margin-bottom: 4px;
}
.message-content {
  max-width: 85%;
  padding: 8px 12px;
  border-radius: 8px;
  background: #fff;
  border: 1px solid #eee;
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.5;
}
.message-item.user .message-content {
  background: #1677ff;
  color: #fff;
  border-color: #1677ff;
}
.composer {
  margin-top: 12px;
}
.composer-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}
.stage-text {
  color: rgba(0, 0, 0, 0.55);
  font-size: 13px;
}
.gen-error {
  margin-top: 8px;
}
.chat-right {
  min-width: 0;
}
.code-status {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  color: rgba(0, 0, 0, 0.65);
}
.code-block {
  margin: 0;
  padding: 12px;
  background: #1f1f1f;
  color: #d4d4d4;
  border-radius: 6px;
  font-family: 'Fira Code', Consolas, Monaco, monospace;
  font-size: 12px;
  line-height: 1.6;
  max-height: 52vh;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-word;
}
.code-placeholder {
  color: #999;
  font-size: 13px;
  padding: 32px 12px;
  text-align: center;
}
.preview-wrap {
  border: 1px solid #f0f0f0;
  border-radius: 6px;
  overflow: hidden;
}
.preview-frame {
  width: 100%;
  height: 52vh;
  border: none;
  background: #fff;
}
@media (max-width: 900px) {
  .chat-body {
    grid-template-columns: 1fr;
  }
}
</style>
