<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import AppCover from '@/components/AppCover.vue'
import AppIcon from '@/components/AppIcon.vue'
import CutePager from '@/components/CutePager.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import mascotImg from '@/assets/mascot.jpg'
import { createPlatformAppApi, listFeaturedApi } from '@/api/app'
import { useAppDisplay } from '@/composables/useAppDisplay'
import { useUserStore } from '@/stores/user'
import type { GenerateMode, PlatformApp } from '@/types/app'
import type { PageResult } from '@/types/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const { avatarClass } = useAppDisplay()

const initPrompt = ref('')
const creating = ref(false)
const promptInput = ref<HTMLTextAreaElement | null>(null)
const promptShake = ref(false)
const activeExample = ref('')
/** 创建形态：单文件页面 / 多文件页面 / 工程项目（Vue 3 + Vite） */
const formType = ref<GenerateMode>('single')
const typeOptions: { value: GenerateMode; label: string }[] = [
  { value: 'single', label: '单文件页面' },
  { value: 'multi', label: '多文件页面' },
  { value: 'vue', label: '工程项目' },
]

/** 精选案例：固定每页 3 件，桌面宽屏一行展示 */
const featuredQuery = reactive({ appName: '', pageNum: 1, pageSize: 3 })
const featuredResult = ref<PageResult<PlatformApp>>({ total: 0, records: [] })
const featuredLoading = ref(false)

const examples = [
  {
    label: '波普风电商页面',
    cls: 'ex-pink',
    fill: '请创建一个波普风潮牌电商页面，撞色大胆、界面精致、响应式布局，并包含完整可交互的购物车功能。',
  },
  {
    label: '甜品店官网',
    cls: 'ex-blue',
    fill: '请创建一个温暖治愈的甜品店官网，包含招牌菜单、营业时间和在线预约表单，界面精致、响应式布局。',
  },
  {
    label: '电商运营后台',
    cls: 'ex-honey',
    fill: '请创建一个电商运营后台，包含数据概览、订单列表和商品管理，界面精致、响应式布局。',
  },
  {
    label: '暗黑话题社区',
    cls: 'ex-cream',
    fill: '请创建一个暗黑风话题社区，支持帖子发布与评论区互动，界面精致、响应式布局。',
  },
]

let exampleTimer: ReturnType<typeof setTimeout> | undefined
let shakeTimer: ReturnType<typeof setTimeout> | undefined

const isLogin = computed(() => userStore.isLogin && Boolean(userStore.user))

function authorInitial(name: string) {
  const text = name.trim()
  return text ? text.slice(0, 1).toUpperCase() : 'U'
}

/** 精选案例：作者信息来自后端回填 */
function featuredAuthorName(app: PlatformApp) {
  return app.userName?.trim() || `用户 ${app.userId ?? ''}`.trim()
}

watch(
  () => userStore.isLogin,
  (loggedIn) => {
    if (loggedIn) {
      void loadFeatured()
    } else {
      featuredQuery.pageNum = 1
      featuredResult.value = { total: 0, records: [] }
    }
  },
)

onMounted(async () => {
  if (isLogin.value) void loadFeatured()
  // 从「我的作品」点「新建作品」回来：聚焦输入框并清理 query
  if (route.query.create) {
    await nextTick()
    focusPrompt()
    void router.replace({ path: '/', query: {} })
  }
})

onBeforeUnmount(() => {
  if (exampleTimer) clearTimeout(exampleTimer)
  if (shakeTimer) clearTimeout(shakeTimer)
})

function triggerShake() {
  promptShake.value = false
  if (shakeTimer) clearTimeout(shakeTimer)
  requestAnimationFrame(() => {
    promptShake.value = true
    shakeTimer = setTimeout(() => {
      promptShake.value = false
    }, 420)
  })
}

async function handleCreate() {
  const prompt = initPrompt.value.trim()
  if (!prompt) {
    triggerShake()
    message.warning('先描述一下你想创建的网站吧')
    promptInput.value?.focus()
    return
  }
  if (!isLogin.value) {
    message.info('登录后即可创建应用')
    router.push({ path: '/login', query: { redirect: '/' } })
    return
  }
  if (creating.value) return
  creating.value = true
  try {
    const app = await createPlatformAppApi({
      initPrompt: prompt,
      codeGenType: formType.value,
    })
    const target = app.codeGenType === 'vue' ? `/app/project/${app.id}` : `/app/chat/${app.id}`
    router.push(target)
  } catch {
    // 请求层已统一提示错误
  } finally {
    creating.value = false
  }
}

function fillExample(example: { label: string; fill: string }) {
  initPrompt.value = example.fill
  activeExample.value = example.label
  if (exampleTimer) clearTimeout(exampleTimer)
  exampleTimer = setTimeout(() => {
    activeExample.value = ''
  }, 650)
  promptInput.value?.focus()
}

function requireLogin() {
  if (isLogin.value) return true
  message.info('登录后查看精选应用')
  router.push({ path: '/login', query: { redirect: '/' } })
  return false
}

async function loadFeatured() {
  if (!requireLogin()) return
  featuredLoading.value = true
  try {
    featuredResult.value = await listFeaturedApi(
      featuredQuery.appName.trim() || undefined,
      featuredQuery.pageNum,
      featuredQuery.pageSize,
    )
  } catch {
    // 请求层已统一提示错误
  } finally {
    featuredLoading.value = false
  }
}

function searchFeatured() {
  featuredQuery.pageNum = 1
  void loadFeatured()
}

function changeFeaturedPage(page: number) {
  featuredQuery.pageNum = page
  void loadFeatured()
}

function openFeatured(app: PlatformApp) {
  router.push(`/app/platform/${app.id}`)
}

function focusPrompt() {
  promptInput.value?.focus()
}
</script>

<template>
  <div class="home-page home-screen">
    <div class="hero">
      <svg class="doodle float-a c-honey" style="left: 3%; top: 12%; width: 34px" viewBox="0 0 24 24">
        <use href="#i-star" />
      </svg>
      <svg class="doodle float-b c-pink" style="left: 46%; top: 7%; width: 26px" viewBox="0 0 24 24">
        <use href="#i-heart" />
      </svg>
      <svg class="doodle float-c c-gold" style="left: 40%; top: 78%; width: 22px" viewBox="0 0 24 24">
        <use href="#i-spark" />
      </svg>
      <svg class="doodle float-b c-blue" style="left: 5%; bottom: 12%; width: 34px" viewBox="0 0 24 24">
        <use href="#i-note" />
      </svg>
      <svg class="doodle float-a c-honey" style="left: 52%; bottom: 8%; width: 28px" viewBox="0 0 24 24">
        <use href="#i-flower" />
      </svg>
      <svg class="doodle side-doodle float-b c-pink" style="right: 4%; top: 15%; width: 30px" viewBox="0 0 24 24">
        <use href="#i-heart" />
      </svg>
      <svg class="doodle side-doodle float-c c-gold" style="right: 11%; top: 7%; width: 22px" viewBox="0 0 24 24">
        <use href="#i-spark" />
      </svg>
      <svg class="doodle side-doodle float-a c-blue" style="right: 6%; bottom: 17%; width: 32px" viewBox="0 0 24 24">
        <use href="#i-note" />
      </svg>
      <svg class="doodle side-doodle float-c c-honey" style="right: 12%; bottom: 9%; width: 24px" viewBox="0 0 24 24">
        <use href="#i-star" />
      </svg>

      <div class="hero-inner">
        <div class="hero-copy">
          <div class="eyebrow sticker-tag">
            <AppIcon name="spark" />
            一句话 · 把想法变成网站
            <AppIcon name="spark" />
          </div>

          <h1 class="hero-title" aria-label="一句话，呈所想">
            <span class="ch c-orange" style="--r: -5deg">一</span>
            <span class="ch c-honey" style="--r: 3deg">句</span>
            <span class="ch c-pink" style="--r: -2deg">话</span>
            <span class="ch c-orange hero-comma" style="--r: 5deg">，</span>
            <span class="ch c-blue" style="--r: 4deg">呈</span>
            <span class="ch c-orange" style="--r: -3deg">所</span>
            <span class="ch c-pink" style="--r: 5deg">想</span>
          </h1>
          <p class="hero-sub">
            和 LULU 聊聊天，<span class="marker">轻松创建应用和网站</span>
          </p>

          <div class="prompt-card sticker" :class="{ shake: promptShake }">
            <span class="tape tape-left"></span>
            <span class="tape tape-right tape-blue"></span>
            <label class="sr-only" for="heroPrompt">描述你想创建的网站</label>
            <textarea
              id="heroPrompt"
              ref="promptInput"
              v-model="initPrompt"
              class="prompt-input"
              rows="3"
              maxlength="2000"
              :disabled="creating"
              placeholder="描述你想创建的网站，比如：一个奶油色的甜品店官网，带菜单和在线预约…"
              @keydown.enter.exact.prevent="handleCreate"
            />
            <div class="prompt-types" role="radiogroup" aria-label="选择生成形态">
              <span class="prompt-types-label">生成形态</span>
              <button
                v-for="option in typeOptions"
                :key="option.value"
                type="button"
                class="type-chip"
                :class="{ active: formType === option.value }"
                role="radio"
                :aria-checked="formType === option.value"
                :disabled="creating"
                @click="formType = option.value"
              >
                {{ option.label }}
              </button>
            </div>
            <p v-if="formType === 'vue'" class="type-hint">
              Vue 3 + Vite 工程，AI 通过工具逐步生成，自动构建，可预览与部署
            </p>
            <div class="prompt-toolbar">
              <span class="prompt-count"><b>{{ initPrompt.length }}</b> / 2000</span>
              <button
                type="button"
                class="send-round"
                :class="{ 'is-loading': creating }"
                :disabled="creating"
                aria-label="生成应用"
                @click="handleCreate"
              >
                <AppIcon name="arrow-up" />
              </button>
            </div>
          </div>

          <div class="example-row">
            <span class="example-label">试试这些</span>
            <button
              v-for="example in examples"
              :key="example.label"
              type="button"
              class="example-chip"
              :class="[example.cls, { pulse: activeExample === example.label }]"
              @click="fillExample(example)"
            >
              {{ example.label }}
            </button>
          </div>
        </div>

        <div class="hero-art">
          <div class="art-blob"></div>
          <div class="art-ring"></div>

          <div class="mascot-card">
            <span class="tape"></span>
            <img :src="mascotImg" alt="LULU 张开双手的卡通形象" />
            <span class="mascot-caption">LULU · 你的创作搭子</span>
          </div>

          <div class="speech-bubble">
            <span class="bubble-kicker">嗨，我是 LULU</span>
            今天想做什么网站？<br /><b>说一句话，我帮你实现！</b>
          </div>

          <div class="spin-badge" aria-hidden="true">
            <svg viewBox="0 0 120 120">
              <defs>
                <path
                  id="badgeCircle"
                  d="M60,60 m-44,0 a44,44 0 1,1 88,0 a44,44 0 1,1 -88,0"
                />
              </defs>
              <text>
                <textPath href="#badgeCircle" startOffset="0%">
                  CAPY LULU · 一句话呈所想 · 灵感制造机 ·
                </textPath>
              </text>
            </svg>
            <span class="spin-badge-core"><AppIcon name="spark" /></span>
          </div>

          <svg class="doodle float-a c-orange art-d1" viewBox="0 0 24 24"><use href="#i-star" /></svg>
          <svg class="doodle float-c c-pink art-d2" viewBox="0 0 24 24"><use href="#i-heart" /></svg>
          <svg class="doodle float-b c-blue art-d3" viewBox="0 0 24 24"><use href="#i-note" /></svg>
          <svg class="doodle float-b c-honey art-d4" viewBox="0 0 24 24"><use href="#i-star" /></svg>
          <svg class="doodle float-a c-pink art-d5" viewBox="0 0 24 24"><use href="#i-heart" /></svg>
          <span class="doodle hand-cut art-cut">CUT!</span>
        </div>
      </div>
    </div>

    <!-- 精选案例：桌面宽屏一行 3 张，分页切换 -->
    <section class="works works-featured home-featured">
      <div class="works-featured-inner">
        <div class="section-head featured-head">
          <div class="section-title-group">
            <h2 class="section-title">
              精选案例<span class="count-bubble pink">{{ featuredResult.total }}</span>
            </h2>
          </div>
          <div class="search-pill">
            <AppIcon name="search" />
            <input
              v-model="featuredQuery.appName"
              type="text"
              placeholder="搜索精选应用"
              aria-label="搜索精选应用"
              @keyup.enter="searchFeatured"
            />
            <button type="button" @click="searchFeatured">搜一下</button>
          </div>
        </div>

        <div v-if="!isLogin" class="home-state">
          <img :src="mascotAvatar" alt="LULU" />
          <h3>登录后发现更多精选应用</h3>
          <p>社区里的好设计都在这里，登录后可以一个个点开体验。</p>
          <button type="button" class="btn btn-primary" @click="requireLogin">
            <AppIcon name="user" />去登录
          </button>
        </div>
        <div v-else-if="featuredLoading" class="home-loading">
          <span class="m-typing"><i></i><i></i><i></i></span>
          LULU 正在挑选好设计…
        </div>
        <div v-else-if="featuredResult.records.length" class="app-grid">
          <article
            v-for="app in featuredResult.records"
            :key="app.id"
            class="app-card sticker featured-card"
            role="button"
            tabindex="0"
            @click="openFeatured(app)"
            @keydown.enter="openFeatured(app)"
          >
            <AppCover :name="app.appName" :cover="app.cover">
              <span class="featured-ribbon"><AppIcon name="star" />精选</span>
            </AppCover>
            <div class="app-body">
              <div class="app-author">
                <span class="app-author-ava" :class="avatarClass(app.userId)">
                  <img v-if="app.userAvatar" :src="app.userAvatar" alt="" />
                  <template v-else>{{ authorInitial(featuredAuthorName(app)) }}</template>
                </span>
                <div class="app-author-text">
                  <h3>{{ app.appName }}</h3>
                  <p class="app-author-name">{{ featuredAuthorName(app) }}</p>
                </div>
              </div>
            </div>
          </article>
        </div>
        <div v-else class="home-state">
          <img :src="mascotAvatar" alt="LULU" />
          <h3>还没有精选应用</h3>
          <p>把好作品部署上线，说不定下一个被精选的就是它。</p>
        </div>

        <div v-if="featuredResult.total > 0" class="pager-row featured-pager">
          <CutePager
            :current="featuredQuery.pageNum"
            :page-size="featuredQuery.pageSize"
            :total="featuredResult.total"
            @change="changeFeaturedPage"
          />
        </div>
      </div>
    </section>
  </div>
</template>
