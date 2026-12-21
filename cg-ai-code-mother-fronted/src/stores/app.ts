import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { message } from 'ant-design-vue'
import {
  deleteAppApi,
  generateAppApi,
  getAppApi,
  listAppsApi,
  modifyAppApi,
  renameAppApi,
} from '@/api/app'
import type { SseCode, SseStatus } from '@/types/app'
import type { AppDetail, AppInfo, GenerateMode } from '@/types/app'

export const useAppStore = defineStore('app', () => {
  // 应用列表
  const apps = ref<AppInfo[]>([])
  const total = ref(0)
  const listLoading = ref(false)

  // 当前应用详情
  const current = ref<AppDetail | null>(null)
  const detailLoading = ref(false)

  // 生成状态
  const generating = ref(false)
  const genStage = ref('')
  const genMessage = ref('')
  /** 逐字打印区：按文件路径聚合的代码文本 */
  const genFiles = ref<Record<string, string>>({})
  const genError = ref('')

  const hasGenFiles = computed(() => Object.keys(genFiles.value).length > 0)

  async function fetchList(pageNum = 1, pageSize = 50) {
    listLoading.value = true
    try {
      const res = await listAppsApi(pageNum, pageSize)
      apps.value = res.records
      total.value = res.total
    } finally {
      listLoading.value = false
    }
  }

  async function fetchDetail(appId: number) {
    detailLoading.value = true
    try {
      current.value = await getAppApi(appId)
      return current.value
    } finally {
      detailLoading.value = false
    }
  }

  function resetGenState() {
    generating.value = true
    genStage.value = ''
    genMessage.value = ''
    genFiles.value = {}
    genError.value = ''
  }

  function handleCode(code: SseCode) {
    if (!code.path) return
    if (!genFiles.value[code.path]) {
      genFiles.value[code.path] = ''
    }
    genFiles.value[code.path] += code.text
  }

  function handleStatus(status: SseStatus) {
    genStage.value = status.stage
    genMessage.value = status.message
    // 重试时前端清空已打印内容，等待新一轮 code 事件
    if (status.stage === 'RETRY') {
      genFiles.value = {}
    }
  }

  /** 创建应用（流式），成功后返回 appId；mode 决定单文件 / 多文件生成模式 */
  async function generate(requirement: string, mode: GenerateMode = 'single'): Promise<number | null> {
    resetGenState()
    let appId: number | null = null
    try {
      await generateAppApi(requirement, mode, {
        onStatus: handleStatus,
        onCode: handleCode,
        onResult: (result) => {
          appId = result.appId
          message.success('应用生成成功')
        },
        onError: (err) => {
          genError.value = err.message
          message.error(err.message)
        },
      })
      return appId
    } finally {
      generating.value = false
    }
  }

  /** 修改应用（流式） */
  async function modify(appId: number, requirement: string): Promise<boolean> {
    resetGenState()
    let ok = false
    try {
      await modifyAppApi(appId, requirement, {
        onStatus: handleStatus,
        onCode: handleCode,
        onResult: () => {
          ok = true
          message.success('修改成功')
        },
        onError: (err) => {
          genError.value = err.message
          message.error(err.message)
        },
      })
      return ok
    } finally {
      generating.value = false
    }
  }

  async function rename(appId: number, appName: string) {
    await renameAppApi(appId, appName)
    message.success('重命名成功')
  }

  async function remove(appId: number) {
    await deleteAppApi(appId)
    message.success('删除成功')
  }

  return {
    apps,
    total,
    listLoading,
    current,
    detailLoading,
    generating,
    genStage,
    genMessage,
    genFiles,
    genError,
    hasGenFiles,
    fetchList,
    fetchDetail,
    generate,
    modify,
    rename,
    remove,
  }
})
