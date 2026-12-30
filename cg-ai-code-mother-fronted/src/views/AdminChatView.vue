<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import AppIcon from '@/components/AppIcon.vue'
import CutePager from '@/components/CutePager.vue'
import VisualSelectionBadge from '@/components/VisualSelectionBadge.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import { getAdminAppMessagesApi, listAdminChatMessagesApi } from '@/api/app'
import { useAppDisplay } from '@/composables/useAppDisplay'
import type { AdminChatMessage, ChatMessage, ChatMessageStatus } from '@/types/app'

const { formatTime } = useAppDisplay()

const loading = ref(false)
const records = ref<AdminChatMessage[]>([])
const total = ref(0)
const expanded = ref<Record<number, boolean>>({})

const query = reactive({
  appId: '',
  appName: '',
  pageNum: 1,
  pageSize: 10,
})

function toNumber(value: string) {
  const text = value.trim()
  if (!text) return undefined
  const num = Number(text)
  return Number.isInteger(num) && num >= 0 ? num : undefined
}

async function fetchMessages() {
  loading.value = true
  try {
    const res = await listAdminChatMessagesApi({
      appId: toNumber(query.appId),
      appName: query.appName.trim() || undefined,
      pageNum: query.pageNum,
      pageSize: query.pageSize,
    })
    records.value = res.records
    total.value = res.total
    expanded.value = {}
  } catch {
    // 请求层已统一提示错误
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  void fetchMessages()
}

function handleReset() {
  query.appId = ''
  query.appName = ''
  query.pageNum = 1
  void fetchMessages()
}

function changePage(page: number) {
  query.pageNum = page
  void fetchMessages()
}

function changePageSize() {
  query.pageNum = 1
  void fetchMessages()
}

function toggleExpand(id: number) {
  expanded.value = { ...expanded.value, [id]: !expanded.value[id] }
}

function statusText(status?: ChatMessageStatus) {
  if (status === 'FAILED') return '失败'
  if (status === 'GENERATING') return '生成中'
  return '成功'
}

function statusClass(status?: ChatMessageStatus) {
  if (status === 'FAILED') return 'failed'
  if (status === 'GENERATING') return 'deploying'
  return 'deployed'
}

function roleText(role?: string) {
  return role === 'assistant' ? 'AI' : '用户'
}

function ownerText(record: AdminChatMessage) {
  const name = record.ownerName || record.ownerAccount
  if (name && record.ownerAccount && record.ownerName && record.ownerName !== record.ownerAccount) {
    return `${record.ownerName}（${record.ownerAccount}）`
  }
  return name || '-'
}

/* ========== 只读抽屉：查看该应用完整对话（游标向前加载） ========== */

const drawerOpen = ref(false)
const drawerApp = ref<{ id: number; appName: string } | null>(null)
const drawerMessages = ref<ChatMessage[]>([])
const drawerHasMore = ref(false)
const drawerNextCursor = ref<number | null>(null)
const drawerLoading = ref(false)
const drawerLoadingMore = ref(false)
const drawerLoadMoreError = ref(false)
const drawerError = ref(false)
const drawerListRef = ref<HTMLElement | null>(null)

const drawerTitle = computed(() =>
  drawerApp.value ? `对话历史 · ${drawerApp.value.appName}（#${drawerApp.value.id}）` : '对话历史',
)

function openDrawer(record: AdminChatMessage) {
  drawerApp.value = { id: record.appId, appName: record.appName || `应用 ${record.appId}` }
  drawerOpen.value = true
  void loadDrawerFirst()
}

async function loadDrawerFirst() {
  if (!drawerApp.value) return
  drawerLoading.value = true
  drawerError.value = false
  drawerLoadMoreError.value = false
  drawerMessages.value = []
  drawerHasMore.value = false
  drawerNextCursor.value = null
  try {
    const page = await getAdminAppMessagesApi(drawerApp.value.id, undefined, 10)
    drawerMessages.value = page.list
    drawerHasMore.value = page.hasMore
    drawerNextCursor.value = page.nextCursor
    await nextTick()
    if (drawerListRef.value) drawerListRef.value.scrollTop = drawerListRef.value.scrollHeight
  } catch {
    drawerError.value = true
  } finally {
    drawerLoading.value = false
  }
}

async function loadDrawerOlder() {
  if (
    !drawerApp.value ||
    !drawerHasMore.value ||
    drawerLoadingMore.value ||
    drawerNextCursor.value == null
  ) {
    return
  }
  drawerLoadingMore.value = true
  drawerLoadMoreError.value = false
  const el = drawerListRef.value
  const oldHeight = el?.scrollHeight ?? 0
  const oldTop = el?.scrollTop ?? 0
  try {
    const page = await getAdminAppMessagesApi(drawerApp.value.id, drawerNextCursor.value, 10)
    drawerMessages.value = [...page.list, ...drawerMessages.value]
    drawerHasMore.value = page.hasMore
    drawerNextCursor.value = page.nextCursor
    await nextTick()
    if (el) el.scrollTop = oldTop + (el.scrollHeight - oldHeight)
  } catch {
    drawerLoadMoreError.value = true
  } finally {
    drawerLoadingMore.value = false
  }
}

onMounted(fetchMessages)
</script>

<template>
  <div class="page-wide">
    <div class="page-head">
      <span class="head-badge honey"><AppIcon name="msg" /></span>
      <div class="page-head-text">
        <h1 class="page-title">对话监管</h1>
        <p class="page-sub">查看所有应用的对话历史，按时间倒序排列，仅支持只读查看</p>
      </div>
      <div class="head-deco">
        <img :src="mascotAvatar" alt="" />
        <span class="speech-mini">每条对话都帮你盯着呢～</span>
      </div>
    </div>

    <div class="filter-card sticker">
      <div class="filter-row">
        <label class="mini-field w-id">
          <span>应用 ID</span>
          <input
            v-model="query.appId"
            class="input"
            type="text"
            inputmode="numeric"
            placeholder="如 3"
            @keyup.enter="handleSearch"
          />
        </label>
        <label class="mini-field grow">
          <span>应用名称</span>
          <input
            v-model="query.appName"
            class="input"
            type="text"
            placeholder="输入应用名称关键词"
            @keyup.enter="handleSearch"
          />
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
        <table class="cute-table chat-msg-table">
          <thead>
            <tr>
              <th style="width: 170px">时间</th>
              <th style="width: 180px">所属应用</th>
              <th style="width: 150px">创建者</th>
              <th style="width: 76px">角色</th>
              <th style="width: 92px">状态</th>
              <th>内容</th>
              <th style="width: 130px">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="loading" class="state-row">
              <td colspan="7">
                <div class="table-state">
                  <span class="mini-spinner"></span>
                  LULU 正在翻看对话记录…
                </div>
              </td>
            </tr>
            <tr v-else-if="!records.length" class="state-row">
              <td colspan="7">
                <div class="table-state">
                  <img :src="mascotAvatar" alt="LULU" />
                  <b>没有找到符合条件的对话消息</b>
                  <small>换个应用筛选条件再试试吧</small>
                </div>
              </td>
            </tr>
            <template v-else>
              <tr v-for="record in records" :key="record.id">
                <td class="time-cell">{{ formatTime(record.createTime) }}</td>
                <td>
                  <b class="cell-strong">{{ record.appName || '-' }}</b>
                  <div class="mini-muted">#{{ record.appId }}</div>
                </td>
                <td>
                  <span class="owner-chip">{{ ownerText(record) }}</span>
                </td>
                <td>
                  <span class="role-tag" :class="record.role === 'assistant' ? 'gold' : 'blue'">
                    {{ roleText(record.role) }}
                  </span>
                </td>
                <td>
                  <span class="status-tag sm" :class="statusClass(record.status)">
                    <i></i>{{ statusText(record.status) }}
                  </span>
                </td>
                <td>
                  <div class="chat-content" :class="{ expanded: expanded[record.id] }">
                    {{ record.content || '—' }}
                  </div>
                  <button
                    v-if="(record.content || '').length > 60"
                    type="button"
                    class="chat-toggle-btn"
                    @click="toggleExpand(record.id)"
                  >
                    {{ expanded[record.id] ? '收起' : '展开全文' }}
                  </button>
                </td>
                <td>
                  <button type="button" class="act-btn wide" @click="openDrawer(record)">
                    <AppIcon name="eye" />查看该应用对话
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
          <select
            v-model.number="query.pageSize"
            class="input pager-size"
            aria-label="每页数量"
            @change="changePageSize"
          >
            <option :value="10">10</option>
            <option :value="20">20</option>
            <option :value="50">50</option>
            <option :value="100">100</option>
          </select>
          条
        </span>
        <CutePager
          :current="query.pageNum"
          :page-size="query.pageSize"
          :total="total"
          @change="changePage"
        />
      </div>
    </div>

    <a-drawer v-model:open="drawerOpen" :title="drawerTitle" width="640px" :footer="null">
      <div ref="drawerListRef" class="chat-drawer-body">
        <div class="history-bar">
          <button
            v-if="drawerError"
            type="button"
            class="history-btn"
            :disabled="drawerLoading"
            @click="loadDrawerFirst"
          >
            加载失败，点击重试
          </button>
          <button
            v-else-if="drawerLoadMoreError"
            type="button"
            class="history-btn"
            :disabled="drawerLoadingMore"
            @click="loadDrawerOlder"
          >
            加载失败，点击重试
          </button>
          <span v-else-if="drawerLoadingMore" class="history-status">
            <span class="mini-spinner"></span>加载中…
          </span>
          <button
            v-else-if="drawerHasMore"
            type="button"
            class="history-btn"
            @click="loadDrawerOlder"
          >
            加载更早消息
          </button>
          <span v-else-if="!drawerLoading" class="history-status">没有更多历史</span>
        </div>

        <div v-if="drawerLoading" class="table-state">
          <span class="mini-spinner"></span>
          LULU 正在加载对话…
        </div>
        <div v-else-if="!drawerMessages.length" class="table-state">
          <img :src="mascotAvatar" alt="LULU" />
          <b>该应用暂无对话记录</b>
          <small>应用还没有发起过生成对话</small>
        </div>
        <template v-else>
          <div
            v-for="msg in drawerMessages"
            :key="msg.id"
            class="drawer-msg"
            :class="msg.role"
          >
            <span class="drawer-role" :class="msg.role">
              {{ msg.role === 'user' ? '用户' : 'AI' }}
            </span>
            <div
              class="drawer-bubble"
              :class="[
                msg.role,
                msg.status === 'FAILED' ? 'failed' : '',
                msg.status === 'GENERATING' && msg.role === 'assistant' ? 'pending' : '',
              ]"
            >
              <template v-if="msg.status === 'FAILED'">
                <b class="drawer-flag">生成失败</b>
                <span>{{ msg.content }}</span>
              </template>
              <template v-else-if="msg.status === 'GENERATING' && msg.role === 'assistant'">
                正在生成中…
              </template>
              <template v-else>{{ msg.content }}</template>
              <VisualSelectionBadge v-if="msg.visualSelection" :selection="msg.visualSelection" />
              <div v-if="msg.toolCalls && msg.toolCalls.length" class="drawer-tools">
                调用了 {{ msg.toolCalls.length }} 个工具
              </div>
              <time>{{ formatTime(msg.createTime) }}</time>
            </div>
          </div>
        </template>
      </div>
    </a-drawer>
  </div>
</template>
