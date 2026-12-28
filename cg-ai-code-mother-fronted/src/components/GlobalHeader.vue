<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import AppIcon from '@/components/AppIcon.vue'
import mascotAvatar from '@/assets/mascot-avatar.jpg'
import { useUserStore } from '@/stores/user'

interface MenuItemConfig {
  key: string
  label: string
  path: string
  icon: string
}

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const menuItems = computed<MenuItemConfig[]>(() => {
  const items: MenuItemConfig[] = [
    { key: 'home', label: '首页', path: '/', icon: 'home' },
    { key: 'myWorks', label: '我的作品', path: '/my-works', icon: 'star-face' },
  ]
  if (userStore.isAdmin) {
    items.push({ key: 'adminApp', label: '应用管理', path: '/admin/app', icon: 'grid' })
    items.push({ key: 'adminUser', label: '用户管理', path: '/admin/user', icon: 'user' })
    items.push({ key: 'adminChat', label: '对话监管', path: '/admin/chat', icon: 'msg' })
  }
  return items
})

const activeKey = computed(() => {
  const current = route.path
  if (current === '/') return 'home'
  if (current.startsWith('/my-works')) return 'myWorks'
  if (current.startsWith('/admin/app')) return 'adminApp'
  if (current.startsWith('/admin/user')) return 'adminUser'
  if (current.startsWith('/admin/chat')) return 'adminChat'
  return ''
})

const displayName = computed(
  () => userStore.user?.userName || userStore.user?.userAccount || '用户',
)

const avatarText = computed(() => displayName.value.slice(0, 1).toUpperCase())

function goProfile() {
  router.push('/profile')
}

async function handleLogout() {
  await userStore.logout()
  message.success('已退出登录')
  router.push('/login')
}

function goLogin() {
  router.push('/login')
}

function goRegister() {
  router.push('/register')
}
</script>

<template>
  <header class="topbar">
    <div class="topbar-inner">
      <a class="brand" href="/" aria-label="回到首页" @click.prevent="router.push('/')">
        <span class="brand-badge">
          <img :src="mascotAvatar" alt="LULU 头像" />
          <i class="brand-spark"><AppIcon name="spark" /></i>
        </span>
        <span class="brand-text">
          <b>AI 代码生成平台</b>
        </span>
      </a>

      <nav class="main-nav" aria-label="主导航">
        <button
          v-for="item in menuItems"
          :key="item.key"
          class="nav-pill"
          :class="{ active: activeKey === item.key }"
          type="button"
          @click="router.push(item.path)"
        >
          <AppIcon :name="item.icon" />{{ item.label }}
        </button>
      </nav>

      <div class="topbar-right">
        <template v-if="userStore.isLogin && userStore.user">
          <a-dropdown :trigger="['click']" placement="bottomRight">
            <button class="user-chip" type="button">
              <span class="user-avatar">
                <img v-if="userStore.user.userAvatar" :src="userStore.user.userAvatar" alt="" />
                <span v-else class="user-avatar-fallback">{{ avatarText }}</span>
              </span>
              <span class="user-chip-name">{{ displayName }}</span>
              <span class="role-tag" :class="{ blue: !userStore.isAdmin }">
                {{ userStore.isAdmin ? '管理员' : '普通用户' }}
              </span>
            </button>
            <template #overlay>
              <div class="user-dropdown">
                <button class="user-dropdown-item" type="button" @click="goProfile">
                  <AppIcon name="user" />个人资料
                </button>
                <div class="user-dropdown-divider"></div>
                <button class="user-dropdown-item danger" type="button" @click="handleLogout">
                  <AppIcon name="close" />退出登录
                </button>
              </div>
            </template>
          </a-dropdown>
        </template>
        <div v-else class="guest-actions" style="display: flex">
          <button class="btn btn-ghost btn-sm" type="button" @click="goLogin">登录</button>
          <button class="btn btn-primary btn-sm" type="button" @click="goRegister">注册</button>
        </div>
      </div>
    </div>
  </header>
</template>

<style scoped>
.user-avatar-fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 100%;
  color: #8a5e25;
  font-family: var(--font-display);
  font-size: 17px;
  line-height: 1;
}

.user-chip-name {
  max-width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

@media (max-width: 768px) {
  .nav-pill {
    padding: 8px 10px;
    font-size: 13px;
  }

  .user-chip-name {
    display: none;
  }
}

@media (max-width: 560px) {
  .topbar-inner {
    gap: 10px;
    padding: 0 12px;
  }

  .brand-text {
    display: none;
  }

  .main-nav {
    gap: 0;
  }

  .nav-pill {
    padding: 7px 8px;
  }

  .perm-role-tag {
    display: none;
  }
}
</style>
