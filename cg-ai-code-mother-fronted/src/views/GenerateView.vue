<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const appStore = useAppStore()
const userStore = useUserStore()

const requirement = ref('')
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
  // 用户无需选择技术实现，新应用统一生成单文件 HTML
  const appId = await appStore.generate(requirement.value.trim(), 'single')
  if (appId) {
    router.push(`/app/${appId}`)
  }
}
</script>

<template>
  <div class="generate-page">
    <a-card title="AI 应用生成" class="gen-card">
      <a-typography-paragraph type="secondary">
        用自然语言描述你想要的网页，AI 会自动生成完整网站并保存，无需选择代码组织方式。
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
  padding: 12px 0 20px;
}

.gen-card {
  max-width: 960px;
  margin: 0 auto;
  border: 1px solid var(--line);
  border-radius: 20px;
  box-shadow: 0 10px 28px rgba(166, 112, 35, 0.08);
}

.code-area {
  margin-top: 16px;
  padding: 16px;
  border: 1px solid var(--line);
  border-radius: 14px;
  background: #fff8e6;
}

.code-status {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  color: var(--cocoa-700);
}

.gen-error {
  margin-bottom: 12px;
}

.code-block {
  max-height: 460px;
  margin: 0;
  padding: 16px;
  overflow: auto;
  border: 1px solid #f0e0c0;
  border-radius: 12px;
  background: #fffdf7;
  color: #3f2e18;
  font-family: var(--font-mono);
  font-size: 13px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}

.code-placeholder {
  padding: 24px;
  color: #a6906c;
  font-size: 13px;
  text-align: center;
}
</style>
