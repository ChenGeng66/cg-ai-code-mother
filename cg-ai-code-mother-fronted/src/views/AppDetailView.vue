<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message, Modal } from 'ant-design-vue'
import { getPreviewApi, getSourceApi } from '@/api/app'
import { useAppStore } from '@/stores/app'
import type { AppFile } from '@/types/app'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()

const appId = computed(() => Number(route.params.id))
const activeTab = ref('preview')
const previewHtml = ref('')
const sourceFiles = ref<AppFile[]>([])
const activeFile = ref('index.html')

// 修改
const modifyVisible = ref(false)
const modifyRequirement = ref('')
const modifying = ref(false)

// 重命名
const renameVisible = ref(false)
const newName = ref('')
const renaming = ref(false)

onMounted(() => {
  loadDetail()
})

async function loadDetail() {
  const detail = await appStore.fetchDetail(appId.value)
  if (detail) {
    newName.value = detail.appName
  }
  const preview = await getPreviewApi(appId.value)
  previewHtml.value = preview.html
  sourceFiles.value = await getSourceApi(appId.value)
}

const fileNames = computed(() => sourceFiles.value.map((f) => f.path))
const currentSource = computed(() => sourceFiles.value.find((f) => f.path === activeFile.value)?.content || '')

async function handleModify() {
  if (!modifyRequirement.value.trim()) {
    message.warning('请输入修改需求')
    return
  }
  modifying.value = true
  const ok = await appStore.modify(appId.value, modifyRequirement.value.trim())
  modifying.value = false
  if (ok) {
    modifyVisible.value = false
    modifyRequirement.value = ''
    activeTab.value = 'preview'
    await loadDetail()
  }
}

async function handleRename() {
  if (!newName.value.trim()) {
    message.warning('应用名称不能为空')
    return
  }
  renaming.value = true
  try {
    await appStore.rename(appId.value, newName.value.trim())
    renameVisible.value = false
    await appStore.fetchDetail(appId.value)
  } finally {
    renaming.value = false
  }
}

function handleDelete() {
  Modal.confirm({
    title: '确认删除应用',
    content: '删除后无法恢复，确认继续？',
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    async onOk() {
      await appStore.remove(appId.value)
      router.push('/app/list')
    },
  })
}
</script>

<template>
  <div class="detail-page">
    <a-card class="detail-card">
      <template #title>
        <span>{{ appStore.current?.appName || '应用详情' }}</span>
        <a-tag v-if="appStore.current" class="mode-tag" color="blue">
          {{ appStore.current.generateMode === 'single' ? '单文件' : '多文件' }}
        </a-tag>
      </template>
      <template #extra>
        <a-space>
          <a-button @click="renameVisible = true">重命名</a-button>
          <a-button @click="modifyVisible = true">继续修改</a-button>
          <a-button danger @click="handleDelete">删除</a-button>
        </a-space>
      </template>

      <a-spin :spinning="appStore.detailLoading">
        <a-tabs v-model:activeKey="activeTab">
          <a-tab-pane key="preview" tab="预览">
            <div class="preview-wrap">
              <iframe
                :srcdoc="previewHtml"
                sandbox="allow-scripts"
                class="preview-frame"
                title="应用预览"
              />
            </div>
          </a-tab-pane>
          <a-tab-pane key="source" tab="源码">
            <a-tabs v-model:activeKey="activeFile" v-if="fileNames.length">
              <a-tab-pane v-for="name in fileNames" :key="name" :tab="name">
                <pre class="code-block"><code>{{ currentSource }}</code></pre>
              </a-tab-pane>
            </a-tabs>
            <a-empty v-else description="暂无源码" />
          </a-tab-pane>
        </a-tabs>
      </a-spin>
    </a-card>

    <!-- 继续修改弹窗 -->
    <a-modal
      v-model:open="modifyVisible"
      title="继续修改"
      :confirm-loading="modifying"
      ok-text="生成"
      cancel-text="取消"
      @ok="handleModify"
    >
      <a-alert
        type="warning"
        message="将基于当前代码重新生成，并覆盖现有版本。生成失败时原代码保持不变。"
        show-icon
        class="modify-hint"
      />
      <a-textarea
        v-model:value="modifyRequirement"
        :rows="4"
        :maxlength="2000"
        show-count
        placeholder="例如：把主题改成深色，并添加一个夜间模式切换按钮"
      />
    </a-modal>

    <!-- 重命名弹窗 -->
    <a-modal
      v-model:open="renameVisible"
      title="重命名应用"
      :confirm-loading="renaming"
      ok-text="保存"
      cancel-text="取消"
      @ok="handleRename"
    >
      <a-input v-model:value="newName" :maxlength="128" placeholder="请输入应用名称" />
    </a-modal>
  </div>
</template>

<style scoped>
.detail-page {
  padding: 4px 0 20px;
}

.detail-card {
  max-width: 1100px;
  margin: 0 auto;
  border: 1px solid var(--line);
  border-radius: 20px;
  box-shadow: 0 10px 28px rgba(166, 112, 35, 0.08);
}

.mode-tag {
  margin-left: 12px;
}

.preview-wrap {
  overflow: hidden;
  border: 1px solid #f1e1c2;
  border-radius: 14px;
  background: #fffdf7;
}

.preview-frame {
  display: block;
  width: 100%;
  height: 560px;
  border: none;
}

.code-block {
  max-height: 560px;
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

.modify-hint {
  margin-bottom: 12px;
}
</style>
