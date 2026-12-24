<script setup lang="ts">
import { onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { useAppStore } from '@/stores/app'

const router = useRouter()
const appStore = useAppStore()

const columns = [
  { title: '应用名称', dataIndex: 'appName', key: 'appName' },
  { title: '模式', dataIndex: 'generateMode', key: 'generateMode', width: 100 },
  { title: '更新时间', dataIndex: 'updateTime', key: 'updateTime', width: 180 },
  { title: '操作', key: 'action', width: 120 },
]

onMounted(() => {
  appStore.fetchList()
})

function goDetail(id: number) {
  router.push(`/app/${id}`)
}

function modeText(mode: string) {
  return mode === 'single' ? '单文件' : '多文件'
}
</script>

<template>
  <div class="app-list-page">
    <a-card title="我的应用" class="list-card">
      <template #extra>
        <a-button type="primary" @click="router.push('/app/generate')">新建应用</a-button>
      </template>

      <a-table
        :columns="columns"
        :data-source="appStore.apps"
        :loading="appStore.listLoading"
        row-key="id"
        :pagination="false"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'appName'">
            <a @click="goDetail(record.id)">{{ record.appName }}</a>
          </template>
          <template v-else-if="column.key === 'generateMode'">
            <a-tag :color="record.generateMode === 'single' ? 'blue' : 'green'">
              {{ modeText(record.generateMode) }}
            </a-tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <a @click="goDetail(record.id)">查看</a>
          </template>
        </template>
      </a-table>

      <a-empty v-if="!appStore.listLoading && appStore.apps.length === 0" description="还没有应用，去生成一个吧" />
    </a-card>
  </div>
</template>

<style scoped>
.app-list-page {
  padding: 12px 0 20px;
}

.list-card {
  max-width: 1100px;
  margin: 0 auto;
  border: 1px solid var(--line);
  border-radius: 20px;
  box-shadow: 0 10px 28px rgba(166, 112, 35, 0.08);
}
</style>
