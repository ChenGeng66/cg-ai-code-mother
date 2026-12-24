<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { message, Modal } from 'ant-design-vue'
import AppIcon from '@/components/AppIcon.vue'
import CutePager from '@/components/CutePager.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import { deleteUserApi, listUsersApi } from '@/api/user'
import { useAppDisplay } from '@/composables/useAppDisplay'
import type { UserInfo } from '@/types/user'

const { formatTime, avatarClass } = useAppDisplay()

const loading = ref(false)
const records = ref<UserInfo[]>([])
const total = ref(0)
const avatarFailed = ref<Record<number, boolean>>({})

const query = reactive({
  keyword: '',
  userRole: '',
  pageNum: 1,
  pageSize: 10,
})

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
  void fetchUsers()
}

function handleReset() {
  query.keyword = ''
  query.userRole = ''
  query.pageNum = 1
  void fetchUsers()
}

function changePage(page: number) {
  query.pageNum = page
  void fetchUsers()
}

function changePageSize() {
  query.pageNum = 1
  void fetchUsers()
}

function handleDelete(record: UserInfo) {
  const name = record.userName || record.userAccount
  Modal.confirm({
    title: `确认删除用户「${name}」？`,
    content: '删除后该用户将无法登录，账号可被重新注册。',
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    async onOk() {
      try {
        await deleteUserApi(record.id)
        message.success('用户已删除')
        if (records.value.length === 1 && query.pageNum > 1) {
          query.pageNum -= 1
        }
        await fetchUsers()
      } catch {
        // 错误已由请求拦截器统一提示
      }
    },
  })
}

function avatarText(record: UserInfo) {
  const name = record.userName || record.userAccount || 'U'
  return name.slice(0, 1)
}

function avatarSrc(record: UserInfo) {
  if (record.userAvatar && !avatarFailed.value[record.id]) return record.userAvatar
  if (record.userRole === 'admin') return mascotAvatar
  return ''
}

function onAvatarError(id: number) {
  avatarFailed.value = { ...avatarFailed.value, [id]: true }
}

onMounted(fetchUsers)
</script>

<template>
  <div class="page-wide page-wide-md">
    <div class="page-head">
      <span class="head-badge pink"><AppIcon name="user" /></span>
      <div class="page-head-text">
        <h1 class="page-title">用户管理</h1>
        <p class="page-sub">查看平台成员、角色与注册信息，管理员账号不可被删除</p>
      </div>
      <div class="head-deco">
        <img :src="mascotAvatar" alt="" />
        <span class="speech-mini">每一位创作者都值得被善待～</span>
      </div>
    </div>

    <div class="filter-card sticker">
      <div class="filter-row">
        <label class="mini-field grow">
          <span>搜索用户</span>
          <input
            v-model="query.keyword"
            class="input"
            type="text"
            placeholder="搜索账号或昵称"
            @keyup.enter="handleSearch"
          />
        </label>
        <label class="mini-field w-sm">
          <span>角色筛选</span>
          <select v-model="query.userRole" class="input select">
            <option value="">全部角色</option>
            <option value="user">普通用户</option>
            <option value="admin">管理员</option>
          </select>
        </label>
        <div class="filter-actions">
          <button type="button" class="btn btn-primary btn-sm" @click="handleSearch">
            <AppIcon name="search" />查询
          </button>
          <button type="button" class="btn btn-ghost btn-sm" @click="handleReset">重置</button>
        </div>
      </div>
    </div>

    <div class="table-card sticker">
      <div class="table-scroll">
        <table class="cute-table users-table">
          <thead>
            <tr>
              <th style="width: 76px">ID</th>
              <th style="width: 88px">头像</th>
              <th>账号</th>
              <th>昵称</th>
              <th style="width: 120px">角色</th>
              <th style="width: 180px">创建时间</th>
              <th style="width: 130px">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="loading" class="state-row">
              <td colspan="7">
                <div class="table-state">
                  <span class="mini-spinner"></span>
                  LULU 正在清点成员…
                </div>
              </td>
            </tr>
            <tr v-else-if="!records.length" class="state-row">
              <td colspan="7">
                <div class="table-state">
                  <img :src="mascotAvatar" alt="LULU" />
                  <b>没有找到符合条件的用户</b>
                  <small>换个关键词或角色再试试吧</small>
                </div>
              </td>
            </tr>
            <template v-else>
              <tr v-for="record in records" :key="record.id">
              <td><span class="id-num">{{ record.id }}</span></td>
              <td>
                <span class="user-ava" :class="record.userRole === 'admin' ? 'admin' : avatarClass(record.id)">
                  <img
                    v-if="avatarSrc(record)"
                    :src="avatarSrc(record) || undefined"
                    alt=""
                    @error="onAvatarError(record.id)"
                  />
                  <template v-else>{{ avatarText(record) }}</template>
                </span>
              </td>
              <td><b class="cell-strong">{{ record.userAccount }}</b></td>
              <td>{{ record.userName || '-' }}</td>
              <td>
                <span class="role-tag" :class="record.userRole === 'admin' ? 'gold' : 'blue'">
                  {{ record.userRole === 'admin' ? '管理员' : '普通用户' }}
                </span>
              </td>
              <td class="time-cell">{{ formatTime(record.createTime) }}</td>
              <td>
                <button
                  v-if="record.userRole === 'admin'"
                  type="button"
                  class="btn btn-ghost btn-xs"
                  disabled
                  title="管理员不可删除"
                >
                  不可删除
                </button>
                <button
                  v-else
                  type="button"
                  class="act-btn danger wide"
                  @click="handleDelete(record)"
                >
                  <AppIcon name="trash" />删除
                </button>
              </td>
              </tr>
            </template>
          </tbody>
        </table>
      </div>

      <div class="table-foot">
        <span class="table-total">
          共 <b>{{ total }}</b> 条 · 每页
          <select v-model.number="query.pageSize" class="input pager-size" aria-label="每页数量" @change="changePageSize">
            <option :value="10">10</option>
            <option :value="20">20</option>
            <option :value="50">50</option>
          </select>
          条
        </span>
        <CutePager :current="query.pageNum" :page-size="query.pageSize" :total="total" @change="changePage" />
      </div>
    </div>
  </div>
</template>
