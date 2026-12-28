import { createRouter, createWebHistory } from 'vue-router'
import { message } from 'ant-design-vue'
import { useUserStore } from '@/stores/user'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    requiresAuth?: boolean
    requiresAdmin?: boolean
    workspace?: boolean
    fullBleed?: boolean
  }
}

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      name: 'home',
      component: () => import('@/views/HomeView.vue'),
      meta: { title: '首页' },
    },
    // 旧版 AI 生成链路入口已下线：统一回到平台化应用首页创建
    { path: '/generate', redirect: '/' },
    { path: '/app/generate', redirect: '/' },
    { path: '/app/list', redirect: '/' },
    {
      path: '/my-works',
      name: 'myWorks',
      component: () => import('@/views/MyWorksView.vue'),
      meta: { title: '我的作品', requiresAuth: true },
    },
    {
      path: '/app/chat/:id',
      name: 'appChat',
      component: () => import('@/views/AppChatView.vue'),
      meta: { title: '应用对话', requiresAuth: true, workspace: true },
    },
    {
      path: '/app/project/:id',
      name: 'projectWorkbench',
      component: () => import('@/views/ProjectWorkbenchView.vue'),
      meta: { title: '工程项目工作台', requiresAuth: true, workspace: true },
    },
    {
      path: '/app/platform/:id',
      name: 'platformAppDetail',
      component: () => import('@/views/PlatformAppDetailView.vue'),
      meta: { title: '应用详情', requiresAuth: true, workspace: true },
    },
    {
      path: '/app/edit/:id',
      name: 'appEdit',
      component: () => import('@/views/AppEditView.vue'),
      meta: { title: '编辑应用', requiresAuth: true },
    },
    {
      path: '/app/:id',
      name: 'appDetail',
      component: () => import('@/views/AppDetailView.vue'),
      meta: { title: '应用详情', requiresAuth: true },
    },
    {
      path: '/about',
      redirect: '/',
    },
    {
      path: '/about/design',
      name: 'styleGuide',
      component: () => import('@/views/StyleGuideView.vue'),
      meta: { title: '设计语言' },
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/LoginView.vue'),
      meta: { title: '登录' },
    },
    {
      path: '/register',
      name: 'register',
      component: () => import('@/views/RegisterView.vue'),
      meta: { title: '注册' },
    },
    {
      path: '/profile',
      name: 'profile',
      component: () => import('@/views/ProfileView.vue'),
      meta: { title: '个人资料', requiresAuth: true },
    },
    {
      path: '/admin/app',
      name: 'adminApp',
      component: () => import('@/views/AdminAppView.vue'),
      meta: { title: '应用管理', requiresAuth: true, requiresAdmin: true },
    },
    {
      path: '/admin/user',
      name: 'adminUser',
      component: () => import('@/views/AdminUserView.vue'),
      meta: { title: '用户管理', requiresAuth: true, requiresAdmin: true },
    },
    {
      path: '/admin/chat',
      name: 'adminChat',
      component: () => import('@/views/AdminChatView.vue'),
      meta: { title: '对话监管', requiresAuth: true, requiresAdmin: true },
    },
  ],
})

router.beforeEach(async (to) => {
  const userStore = useUserStore()

  // 刷新后本地有 Token 但内存无用户信息：先拉取当前用户
  if (userStore.token && !userStore.user) {
    try {
      await userStore.fetchCurrent()
    } catch {
      // 40100 已由请求拦截器清理 Token 并跳转；其余错误保留 Token 交由页面处理
    }
  }

  const loggedIn = userStore.isLogin && Boolean(userStore.user)

  if (to.meta.requiresAuth && !loggedIn) {
    message.warning('请先登录')
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  if (to.meta.requiresAdmin && !userStore.isAdmin) {
    message.error('无权限访问该页面')
    return '/'
  }

  if ((to.path === '/login' || to.path === '/register') && loggedIn) {
    return '/'
  }

  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} - AI 代码生成平台` : 'AI 代码生成平台'
})

export default router
