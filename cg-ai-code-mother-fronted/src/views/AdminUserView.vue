<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import { deleteUserApi, listUsersApi } from '@/api/user'
import type { UserInfo } from '@/types/user'

const loading = ref(false)
const records = ref<UserInfo[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  userRole: undefined as string | undefined,
  pageNum: 1,
  pageSize: 10,
})

const columns = [
  { title: 'ID', dataIndex: 'id', key: 'id', width: 70 },
  { title: '头像', key: 'avatar', width: 80 },
  { title: '账号', dataIndex: 'userAccount', key: 'userAccount' },
  { title: '昵称', dataIndex: 'userName', key: 'userName' },
  { title: '角色', dataIndex: 'userRole', key: 'userRole', width: 110 },
  { title: '创建时间', dataIndex: 'createTime', key: 'createTime', width: 180 },
  { title: '操作', key: 'action', width: 110 },
]

async function fetchUsers() {
  loading.value = true
  try {
    const res = await listUsersApi({
      keyword: query.keyword.trim() || undefined,
      userRole: query.userRole || undefined,
      pageNum: query.pageNum,
      pageSize: query.pageSize,
    })
    records.value = res.records
    total.value = res.total
  } catch {
    // 错误已由请求拦截器统一提示
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  fetchUsers()
}

function handleRoleChange() {
  query.pageNum = 1
  fetchUsers()
}

function handleTableChange(page: { current?: number; pageSize?: number }) {
  if (page.current) {
    query.pageNum = page.current
  }
  if (page.pageSize) {
    query.pageSize = page.pageSize
    query.pageNum = 1
  }
  fetchUsers()
}

async function handleDelete(id: number) {
  try {
    await deleteUserApi(id)
    message.success('删除成功')
    if (records.value.length === 1 && query.pageNum > 1) {
      query.pageNum -= 1
    }
    await fetchUsers()
  } catch {
    // 错误已由请求拦截器统一提示
  }
}

function formatTime(value?: string | null) {
  return value ? value.replace('T', ' ').slice(0, 19) : '-'
}

function avatarText(record: { userName?: string | null; userAccount?: string }) {
  const name = record.userName || record.userAccount || 'U'
  return name.slice(0, 1).toUpperCase()
}

onMounted(fetchUsers)
</script>

<template>
  <a-card title="用户管理" :bordered="false">
    <div class="toolbar">
      <a-input-search
        v-model:value="query.keyword"
        placeholder="搜索账号或昵称"
        allow-clear
        class="search-input"
        @search="handleSearch"
      />
      <a-select
        v-model:value="query.userRole"
        placeholder="角色筛选"
        allow-clear
        class="role-select"
        @change="handleRoleChange"
      >
        <a-select-option value="user">普通用户</a-select-option>
        <a-select-option value="admin">管理员</a-select-option>
      </a-select>
      <a-button type="primary" @click="handleSearch">查询</a-button>
    </div>

    <a-table
      row-key="id"
      :columns="columns"
      :data-source="records"
      :loading="loading"
      :pagination="{
        current: query.pageNum,
        pageSize: query.pageSize,
        total,
        showSizeChanger: true,
        pageSizeOptions: ['10', '20', '50'],
        showTotal: (t: number) => `共 ${t} 条`,
      }"
      :scroll="{ x: 720 }"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'avatar'">
          <a-avatar :size="32" :src="record.userAvatar || undefined">
            {{ avatarText(record) }}
          </a-avatar>
        </template>
        <template v-else-if="column.key === 'userRole'">
          <a-tag :color="record.userRole === 'admin' ? 'gold' : 'blue'">
            {{ record.userRole === 'admin' ? '管理员' : '普通用户' }}
          </a-tag>
        </template>
        <template v-else-if="column.key === 'createTime'">
          {{ formatTime(record.createTime) }}
        </template>
        <template v-else-if="column.key === 'action'">
          <a-popconfirm
            v-if="record.userRole !== 'admin'"
            title="确定删除该用户吗？删除后账号可被重新注册。"
            @confirm="handleDelete(record.id)"
          >
            <a-button type="link" danger size="small">删除</a-button>
          </a-popconfirm>
          <span v-else class="disabled-text">不可删除</span>
        </template>
      </template>
    </a-table>
  </a-card>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

.search-input {
  width: 260px;
}

.role-select {
  width: 140px;
}

.disabled-text {
  color: #999;
  font-size: 12px;
}

@media (max-width: 576px) {
  .search-input,
  .role-select {
    width: 100%;
  }
}
</style>
