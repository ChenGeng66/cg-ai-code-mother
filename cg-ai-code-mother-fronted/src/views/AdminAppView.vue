<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message, Modal } from 'ant-design-vue'
import AppCover from '@/components/AppCover.vue'
import AppIcon from '@/components/AppIcon.vue'
import CutePager from '@/components/CutePager.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import {
  deleteAdminAppApi,
  featureAdminAppApi,
  listAdminAppsApi,
  offlineAdminAppApi,
  updateAdminAppApi,
} from '@/api/app'
import { useAppDisplay } from '@/composables/useAppDisplay'
import type { AppAdminQueryParams, PlatformApp } from '@/types/app'

const router = useRouter()
const { formatTime, modeText, deployText, deployClass } = useAppDisplay()

const loading = ref(false)
const records = ref<PlatformApp[]>([])
const total = ref(0)
const advanced = ref(false)

const query = reactive({
  id: '',
  appName: '',
  userId: '',
  codeGenType: '',
  deployStatus: '',
  priority: '',
  isDelete: '0' as string,
  cover: '',
  initPrompt: '',
  deployKey: '',
  pageNum: 1,
  pageSize: 10,
})

function toNumber(value: string) {
  const text = value.trim()
  if (!text) return undefined
  const num = Number(text)
  return Number.isInteger(num) && num >= 0 ? num : undefined
}

function buildParams(): AppAdminQueryParams {
  return {
    id: toNumber(query.id),
    appName: query.appName.trim() || undefined,
    userId: toNumber(query.userId),
    codeGenType: (query.codeGenType || undefined) as AppAdminQueryParams['codeGenType'],
    deployStatus: (query.deployStatus || undefined) as AppAdminQueryParams['deployStatus'],
    priority: toNumber(query.priority),
    isDelete: query.isDelete === '' ? undefined : Number(query.isDelete),
    cover: query.cover.trim() || undefined,
    initPrompt: query.initPrompt.trim() || undefined,
    deployKey: query.deployKey.trim() || undefined,
    pageNum: query.pageNum,
    pageSize: query.pageSize,
  }
}

async function fetchApps() {
  loading.value = true
  try {
    const result = await listAdminAppsApi(buildParams())
    records.value = result.records
    total.value = result.total
  } catch {
    // 请求层已统一提示错误
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  void fetchApps()
}

function handleReset() {
  query.id = ''
  query.appName = ''
  query.userId = ''
  query.codeGenType = ''
  query.deployStatus = ''
  query.priority = ''
  query.isDelete = '0'
  query.cover = ''
  query.initPrompt = ''
  query.deployKey = ''
  query.pageNum = 1
  void fetchApps()
}

function changePage(page: number) {
  query.pageNum = page
  void fetchApps()
}

function changePageSize() {
  query.pageNum = 1
  void fetchApps()
}

function handleEdit(id: number) {
  router.push(`/app/edit/${id}`)
}

function handleDetail(id: number) {
  router.push(`/app/platform/${id}`)
}

function handleDelete(record: PlatformApp) {
  Modal.confirm({
    title: `确认删除「${record.appName}」？`,
    content: '删除后应用、代码、对话和部署链接都会失效，且不可恢复。',
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    async onOk() {
      try {
        await deleteAdminAppApi(record.id)
        message.success('应用已删除')
        if (records.value.length === 1 && query.pageNum > 1) query.pageNum -= 1
        await fetchApps()
      } catch {
        // 请求层已统一提示错误
      }
    },
  })
}

function handleCancelFeature(record: PlatformApp) {
  Modal.confirm({
    title: `取消「${record.appName}」的精选？`,
    content: '取消后该应用会从首页精选列表中移除。',
    okText: '取消精选',
    cancelText: '再想想',
    async onOk() {
      try {
        await updateAdminAppApi(record.id, { priority: 0 })
        message.success(`已取消「${record.appName}」的精选`)
        await fetchApps()
      } catch {
        // 请求层已统一提示错误
      }
    },
  })
}

function handleSetFeature(record: PlatformApp) {
  if (record.deployStatus !== 'DEPLOYED') {
    message.warning('部署完成后才能设为精选')
    return
  }
  Modal.confirm({
    title: `将「${record.appName}」设为精选？`,
    content: '优先级会设置为 99，让它排在精选列表最前面。',
    okText: '设为精选',
    cancelText: '取消',
    async onOk() {
      try {
        await featureAdminAppApi(record.id)
        message.success(`已将「${record.appName}」设为精选`)
        await fetchApps()
      } catch {
        // 请求层已统一提示错误
      }
    },
  })
}

function handleOffline(record: PlatformApp) {
  if (record.deployStatus === 'DEPLOYING') {
    message.info('正在部署中，暂时不能下线')
    return
  }
  if (record.deployStatus !== 'DEPLOYED') {
    message.info('该应用当前没有上线，无需下线')
    return
  }
  Modal.confirm({
    title: `确认下线「${record.appName}」？`,
    content: '下线后线上访问链接会立即失效，需要所有者重新部署才能恢复。',
    okText: '确认下线',
    okType: 'danger',
    cancelText: '取消',
    async onOk() {
      try {
        await offlineAdminAppApi(record.id)
        message.success('已下线该应用的线上部署，链接已失效')
        await fetchApps()
      } catch {
        // 请求层已统一提示错误
      }
    },
  })
}

function handleRetryHint(record: PlatformApp) {
  message.info(`「${record.appName}」部署失败，需要所有者进入对话工作台重新部署`)
}

onMounted(fetchApps)
</script>

<template>
  <div class="page-wide">
    <div class="page-head">
      <span class="head-badge honey"><AppIcon name="grid" /></span>
      <div class="page-head-text">
        <h1 class="page-title">应用管理</h1>
        <p class="page-sub">管理平台上的所有应用、部署状态与精选推荐</p>
      </div>
      <div class="head-deco">
        <img :src="mascotAvatar" alt="" />
        <span class="speech-mini">一起把好应用挑出来！</span>
      </div>
    </div>

    <div class="filter-card sticker">
      <div class="filter-row">
        <label class="mini-field w-id">
          <span>应用 ID</span>
          <input
            v-model="query.id"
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
            placeholder="应用名称（精确匹配）"
            @keyup.enter="handleSearch"
          />
        </label>
        <label class="mini-field w-id">
          <span>所有者 ID</span>
          <input
            v-model="query.userId"
            class="input"
            type="text"
            inputmode="numeric"
            placeholder="如 1"
            @keyup.enter="handleSearch"
          />
        </label>
        <label class="mini-field w-sm">
          <span>生成模式</span>
          <select v-model="query.codeGenType" class="input select">
            <option value="">全部</option>
            <option value="single">单文件</option>
            <option value="multi">多文件</option>
          </select>
        </label>
        <label class="mini-field w-sm">
          <span>部署状态</span>
          <select v-model="query.deployStatus" class="input select">
            <option value="">全部</option>
            <option value="NOT_DEPLOYED">未部署</option>
            <option value="DEPLOYING">部署中</option>
            <option value="DEPLOYED">已部署</option>
            <option value="FAILED">部署失败</option>
          </select>
        </label>
        <div class="filter-actions">
          <button type="button" class="btn btn-primary btn-sm" @click="handleSearch">
            <AppIcon name="search" />查询
          </button>
          <button type="button" class="btn btn-ghost btn-sm" @click="handleReset">重置</button>
          <button
            type="button"
            class="btn btn-text btn-sm"
            :class="{ open: advanced }"
            @click="advanced = !advanced"
          >
            高级筛选<AppIcon name="plus" />
          </button>
        </div>
      </div>

      <div v-if="advanced" class="filter-advanced">
        <div class="advanced-grid">
          <label class="mini-field">
            <span>封面 URL</span>
            <input v-model="query.cover" class="input" type="text" placeholder="精确匹配封面地址" />
          </label>
          <label class="mini-field">
            <span>初始提示词</span>
            <input v-model="query.initPrompt" class="input" type="text" placeholder="精确匹配初始提示词" />
          </label>
          <label class="mini-field">
            <span>部署标识</span>
            <input v-model="query.deployKey" class="input" type="text" placeholder="精确匹配 deployKey" />
          </label>
          <label class="mini-field">
            <span>优先级</span>
            <input
              v-model="query.priority"
              class="input"
              type="text"
              inputmode="numeric"
              placeholder="精确匹配优先级"
            />
          </label>
          <label class="mini-field">
            <span>删除状态</span>
            <select v-model="query.isDelete" class="input select">
              <option value="0">未删除</option>
              <option value="1">已删除</option>
              <option value="">全部状态</option>
            </select>
          </label>
        </div>
      </div>
    </div>

    <div class="table-card sticker">
      <div class="table-scroll">
        <table class="cute-table apps-table">
          <thead>
            <tr>
              <th style="width: 78px">ID</th>
              <th>应用</th>
              <th style="width: 96px">模式</th>
              <th style="width: 88px">所有者</th>
              <th style="width: 120px">部署状态</th>
              <th style="width: 120px">优先级</th>
              <th style="width: 170px">更新时间</th>
              <th style="width: 236px">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="loading" class="state-row">
              <td colspan="8">
                <div class="table-state">
                  <span class="mini-spinner"></span>
                  LULU 正在翻找应用…
                </div>
              </td>
            </tr>
            <tr v-else-if="!records.length" class="state-row">
              <td colspan="8">
                <div class="table-state">
                  <img :src="mascotAvatar" alt="LULU" />
                  <b>没有找到符合条件的应用</b>
                  <small>换个筛选条件再试试吧</small>
                </div>
              </td>
            </tr>
            <template v-else>
              <tr
                v-for="record in records"
                :key="record.id"
                :class="{ 'row-failed': record.deployStatus === 'FAILED' }"
              >
              <td><span class="id-num">{{ record.id }}</span></td>
              <td>
                <div class="app-cell">
                  <AppCover
                    variant="table"
                    :name="record.appName"
                    :cover="record.cover"
                    :seed="record.id"
                  />
                  <div>
                    <button type="button" class="table-name" @click="handleDetail(record.id)">
                      {{ record.appName }}
                    </button>
                    <div class="table-tags">
                      <span v-if="(record.priority ?? 0) > 0" class="mini-featured">
                        <AppIcon name="star" />精选 · 优先级 {{ record.priority }}
                      </span>
                      <span v-else class="mini-muted">未设为精选</span>
                      <span v-if="record.isDelete === 1" class="mini-deleted">已删除</span>
                    </div>
                  </div>
                </div>
              </td>
              <td>
                <span class="type-pill" :class="record.codeGenType === 'multi' ? 'multi' : 'single'">
                  {{ modeText(record.codeGenType) }}
                </span>
              </td>
              <td><span class="owner-chip">用户 {{ record.userId ?? '-' }}</span></td>
              <td>
                <span class="status-tag sm" :class="deployClass(record.deployStatus)">
                  <i></i>{{ deployText(record.deployStatus) }}
                </span>
              </td>
              <td>
                <span class="prio-stars" :aria-label="`优先级 ${record.priority ?? 0}`">
                  <AppIcon
                    v-for="n in 5"
                    :key="n"
                    name="star"
                    :class="{ off: n > Math.min(record.priority ?? 0, 5) }"
                  />
                </span>
              </td>
              <td class="time-cell">{{ formatTime(record.updateTime || record.editTime) }}</td>
              <td>
                <div class="row-actions">
                  <button type="button" class="act-btn" title="查看详情" @click="handleDetail(record.id)">
                    <AppIcon name="eye" />
                  </button>
                  <button
                    type="button"
                    class="act-btn"
                    title="编辑"
                    :disabled="record.isDelete === 1"
                    @click="handleEdit(record.id)"
                  >
                    <AppIcon name="edit" />
                  </button>
                  <template v-if="record.isDelete !== 1">
                    <button
                      v-if="record.deployStatus === 'FAILED'"
                      type="button"
                      class="act-btn warm"
                      title="重新部署（需所有者操作）"
                      @click="handleRetryHint(record)"
                    >
                      <AppIcon name="refresh" />
                    </button>
                    <button
                      v-else-if="(record.priority ?? 0) > 0"
                      type="button"
                      class="act-btn warm is-on"
                      title="取消精选"
                      @click="handleCancelFeature(record)"
                    >
                      <AppIcon name="star" />
                    </button>
                    <button
                      v-else
                      type="button"
                      class="act-btn warm"
                      title="设为精选"
                      @click="handleSetFeature(record)"
                    >
                      <AppIcon name="star-line" />
                    </button>
                  </template>
                  <button
                    type="button"
                    class="act-btn danger"
                    title="下线"
                    @click="handleOffline(record)"
                  >
                    <AppIcon name="close" />
                  </button>
                  <button
                    type="button"
                    class="act-btn danger"
                    title="删除"
                    :disabled="record.isDelete === 1"
                    @click="handleDelete(record)"
                  >
                    <AppIcon name="trash" />
                  </button>
                </div>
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

<style scoped>
.btn-text.open .ic {
  transform: rotate(45deg);
}

.btn-text .ic {
  transition: transform 0.2s;
}
</style>
