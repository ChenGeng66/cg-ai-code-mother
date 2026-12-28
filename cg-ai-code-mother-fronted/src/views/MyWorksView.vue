<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import AppCover from '@/components/AppCover.vue'
import AppIcon from '@/components/AppIcon.vue'
import CutePager from '@/components/CutePager.vue'
import { getMyAppStatsApi, listMineApi } from '@/api/app'
import { useAppDisplay } from '@/composables/useAppDisplay'
import { useUserStore } from '@/stores/user'
import type { MyAppStats, PlatformApp } from '@/types/app'

type FilterTab = 'all' | 'on' | 'off'

const router = useRouter()
const userStore = useUserStore()
const { timeAgo, modeText, avatarClass } = useAppDisplay()

const activeTab = ref<FilterTab>('all')
const keyword = ref('')
/** 固定每页 4 件 = 1 件主展位 + 3 件「更多小屋」，与一屏一行 3 张对齐 */
const query = reactive({ pageNum: 1, pageSize: 4 })
const records = ref<PlatformApp[]>([])
const total = ref(0)
const stats = ref<MyAppStats>({ total: 0, deployed: 0, notDeployed: 0 })
const loading = ref(true)

const tabs = computed<{ key: FilterTab; label: string; count: number }[]>(() => [
  { key: 'all', label: '全部', count: stats.value.total },
  { key: 'on', label: '已上线', count: stats.value.deployed },
  { key: 'off', label: '未上线', count: stats.value.notDeployed },
])

/** 当前页第一件作品作为主展位，其余进入「更多小屋」 */
const spotlight = computed(() => records.value[0] ?? null)
const others = computed(() => records.value.slice(1))

const displayName = computed(
  () => userStore.user?.userName?.trim() || userStore.user?.userAccount?.trim() || '我',
)

onMounted(() => {
  void loadStats()
  void loadList()
})

async function loadStats() {
  try {
    stats.value = await getMyAppStatsApi()
  } catch {
    // 请求层已统一提示错误
  }
}

function deployedParam(): boolean | undefined {
  if (activeTab.value === 'on') return true
  if (activeTab.value === 'off') return false
  return undefined
}

async function loadList() {
  loading.value = true
  try {
    const result = await listMineApi(
      keyword.value.trim() || undefined,
      query.pageNum,
      query.pageSize,
      deployedParam(),
    )
    records.value = result.records
    total.value = result.total
  } catch {
    // 请求层已统一提示错误
  } finally {
    loading.value = false
  }
}

function changeTab(tab: FilterTab) {
  if (activeTab.value === tab) return
  activeTab.value = tab
  query.pageNum = 1
  void loadList()
}

function search() {
  query.pageNum = 1
  void loadList()
}

function changePage(page: number) {
  query.pageNum = page
  void loadList()
}

function goCreate() {
  router.push({ path: '/', query: { create: '1' } })
}

function openApp(app: PlatformApp) {
  router.push(app.codeGenType === 'vue' ? `/app/project/${app.id}` : `/app/chat/${app.id}`)
}

function isOnline(app: PlatformApp) {
  return app.deployStatus === 'DEPLOYED'
}

function isBuilding(app: PlatformApp) {
  return app.codeGenType === 'vue' && app.buildStatus === 'BUILDING'
}

function isRecent(app: PlatformApp) {
  if (!app.createTime) return false
  const t = new Date(app.createTime).getTime()
  return !Number.isNaN(t) && Date.now() - t < 3 * 24 * 3600 * 1000
}

function updateLabel(app: PlatformApp) {
  const text = timeAgo(app.editTime || app.updateTime || app.createTime)
  return text.includes('-') ? `更新于 ${text}` : `${text}更新`
}

function authorName(app: PlatformApp) {
  return app.userName?.trim() || displayName.value
}

function authorAvatar(app: PlatformApp) {
  return app.userAvatar || userStore.user?.userAvatar || ''
}

function authorInitial(name: string) {
  const text = name.trim()
  return text ? text.slice(0, 1).toUpperCase() : 'U'
}
</script>

<template>
  <div class="mw-page">
    <!-- 标题带 -->
    <section class="mw-hero">
      <div class="mw-shell mw-hero-inner">
        <div class="mw-hero-copy">
          <span class="mw-kicker"><AppIcon name="spark" />MY LITTLE SHELTER · 创作小屋</span>
          <div class="mw-title-row">
            <h1 class="mw-title">我的<span class="hl">作品</span><AppIcon class="mw-title-spark" name="spark" /></h1>
            <span class="mw-seal" :aria-label="`共 ${stats.total} 件作品`">
              <svg class="ring" viewBox="0 0 100 100" aria-hidden="true">
                <circle
                  cx="50"
                  cy="50"
                  r="47"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2.2"
                  stroke-dasharray="3.5 5"
                />
              </svg>
              <span><b>{{ stats.total }}</b><small>件作品</small></span>
            </span>
          </div>
          <p class="mw-sub">每一件，都是你亲手搭起来的小屋。<b>挑一间，继续添砖加瓦。</b></p>
        </div>

        <div class="mw-hero-side">
          <button class="mw-new" type="button" @click="goCreate">
            <span class="mw-new-ic"><AppIcon name="plus" /></span>
            新建作品
          </button>
          <span class="mw-hero-note"><AppIcon name="spark" />一句话，就能再开一间小屋</span>
        </div>
      </div>
      <div class="mw-sun" aria-hidden="true"></div>
    </section>

    <!-- 筛选 + 搜索 -->
    <div class="mw-shell">
      <div class="mw-toolbar">
        <div class="mw-tabs" role="tablist" aria-label="按上线状态筛选">
          <button
            v-for="tab in tabs"
            :key="tab.key"
            class="mw-tab"
            :class="{ active: activeTab === tab.key }"
            type="button"
            role="tab"
            :aria-selected="activeTab === tab.key"
            @click="changeTab(tab.key)"
          >
            {{ tab.label }} <b>{{ tab.count }}</b>
          </button>
        </div>
        <form class="mw-search" role="search" @submit.prevent="search">
          <AppIcon name="search" />
          <input
            v-model="keyword"
            type="text"
            placeholder="搜索我的作品"
            aria-label="搜索我的作品"
          />
          <button class="mw-search-btn" type="submit">搜索</button>
        </form>
      </div>
    </div>

    <div v-if="loading" class="mw-shell mw-empty">
      <span class="home-loading">
        <span class="m-typing"><i></i><i></i><i></i></span>
        LULU 正在翻作品集…
      </span>
    </div>

    <!-- 没有作品（含筛选/搜索无结果）：只显示「暂无」 -->
    <div v-else-if="!records.length" class="mw-shell mw-none-wrap">
      <p class="mw-none">暂无</p>
    </div>

    <template v-else>
      <!-- 最近作品 · 主展位 -->
      <section v-if="spotlight" class="mw-shell mw-spot-wrap" :class="{ solo: !others.length }">
        <article
          class="mw-spot"
          role="button"
          tabindex="0"
          @click="openApp(spotlight)"
          @keydown.enter="openApp(spotlight)"
          @keydown.space.prevent="openApp(spotlight)"
        >
          <div class="mw-spot-cover">
            <AppCover :name="spotlight.appName" :cover="spotlight.cover" />
          </div>
          <div class="mw-spot-info">
            <div class="mw-spot-tags">
              <span class="mw-chip" :class="{ ok: isOnline(spotlight) }">
                <i></i>{{ isOnline(spotlight) ? '已上线' : '未上线' }}
              </span>
              <span v-if="isBuilding(spotlight)" class="mw-chip">
                <i></i>构建中
              </span>
              <span class="mw-chip hot">最新作品</span>
            </div>
            <h2>
              {{ spotlight.appName }}
              <AppIcon class="spark" name="spark" />
            </h2>
            <div v-if="spotlight.initPrompt" class="mw-quote">
              <span class="mw-quote-label"><AppIcon name="msg" />最初的一句话</span>
              <p>{{ spotlight.initPrompt }}</p>
            </div>
            <div class="mw-spot-meta">
              <span class="ava" :class="avatarClass(spotlight.userId)">
                <img v-if="authorAvatar(spotlight)" :src="authorAvatar(spotlight)" alt="" />
                <span v-else class="ava-fallback">{{ authorInitial(authorName(spotlight)) }}</span>
              </span>
              <b>{{ authorName(spotlight) }}</b>
              <span class="sep"></span><span>{{ modeText(spotlight.codeGenType) }}</span>
              <span class="sep"></span><span>{{ updateLabel(spotlight) }}</span>
            </div>
            <div class="mw-spot-cta">
              <button class="mw-primary" type="button" @click.stop="openApp(spotlight)">
                继续创作<AppIcon name="arrow-r" />
              </button>
              <span class="mw-spot-hint">点开，继续和 LULU 一起打磨它</span>
            </div>
          </div>
        </article>
      </section>

      <!-- 更多小屋 -->
      <section v-if="others.length" class="mw-shell mw-more">
        <div class="mw-more-head">
          <h3><AppIcon name="flower" />更多小屋</h3>
          <span class="mw-more-count">{{ others.length }} 件</span>
          <span class="mw-more-sort">按最近创建排序</span>
        </div>

        <div class="mw-grid">
          <article
            v-for="app in others"
            :key="app.id"
            class="mw-card"
            role="button"
            tabindex="0"
            @click="openApp(app)"
            @keydown.enter="openApp(app)"
            @keydown.space.prevent="openApp(app)"
          >
            <div class="mw-cover">
              <AppCover :name="app.appName" :cover="app.cover" />
              <span v-if="isRecent(app)" class="mw-sticker">NEW</span>
            </div>
            <div class="mw-body">
              <div class="mw-title-row">
                <h3>{{ app.appName }}</h3>
                <span class="mw-state" :class="{ ok: isOnline(app) }">
                  <i></i>{{
                    isBuilding(app) ? '构建中' : isOnline(app) ? '已上线' : '未上线'
                  }}
                </span>
                <span class="mw-go"><AppIcon name="arrow-r" /></span>
              </div>
              <div class="mw-meta">
                <span>{{ modeText(app.codeGenType) }}</span><span class="sep"></span>
                <AppIcon name="clock" /><span class="ell">{{ updateLabel(app) }}</span>
              </div>
            </div>
          </article>
        </div>
      </section>

      <!-- 分页 -->
      <div class="mw-shell mw-pager-row">
        <CutePager
          :current="query.pageNum"
          :page-size="query.pageSize"
          :total="total"
          @change="changePage"
        />
      </div>
    </template>
  </div>
</template>

<style scoped>
/* ============================================================
   我的作品 · 作品小屋展厅
   奶油纸底 + 编辑部式大标题 + 最近作品主展位 + 更多小屋画廊
   ============================================================ */
.mw-page {
  --mw-shell: clamp(1180px, 86vw, 1480px);
  --mw-ink: #452A0E;
  --mw-brown: #7C5A32;
  --mw-muted: #A5875C;
  --mw-line: #F0DDB6;
  min-height: calc(100vh - 71px);
  padding-bottom: 24px;
  background-color: #FFF8E4;
  background-image:
    radial-gradient(rgba(230, 185, 100, 0.16) 1.4px, transparent 1.5px),
    linear-gradient(180deg, #FFF7E0 0%, #FFF6E0 42%, #FFF9E8 100%);
  background-size: 26px 26px, 100% 100%;
}
.mw-shell {
  width: 100%;
  max-width: var(--mw-shell);
  margin: 0 auto;
  padding: 0 clamp(20px, 2.3vw, 36px);
}

/* ---------------- 顶部标题带 ---------------- */
.mw-hero { position: relative; padding: clamp(30px, 3.2vw, 46px) 0 clamp(16px, 1.8vw, 24px); overflow: clip; }
.mw-hero::before {
  content: '';
  position: absolute;
  right: clamp(0px, 5vw, 90px);
  top: -160px;
  width: 620px;
  height: 620px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(255, 206, 100, 0.42) 0%, rgba(255, 224, 150, 0.18) 44%, transparent 70%);
  pointer-events: none;
}
.mw-sun {
  position: absolute;
  right: clamp(16px, 4.6vw, 84px);
  top: clamp(12px, 2vw, 32px);
  width: clamp(132px, 11.4vw, 176px);
  aspect-ratio: 1;
  border-radius: 50%;
  border: 2.5px dashed #EFC773;
  background: radial-gradient(circle at 36% 32%, #FFF6D6, #FFE5A2 56%, #FFD272 100%);
  opacity: 0.52;
  pointer-events: none;
}
.mw-hero-inner {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 26px;
  flex-wrap: wrap;
}
.mw-hero-copy { position: relative; min-width: 0; }
.mw-kicker {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-family: var(--font-body);
  font-weight: 800;
  font-size: 12.5px;
  letter-spacing: 2.2px;
  color: #C0852B;
}
.mw-kicker :deep(svg) { width: 14px; height: 14px; color: #F2A93B; }
.mw-title-row { display: flex; align-items: center; gap: clamp(16px, 1.8vw, 26px); margin-top: 10px; }
.mw-title {
  position: relative;
  z-index: 0;
  margin: 0;
  font-family: var(--font-display);
  font-weight: 400;
  font-size: clamp(52px, 5.3vw, 78px);
  line-height: 1;
  letter-spacing: 3px;
  color: var(--mw-ink);
}
.mw-title .hl { position: relative; display: inline-block; }
.mw-title .hl::after {
  content: '';
  position: absolute;
  z-index: -1;
  left: -5%;
  right: -7%;
  bottom: 7%;
  height: 33%;
  border-radius: 99px;
  background: linear-gradient(90deg, #FFDD82, #FFC85C);
  transform: rotate(-1.8deg);
}
.mw-title-spark {
  position: absolute;
  width: 26px;
  height: 26px;
  color: #FFC95E;
  right: -34px;
  top: -6px;
  transform: rotate(12deg);
  filter: drop-shadow(0 1px 0 #fff);
}
.mw-seal {
  position: relative;
  flex-shrink: 0;
  width: 86px;
  height: 86px;
  display: grid;
  place-items: center;
  text-align: center;
  border-radius: 50%;
  border: 2.5px solid #F0C373;
  background: #FFF7E0;
  color: #C47B1C;
  box-shadow: 0 0 0 3px #FFFDF6, 0 0 0 4.5px #F3D9A6, 0 4px 0 rgba(221, 166, 64, 0.3);
  transform: rotate(8deg);
  font-family: var(--font-body);
}
.mw-seal .ring {
  position: absolute;
  inset: 3px;
  width: calc(100% - 6px);
  height: calc(100% - 6px);
  color: #E7B65C;
  animation: mwSpin 26s linear infinite;
}
.mw-seal b {
  display: block;
  font-family: 'Baloo 2', var(--font-display);
  font-size: 30px;
  line-height: 1;
  font-weight: 700;
  color: #C07618;
}
.mw-seal small { display: block; margin-top: 2px; font-size: 10.5px; font-weight: 800; letter-spacing: 1px; color: #A57A3D; }
@keyframes mwSpin { to { transform: rotate(360deg); } }
.mw-sub { margin: 16px 0 0; font-size: 16px; font-weight: 600; color: #97784B; }
.mw-sub b { color: #E08A22; font-weight: 800; }

.mw-hero-side { display: flex; flex-direction: column; align-items: flex-end; gap: 9px; padding-bottom: 4px; }
.mw-new {
  display: inline-flex;
  align-items: center;
  gap: 11px;
  padding: 7px 24px 7px 7px;
  border-radius: 999px;
  border: 2.5px solid #fff;
  background: linear-gradient(180deg, #FFDA7E 0%, #FFB749 100%);
  color: #4C2C07;
  font-family: var(--font-body);
  font-weight: 800;
  font-size: 17px;
  letter-spacing: 0.5px;
  cursor: pointer;
  box-shadow: 0 0 0 2px #F2C36A, 0 5px 0 #DFA53C, 0 16px 24px -8px rgba(200, 130, 30, 0.38);
  transform: rotate(-1.2deg);
  transition: transform 0.22s cubic-bezier(0.22, 1, 0.36, 1), box-shadow 0.22s;
}
.mw-new:hover { transform: translateY(-3px) rotate(0deg); box-shadow: 0 0 0 2px #F2C36A, 0 8px 0 #DFA53C, 0 22px 28px -10px rgba(200, 130, 30, 0.42); }
.mw-new:active { transform: translateY(2px); box-shadow: 0 0 0 2px #F2C36A, 0 2px 0 #DFA53C; }
.mw-new:focus-visible { outline: 3px solid #E39A2E; outline-offset: 4px; }
.mw-new-ic {
  width: 38px;
  height: 38px;
  border-radius: 50%;
  background: #FFFDF5;
  color: #E8911C;
  display: grid;
  place-items: center;
  box-shadow: 0 2px 0 rgba(180, 110, 20, 0.25);
}
.mw-new-ic :deep(svg) { width: 19px; height: 19px; }
.mw-hero-note { display: inline-flex; align-items: center; gap: 6px; font-size: 12.5px; font-weight: 700; color: #B08A54; }
.mw-hero-note :deep(svg) { width: 14px; height: 14px; color: #E9A23A; }

/* ---------------- 筛选 + 搜索 ---------------- */
.mw-toolbar {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 18px;
  flex-wrap: wrap;
  margin-top: clamp(12px, 1.4vw, 18px);
}
.mw-tabs { display: flex; align-items: center; gap: clamp(14px, 2vw, 26px); }
.mw-tab {
  position: relative;
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  padding: 8px 2px 12px;
  border: 0;
  background: transparent;
  cursor: pointer;
  font-family: var(--font-body);
  font-weight: 800;
  font-size: 16.5px;
  color: #B09264;
  transition: color 0.2s;
}
.mw-tab b {
  font-family: 'Baloo 2', var(--font-display);
  font-weight: 700;
  font-size: 12.5px;
  line-height: 1;
  padding: 3px 7px 2px;
  border-radius: 99px;
  background: #F5E6C6;
  color: #A17A45;
  transition: 0.2s;
}
.mw-tab:hover { color: #7C5A32; }
.mw-tab.active { color: var(--mw-ink); }
.mw-tab.active::after {
  content: '';
  position: absolute;
  left: -2px;
  right: -2px;
  bottom: 3px;
  height: 6px;
  border-radius: 99px;
  background: linear-gradient(90deg, #FFDD82, #FFC158);
  transform: rotate(-1.2deg);
  box-shadow: 0 1px 0 rgba(210, 150, 50, 0.3);
}
.mw-tab.active b { background: #FFD877; color: #6E470F; }
.mw-tab:focus-visible { outline: 3px solid #E39A2E; outline-offset: 2px; border-radius: 8px; }

.mw-search {
  display: flex;
  align-items: center;
  gap: 8px;
  width: clamp(250px, 24vw, 330px);
  height: 44px;
  padding: 0 6px 0 14px;
  border-radius: 999px;
  background: #FFFDF7;
  border: 1.5px solid #F0DAB4;
  box-shadow: 0 2px 0 #F0D9B0, 0 10px 18px -12px rgba(160, 110, 40, 0.4);
  transition: border-color 0.2s, box-shadow 0.2s;
}
.mw-search:focus-within { border-color: #EFBC64; box-shadow: 0 0 0 3px rgba(255, 208, 110, 0.45), 0 2px 0 #F0D9B0; }
.mw-search > :deep(svg) { width: 18px; height: 18px; color: #C29A5F; flex-shrink: 0; }
.mw-search input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: 0;
  background: transparent;
  font-family: var(--font-body);
  font-size: 14px;
  font-weight: 600;
  color: var(--mw-ink);
}
.mw-search input::placeholder { color: #C0A67D; font-weight: 600; }
.mw-search-btn {
  flex-shrink: 0;
  padding: 7px 16px;
  border: 0;
  border-radius: 999px;
  background: linear-gradient(180deg, #FFD772, #F8AC3F);
  color: #5B3A18;
  font-family: var(--font-body);
  font-weight: 800;
  font-size: 13px;
  cursor: pointer;
  box-shadow: 0 2px 0 #DC9B36;
  transition: transform 0.15s;
}
.mw-search-btn:hover { transform: translateY(-1px); }
.mw-search-btn:active { transform: translateY(1px); box-shadow: none; }
.mw-search-btn:focus-visible { outline: 3px solid #E39A2E; outline-offset: 2px; }

/* ---------------- 状态（加载 / 空） ---------------- */
.mw-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 56px 20px 70px;
  text-align: center;
}
.mw-empty .home-loading { margin: 0; }
/* 筛选/搜索无结果：极简「暂无」 */
.mw-none-wrap {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px 20px 72px;
}
.mw-none {
  margin: 0;
  font-family: var(--font-body);
  font-size: 15px;
  font-weight: 800;
  letter-spacing: 4px;
  color: #B99865;
}

/* ---------------- 最近作品 · 主展位 ---------------- */
.mw-spot-wrap { margin-top: clamp(18px, 2vw, 26px); }
.mw-spot {
  position: relative;
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(0, 0.85fr);
  padding: 13px;
  border-radius: 34px;
  border: 2.5px solid #fff;
  background: linear-gradient(135deg, #FFFDF7 0%, #FFF9EC 100%);
  box-shadow: 0 0 0 2px #F1D9AE, 0 6px 0 #EFD2A0, 0 36px 54px -28px rgba(150, 95, 25, 0.55);
  cursor: pointer;
  transition: transform 0.3s cubic-bezier(0.22, 1, 0.36, 1), box-shadow 0.3s;
}
.mw-spot:hover {
  transform: translateY(-4px);
  box-shadow: 0 0 0 2px #F2C97C, 0 8px 0 #EDC98A, 0 40px 58px -28px rgba(150, 95, 25, 0.6);
}
.mw-spot:focus-visible { outline: 3px solid #E39A2E; outline-offset: 4px; }
.mw-spot-cover {
  position: relative;
  min-width: 0;
  min-height: clamp(300px, 28vw, 416px);
  border-radius: 24px;
  overflow: hidden;
  background: #FFEFC9;
  container-type: inline-size;
}
.mw-spot-cover :deep(.app-cover) {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  aspect-ratio: auto;
  border-radius: inherit;
  box-shadow: none;
}
.mw-spot-info {
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 22px clamp(22px, 2.4vw, 38px) 22px clamp(24px, 2.6vw, 42px);
  min-width: 0;
}
.mw-spot-tags { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.mw-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 11px;
  border-radius: 999px;
  font-size: 12.5px;
  font-weight: 800;
  background: #FFF3D8;
  color: #9B7A48;
  white-space: nowrap;
}
.mw-chip i { width: 7px; height: 7px; border-radius: 50%; background: currentColor; flex-shrink: 0; }
.mw-chip.ok { background: #E3F2FF; color: #2F74BC; box-shadow: inset 0 0 0 1px #C4E0FB; }
.mw-chip.hot { background: linear-gradient(180deg, #FFE39A, #FFD06A); color: #7A4A0E; box-shadow: inset 0 0 0 1px #F1C469; transform: rotate(-1.5deg); }

.mw-spot-info h2 {
  position: relative;
  display: inline-block;
  align-self: flex-start;
  margin: 14px 0 0;
  font-family: var(--font-display);
  font-weight: 400;
  font-size: clamp(34px, 3.1vw, 46px);
  line-height: 1.08;
  letter-spacing: 1.5px;
  color: #432708;
  overflow-wrap: anywhere;
}
.mw-spot-info h2 :deep(.spark) {
  position: absolute;
  right: -30px;
  top: -8px;
  width: 22px;
  height: 22px;
  color: #FFC95E;
  transform: rotate(10deg);
}
.mw-quote {
  margin: 16px 0 0;
  padding: 11px 16px 12px;
  border-radius: 16px;
  background: #FFF5DF;
  border: 1.5px dashed #EBCF9C;
}
.mw-quote-label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 11px;
  font-weight: 800;
  letter-spacing: 1.6px;
  color: #BE9455;
}
.mw-quote-label :deep(svg) { width: 12px; height: 12px; color: #E0A64A; }
.mw-quote p {
  margin: 4px 0 0;
  font-size: 15.5px;
  font-weight: 600;
  line-height: 1.65;
  color: var(--mw-brown);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.mw-spot-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 16px;
  font-size: 13.5px;
  font-weight: 700;
  color: var(--mw-muted);
  white-space: nowrap;
  overflow: hidden;
}
.mw-spot-meta .ava, .mw-meta .ava {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  overflow: hidden;
  border: 2px solid #fff;
  box-shadow: 0 0 0 1.5px #F0D6A4;
  flex-shrink: 0;
  display: inline-grid;
  place-items: center;
}
.mw-spot-meta .ava img, .mw-meta .ava img { width: 100%; height: 100%; object-fit: cover; display: block; }
.mw-spot-meta .ava.p1, .mw-meta .ava.p1 { background: linear-gradient(180deg, #FFB6C6, #FF8FA8); }
.mw-spot-meta .ava.p2, .mw-meta .ava.p2 { background: linear-gradient(180deg, #FFD46E, #F5A83A); }
.mw-spot-meta .ava.p3, .mw-meta .ava.p3 { background: linear-gradient(180deg, #A9D1FB, #7FB6F2); }
.mw-spot-meta .ava.p4, .mw-meta .ava.p4 { background: linear-gradient(180deg, #F7B98A, #EE9354); }
.ava-fallback { font-family: var(--font-display); font-size: 13px; line-height: 1; color: #fff; }
.mw-spot-meta b { color: #6E4E26; font-weight: 800; }
.sep { width: 3px; height: 3px; border-radius: 50%; background: #D5BC92; flex-shrink: 0; display: inline-block; }
.mw-spot-cta { display: flex; align-items: center; gap: 16px; margin-top: 22px; flex-wrap: wrap; }
.mw-primary {
  display: inline-flex;
  align-items: center;
  gap: 9px;
  padding: 13px 24px;
  border: 0;
  border-radius: 999px;
  background: linear-gradient(180deg, #FFC862, #F7A43A);
  color: #442705;
  font-family: var(--font-body);
  font-weight: 800;
  font-size: 16px;
  cursor: pointer;
  box-shadow: 0 4px 0 #D9861F, 0 16px 22px -10px rgba(225, 140, 40, 0.6);
  transition: transform 0.2s cubic-bezier(0.22, 1, 0.36, 1), box-shadow 0.2s;
}
.mw-primary:hover { transform: translateY(-2px); box-shadow: 0 6px 0 #D9861F, 0 20px 26px -10px rgba(225, 140, 40, 0.62); }
.mw-primary:active { transform: translateY(2px); box-shadow: 0 2px 0 #D9861F; }
.mw-primary:focus-visible { outline: 3px solid #E39A2E; outline-offset: 3px; }
.mw-primary :deep(svg) { width: 18px; height: 18px; transition: transform 0.2s; }
.mw-primary:hover :deep(svg) { transform: translateX(3px); }
.mw-spot-hint { font-size: 12.5px; font-weight: 700; color: #B3925F; }

/* ---------------- 更多小屋 ---------------- */
.mw-more { margin-top: clamp(30px, 3.2vw, 46px); }
.mw-more-head { display: flex; align-items: center; gap: 10px; margin-bottom: 16px; }
.mw-more-head h3 {
  margin: 0;
  display: inline-flex;
  align-items: center;
  gap: 9px;
  font-family: var(--font-display);
  font-weight: 400;
  font-size: 27px;
  letter-spacing: 1px;
  color: var(--mw-ink);
}
.mw-more-head h3 :deep(svg) { width: 18px; height: 18px; color: #F2A93B; }
.mw-more-count {
  font-family: 'Baloo 2', sans-serif;
  font-size: 13px;
  font-weight: 700;
  color: #A57A3D;
  padding: 2px 9px;
  border-radius: 99px;
  background: #FFF0D2;
}
.mw-more-sort { margin-left: auto; font-size: 12.5px; font-weight: 700; color: #B3925F; }
.mw-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: clamp(18px, 1.8vw, 26px); align-items: stretch; }

.mw-card {
  position: relative;
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 10px;
  border-radius: 26px;
  border: 2.5px solid #fff;
  background: #FFFDF7;
  cursor: pointer;
  text-align: left;
  box-shadow: 0 0 0 1.5px #F1DAB0, 0 4px 0 #EFD3A3, 0 20px 30px -20px rgba(150, 95, 25, 0.45);
  transition: transform 0.32s cubic-bezier(0.22, 1, 0.36, 1), box-shadow 0.32s;
}
.mw-card:hover {
  transform: translateY(-6px);
  box-shadow: 0 0 0 2px #F2C97C, 0 8px 0 #EDC98A, 0 30px 42px -20px rgba(150, 95, 25, 0.55);
}
.mw-card:focus-visible { outline: 3px solid #F2A93B; outline-offset: 3px; }
.mw-cover {
  position: relative;
  aspect-ratio: 16 / 10;
  border-radius: 18px;
  overflow: hidden;
  background: #FFEFC9;
  container-type: inline-size;
}
.mw-cover :deep(.app-cover) {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  aspect-ratio: auto;
  border-radius: inherit;
  box-shadow: none;
}
.mw-cover :deep(.site-poster) { transition: transform 0.5s cubic-bezier(0.22, 1, 0.36, 1); }
.mw-card:hover .mw-cover :deep(.site-poster) { transform: scale(1.035); }
.mw-cover :deep(img) { transition: transform 0.5s cubic-bezier(0.22, 1, 0.36, 1); }
.mw-card:hover .mw-cover :deep(img) { transform: scale(1.035); }
.mw-sticker {
  position: absolute;
  bottom: 10px;
  left: 10px;
  z-index: 6;
  padding: 3px 9px 2px;
  border-radius: 9px;
  background: linear-gradient(180deg, #FFE391, #FFCB5F);
  border: 1.5px solid #fff;
  color: #7A4A0E;
  font-family: 'Baloo 2', sans-serif;
  font-size: 10.5px;
  font-weight: 800;
  letter-spacing: 0.6px;
  transform: rotate(-6deg);
  box-shadow: 0 2px 0 #E3AC45;
}
.mw-body { padding: 12px 8px 5px; display: flex; flex-direction: column; gap: 7px; min-width: 0; }
.mw-title-row { display: flex; align-items: center; gap: 8px; }
.mw-title-row h3 {
  flex: 1;
  min-width: 0;
  margin: 0;
  font-family: var(--font-display);
  font-weight: 400;
  font-size: 21px;
  letter-spacing: 0.5px;
  line-height: 1.2;
  color: #462A0D;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.mw-state {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 8px;
  border-radius: 99px;
  font-size: 11px;
  font-weight: 800;
  background: #FFF3D8;
  color: #9B7A48;
  white-space: nowrap;
}
.mw-state i { width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
.mw-state.ok { background: #E3F2FF; color: #2F74BC; box-shadow: inset 0 0 0 1px #C4E0FB; }
.mw-go {
  flex-shrink: 0;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  background: #FFF1D4;
  color: #C68A2E;
  transition: all 0.28s cubic-bezier(0.22, 1, 0.36, 1);
}
.mw-go :deep(svg) { width: 16px; height: 16px; }
.mw-card:hover .mw-go {
  background: linear-gradient(180deg, #FFC862, #F7A43A);
  color: #fff;
  transform: rotate(-8deg) scale(1.06);
  box-shadow: 0 3px 0 #DB8C27;
}
.mw-meta {
  display: flex;
  align-items: center;
  gap: 7px;
  font-size: 12.5px;
  font-weight: 700;
  color: var(--mw-muted);
  white-space: nowrap;
  overflow: hidden;
}
.mw-meta :deep(svg) { width: 13px; height: 13px; color: #C0A273; flex-shrink: 0; }
.mw-meta .ell { overflow: hidden; text-overflow: ellipsis; }

/* ---------------- 分页 ---------------- */
.mw-pager-row {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-top: 34px;
  min-height: 42px;
}
.mw-pager-row :deep(.pager) { margin-top: 0; }

/* ---------------- 响应式 ---------------- */
@media (max-width: 1180px) {
  .mw-spot-info { padding: 20px 22px 20px 26px; }
  .mw-spot-info h2 { font-size: clamp(32px, 3.6vw, 40px); }
  .mw-more-head h3 { font-size: 25px; }
}
@media (max-width: 1024px) {
  .mw-spot { grid-template-columns: 1fr; gap: 4px; }
  .mw-spot-cover { min-height: 0; aspect-ratio: 16 / 9; }
  .mw-spot-info { padding: 16px 18px 18px; }
  .mw-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 720px) {
  .mw-page { min-height: 0; }
  .mw-hero-inner { align-items: flex-start; flex-direction: column; gap: 16px; }
  .mw-hero-side { flex-direction: row; align-items: center; gap: 12px; flex-wrap: wrap; }
  .mw-title { font-size: 48px; }
  .mw-seal { width: 68px; height: 68px; }
  .mw-seal b { font-size: 24px; }
  .mw-title-spark { right: -26px; width: 20px; height: 20px; }
  .mw-sun { display: none; }
  .mw-grid { grid-template-columns: 1fr; }
  .mw-spot { border-radius: 26px; padding: 9px; }
  .mw-spot-cover { border-radius: 19px; }
  .mw-body { padding: 11px 6px 5px; }
  .mw-title-row h3 { font-size: 20px; }
  .mw-tabs { gap: 16px; }
  .mw-tab { font-size: 15px; }
  .mw-search { width: 100%; }
  .mw-more-sort { display: none; }
}
@media (prefers-reduced-motion: reduce) {
  .mw-seal .ring { animation: none; }
  .mw-card, .mw-cover :deep(.site-poster), .mw-cover :deep(img), .mw-new, .mw-primary, .mw-go, .mw-spot {
    transition: none;
  }
}

/* ============================================================
   一屏化（对齐首页）：桌面宽屏且高度足够时整页锁定一屏
   标题带压缩 → 工具条 → 主展位（定高）→ 更多小屋（吃掉剩余高度）→ 分页
   ============================================================ */
@media (min-width: 1025px) and (min-height: 720px) {
  .mw-page {
    height: calc(100vh - 71px);
    min-height: 0;
    padding-bottom: 0;
    display: flex;
    flex-direction: column;
    overflow: hidden;
  }

  /* 标题带压缩 */
  .mw-hero { flex: 0 0 auto; padding: clamp(8px, 1.6vh, 18px) 0 clamp(4px, 1vh, 10px); }
  .mw-hero-inner { align-items: center; flex-wrap: nowrap; gap: 18px; }
  .mw-kicker { font-size: 11px; letter-spacing: 1.5px; gap: 5px; }
  .mw-kicker :deep(svg) { width: 12px; height: 12px; }
  .mw-title-row { margin-top: clamp(2px, .7vh, 8px); gap: clamp(12px, 1.4vw, 20px); }
  .mw-title { font-size: clamp(34px, 5vh, 54px); letter-spacing: 2px; }
  .mw-title-spark { width: 17px; height: 17px; right: -20px; top: -4px; }
  .mw-seal { width: clamp(46px, 6.2vh, 62px); height: clamp(46px, 6.2vh, 62px); border-width: 2px; }
  .mw-seal b { font-size: clamp(17px, 2.4vh, 24px); }
  .mw-seal small { font-size: 8.5px; letter-spacing: .5px; }
  .mw-sub { margin-top: clamp(4px, .9vh, 10px); font-size: clamp(12px, 1.6vh, 14px); }
  .mw-hero-side { flex-direction: row; align-items: center; gap: 14px; padding-bottom: 0; }
  .mw-new {
    padding: 5px 18px 5px 5px;
    gap: 8px;
    font-size: 14.5px;
    border-width: 2px;
    box-shadow: 0 0 0 2px #F2C36A, 0 4px 0 #DFA53C, 0 12px 18px -8px rgba(200, 130, 30, 0.38);
  }
  .mw-new-ic { width: 30px; height: 30px; }
  .mw-new-ic :deep(svg) { width: 15px; height: 15px; }
  .mw-hero-note { font-size: 11.5px; }
  .mw-sun { width: clamp(92px, 12.5vh, 130px); right: clamp(16px, 4vw, 72px); top: 6px; }

  /* 筛选 + 搜索：压成紧凑一行 */
  .mw-toolbar { flex-wrap: nowrap; margin-top: 0; gap: 12px; }
  .mw-tabs { gap: clamp(12px, 1.6vw, 22px); }
  .mw-tab { font-size: clamp(13px, 1.8vh, 15px); padding: 4px 2px 8px; }
  .mw-tab b { font-size: 11px; padding: 2px 6px 1px; }
  .mw-search { width: clamp(220px, 21vw, 300px); height: clamp(34px, 4.6vh, 40px); padding: 0 5px 0 12px; }
  .mw-search > :deep(svg) { width: 15px; height: 15px; }
  .mw-search input { font-size: 13px; }
  .mw-search-btn { padding: 6px 13px; font-size: 12px; }

  /* 主展位：固定高度，信息区压缩 */
  .mw-spot-wrap { flex: 0 0 auto; margin-top: clamp(8px, 1.4vh, 14px); }
  .mw-spot-wrap.solo { flex: 1 1 auto; min-height: 0; display: flex; align-items: center; }
  .mw-spot { height: clamp(220px, 30vh, 320px); padding: clamp(7px, 1vh, 10px); border-radius: 26px; }
  .mw-spot-wrap.solo .mw-spot { flex: 1; height: clamp(240px, 46vh, 460px); min-height: 0; max-height: 100%; }
  .mw-spot-cover { min-height: 0; border-radius: 18px; }
  .mw-spot-info { padding: clamp(8px, 1.4vh, 16px) clamp(20px, 2.2vw, 36px); }
  .mw-chip { padding: 4px 10px; font-size: 11.5px; }
  .mw-spot-info h2 { margin-top: clamp(6px, 1.1vh, 12px); font-size: clamp(24px, 3.3vh, 36px); letter-spacing: 1px; }
  .mw-quote { margin-top: clamp(6px, 1.1vh, 12px); padding: 8px 13px 9px; border-radius: 13px; }
  .mw-quote p { margin-top: 3px; font-size: clamp(12px, 1.7vh, 14px); line-height: 1.55; }
  .mw-spot-meta { margin-top: clamp(6px, 1.1vh, 12px); font-size: 12px; }
  .mw-spot-meta .ava { width: 24px; height: 24px; }
  .mw-spot-cta { margin-top: clamp(8px, 1.3vh, 14px); gap: 12px; }
  .mw-primary {
    padding: clamp(8px, 1.1vh, 11px) clamp(16px, 1.4vw, 20px);
    font-size: 14px;
    gap: 7px;
    box-shadow: 0 3px 0 #D9861F, 0 12px 18px -10px rgba(225, 140, 40, 0.6);
  }
  .mw-primary :deep(svg) { width: 15px; height: 15px; }
  .mw-spot-hint { font-size: 11.5px; }

  /* 更多小屋：卡片封面吃掉剩余高度 */
  .mw-more {
    flex: 1 1 auto;
    min-height: 0;
    margin-top: clamp(12px, 2vh, 20px);
    display: flex;
    flex-direction: column;
  }
  .mw-more-head { flex-shrink: 0; margin-bottom: clamp(6px, 1.1vh, 10px); }
  .mw-more-head h3 { font-size: clamp(18px, 2.4vh, 24px); gap: 6px; }
  .mw-more-head h3 :deep(svg) { width: 15px; height: 15px; }
  .mw-more-count { font-size: 11.5px; padding: 1px 8px; }
  .mw-more-sort { font-size: 11.5px; }
  .mw-grid { flex: 1 1 auto; min-height: 0; gap: clamp(14px, 1.4vw, 22px); }
  .mw-card { min-height: 0; padding: clamp(6px, .9vh, 9px); border-radius: 22px; }
  .mw-cover { flex: 1 1 auto; aspect-ratio: auto; min-height: 96px; border-radius: 15px; }
  .mw-body { flex: 0 0 auto; padding: clamp(5px, .9vh, 9px) 5px 2px; gap: 4px; }
  .mw-title-row h3 { font-size: clamp(16px, 2.1vh, 20px); }
  .mw-go { width: 28px; height: 28px; }
  .mw-go :deep(svg) { width: 13px; height: 13px; }
  .mw-meta { font-size: 11.5px; }
  .mw-sticker { bottom: 7px; left: 7px; font-size: 9.5px; }

  /* 分页：居中紧凑 */
  .mw-pager-row {
    flex: 0 0 auto;
    margin-top: clamp(8px, 1.5vh, 14px);
    min-height: 0;
    padding-top: 2px;
    padding-bottom: clamp(6px, 1.4vh, 12px);
  }
  .mw-pager-row :deep(.pager) { gap: 6px; }
  .mw-pager-row :deep(.pager-btn) {
    min-width: 30px;
    height: 30px;
    padding: 0 8px;
    border-width: 2px;
    border-radius: 11px;
    font-size: 12.5px;
    box-shadow: 0 0 0 1.5px #EFD7A8, 0 2px 0 #EBD1A2;
  }
  .mw-pager-row :deep(.pager-btn svg) { width: 13px; height: 13px; }

  /* 加载 / 空态：占满剩余空间居中 */
  .mw-empty { flex: 1 1 auto; min-height: 0; justify-content: center; padding-top: 0; padding-bottom: 0; }
}
</style>
