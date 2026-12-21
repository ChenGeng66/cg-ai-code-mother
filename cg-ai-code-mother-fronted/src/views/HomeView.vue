<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { createPlatformAppApi } from '@/api/app'
import { useUserStore } from '@/stores/user'
import type { GenerateMode, PlatformApp } from '@/types/app'

const router = useRouter()
const userStore = useUserStore()

const initPrompt = ref('')
const mode = ref<GenerateMode>('single')
const creating = ref(false)

async function handleCreate() {
  const prompt = initPrompt.value.trim()
  if (!prompt) {
    message.warning('请先描述你想要的网页')
    return
  }
  if (!userStore.isLogin) {
    message.warning('请先登录')
    router.push({ path: '/login', query: { redirect: '/' } })
    return
  }
  creating.value = true
  try {
    const app = await createPlatformAppApi({
      initPrompt: prompt,
      codeGenType: mode.value,
    }) as PlatformApp
    // 创建即入库，跳对话页；initPrompt 作为第一条消息由对话页首次生成时自动使用
    router.push(`/app/chat/${app.id}`)
  } catch (e) {
    message.error(e instanceof Error ? e.message : '创建应用失败')
  } finally {
    creating.value = false
  }
}
</script>

<template>
  <div class="home-page">
    <a-typography-title :level="2">欢迎使用 AI 代码生成平台</a-typography-title>
    <a-typography-paragraph type="secondary">
      用自然语言描述你想要的网页，AI 会生成原生 HTML/CSS/JS 代码，生成后可实时预览、继续优化。
    </a-typography-paragraph>

    <a-card title="创建新应用" class="create-card">
      <a-form layout="vertical">
        <a-form-item label="描述你的网页">
          <a-textarea
            v-model:value="initPrompt"
            :rows="4"
            :maxlength="2000"
            show-count
            placeholder="例如：做一个待办清单页面，可以添加、勾选和删除任务，界面简洁美观"
            :disabled="creating"
          />
        </a-form-item>
        <a-form-item label="生成模式">
          <a-radio-group v-model:value="mode" :disabled="creating">
            <a-radio-button value="single">单文件 HTML（CSS/JS 内联）</a-radio-button>
            <a-radio-button value="multi">多文件（index.html + style.css + script.js）</a-radio-button>
          </a-radio-group>
        </a-form-item>
        <a-form-item>
          <a-button type="primary" :loading="creating" :disabled="!initPrompt.trim()" @click="handleCreate">
            {{ creating ? '创建中...' : '创建并生成' }}
          </a-button>
        </a-form-item>
      </a-form>
    </a-card>

    <a-space class="home-tags">
      <a-button @click="router.push('/app/list')">我的应用</a-button>
      <a-tag color="blue">Vue 3 组合式 API</a-tag>
      <a-tag color="green">Ant Design Vue</a-tag>
    </a-space>
  </div>
</template>

<style scoped>
.create-card {
  max-width: 760px;
  margin: 16px 0;
}
.home-tags {
  margin-top: 8px;
}
</style>
