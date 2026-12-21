<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import logo from '@/assets/logo.png'
import { useUserStore } from '@/stores/user'

interface MenuItemConfig {
  key: string
  label: string
  path: string
}

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

const menuItems = computed<MenuItemConfig[]>(() => {
  const items: MenuItemConfig[] = [
    { key: 'home', label: '首页', path: '/' },
    { key: 'appGenerate', label: '新建应用', path: '/app/generate' },
    { key: 'appList', label: '我的应用', path: '/app/list' },
    { key: 'about', label: '关于', path: '/about' },
  ]
  if (userStore.isAdmin) {
    items.push({ key: 'adminUser', label: '用户管理', path: '/admin/user' })
  }
  return items
})

const menuAntItems = computed(() =>
  menuItems.value.map((item) => ({ key: item.key, label: item.label })),
)

const selectedKeys = computed<string[]>(() => {
  // 详情页 /app/:id 归入"我的应用"，用最长前缀匹配
  const current = menuItems.value
    .filter((item) => item.path !== '/' && route.path.startsWith(item.path))
    .sort((a, b) => b.path.length - a.path.length)[0]
    || menuItems.value.find((item) => item.path === route.path)
  return current ? [current.key] : []
})

function handleMenuClick(info: { key: string | number }) {
  const target = menuItems.value.find((item) => item.key === String(info.key))
  if (target) {
    router.push(target.path)
  }
}

const avatarText = computed(() => {
  const name = userStore.user?.userName || userStore.user?.userAccount || 'U'
  return name.slice(0, 1).toUpperCase()
})

async function handleUserMenuClick(info: { key: string | number }) {
  const key = String(info.key)
  if (key === 'profile') {
    router.push('/profile')
    return
  }
  if (key === 'logout') {
    await userStore.logout()
    message.success('已退出登录')
    router.push('/login')
  }
}

function goLogin() {
  router.push('/login')
}

function goRegister() {
  router.push('/register')
}
</script>

<template>
  <a-layout-header class="global-header">
    <div class="header-inner">
      <div class="header-brand" @click="router.push('/')">
        <img class="brand-logo" :src="logo" alt="logo" />
        <span class="brand-title">AI 代码生成平台</span>
      </div>

      <a-menu
        class="header-menu"
        mode="horizontal"
        :selected-keys="selectedKeys"
        :items="menuAntItems"
        @click="handleMenuClick"
      />

      <div class="header-user">
        <template v-if="userStore.isLogin && userStore.user">
          <a-dropdown trigger="click">
            <div class="user-trigger">
              <a-avatar :size="30" :src="userStore.user.userAvatar || undefined">
                {{ avatarText }}
              </a-avatar>
              <span class="user-name">
                {{ userStore.user.userName || userStore.user.userAccount }}
              </span>
            </div>
            <template #overlay>
              <a-menu @click="handleUserMenuClick">
                <a-menu-item key="profile">个人资料</a-menu-item>
                <a-menu-divider />
                <a-menu-item key="logout">退出登录</a-menu-item>
              </a-menu>
            </template>
          </a-dropdown>
        </template>
        <a-space v-else>
          <a-button size="small" @click="goLogin">登录</a-button>
          <a-button type="primary" size="small" @click="goRegister">注册</a-button>
        </a-space>
      </div>
    </div>
  </a-layout-header>
</template>

<style scoped>
.global-header {
  background: #fff;
  padding: 0 24px;
  border-bottom: 1px solid #f0f0f0;
  position: sticky;
  top: 0;
  z-index: 100;
}

.header-inner {
  display: flex;
  align-items: center;
  max-width: 1200px;
  margin: 0 auto;
  height: 100%;
}

.header-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  flex-shrink: 0;
  margin-right: 24px;
}

.brand-logo {
  width: 32px;
  height: 32px;
}

.brand-title {
  font-size: 16px;
  font-weight: 600;
  color: #1677ff;
  white-space: nowrap;
}

.header-menu {
  flex: 1;
  min-width: 0;
  border-bottom: none;
  background: transparent;
}

.header-user {
  flex-shrink: 0;
  margin-left: auto;
}

.user-trigger {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 6px;
  transition: background-color 0.2s;
}

.user-trigger:hover {
  background: #f5f5f5;
}

.user-name {
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: rgba(0, 0, 0, 0.88);
}

@media (max-width: 768px) {
  .global-header {
    padding: 0 12px;
  }

  .brand-title {
    display: none;
  }

  .header-brand {
    margin-right: 8px;
  }

  .user-name {
    display: none;
  }
}
</style>
