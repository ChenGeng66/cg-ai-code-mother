<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'
import type { GenerateMode } from '@/types/app'

const router = useRouter()
const appStore = useAppStore()
const userStore = useUserStore()

const requirement = ref('')
const mode = ref<GenerateMode>('single')
const activeFile = ref('index.html')

const fileNames = computed(() => Object.keys(appStore.genFiles))
const stageText = computed(() => {
  const map: Record<string, string> = {
    GENERATING: 'AI 正在生成代码...',
    VALIDATING: '正在校验生成结果...',
    SAVING: '正在保存代码...',
    RETRY: '校验未通过，正在重新生成...',
  }
  return map[appStore.genStage] || appStore.genMessage
})

async function handleGenerate() {
  if (!requirement.value.trim()) {
    message.warning('请先输入你的需求')
    return
  }
  if (!userStore.isLogin) {
    message.warning('请先登录')
    router.push({ path: '/login', query: { redirect: '/app/generate' } })
    return
  }
  const appId = await appStore.generate(requirement.value.trim(), mode.value)
  if (appId) {
    router.push(`/app/${appId}`)
  }
}
</script>

<template>
  <div class="generate-page">
    <a-card title="AI 应用生成" class="gen-card">
      <a-typography-paragraph type="secondary">
        用自然语言描述你想要的网页，AI 会生成原生 HTML/CSS/JS 代码并自动保存。
      </a-typography-paragraph>

      <a-form layout="vertical">
        <a-form-item label="需求描述">
          <a-textarea
            v-model:value="requirement"
            :rows="4"
            :maxlength="2000"
            show-count
            placeholder="例如：做一个待办清单页面，可以添加、勾选和删除任务，界面简洁美观"
            :disabled="appStore.generating"
          />
        </a-form-item>
        <a-form-item label="生成模式">
          <a-radio-group v-model:value="mode" :disabled="appStore.generating">
            <a-radio-button value="single">单文件 HTML（CSS/JS 内联）</a-radio-button>
            <a-radio-button value="multi">多文件（index.html + style.css + script.js）</a-radio-button>
          </a-radio-group>
        </a-form-item>
        <a-form-item>
          <a-button
            type="primary"
            :loading="appStore.generating"
            :disabled="!requirement.trim()"
            @click="handleGenerate"
          >
            {{ appStore.generating ? '生成中...' : '生成应用' }}
          </a-button>
        </a-form-item>
      </a-form>

      <div v-if="appStore.generating || appStore.hasGenFiles" class="code-area">
        <div class="code-status">
          <a-spin v-if="appStore.generating" size="small" />
          <span>{{ stageText }}</span>
        </div>

        <a-alert
          v-if="appStore.genError"
          type="error"
          :message="appStore.genError"
          show-icon
          class="gen-error"
        />

        <a-tabs v-model:activeKey="activeFile" v-if="fileNames.length">
          <a-tab-pane v-for="name in fileNames" :key="name" :tab="name">
            <pre class="code-block"><code>{{ appStore.genFiles[name] }}</code></pre>
          </a-tab-pane>
        </a-tabs>
        <div v-else class="code-placeholder">等待 AI 输出代码...</div>
      </div>
    </a-card>
  </div>
</template>

<style scoped>
.generate-page {
  padding: 24px 0;
}

.gen-card {
  max-width: 960px;
  margin: 0 auto;
}

.code-area {
  margin-top: 16px;
  border: 1px solid #f0f0f0;
  border-radius: 8px;
  padding: 16px;
  background: #fafafa;
}

.code-status {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  color: rgba(0, 0, 0, 0.65);
}

.gen-error {
  margin-bottom: 12px;
}

.code-block {
  margin: 0;
  padding: 16px;
  background: #1f1f1f;
  color: #d4d4d4;
  border-radius: 6px;
  font-family: 'Fira Code', Consolas, Monaco, monospace;
  font-size: 13px;
  line-height: 1.6;
  max-height: 460px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-word;
}

.code-placeholder {
  color: #999;
  font-size: 13px;
  padding: 24px;
  text-align: center;
}
</style>
