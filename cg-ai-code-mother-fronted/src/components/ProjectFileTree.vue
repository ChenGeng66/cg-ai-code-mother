<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { AppFile } from '@/types/app'

/**
 * 工程源码文件树（纯前端按路径分层，只读）。
 * 目录在前、文件在后，按名称排序；默认展开顶层目录，点击文件触发 select。
 */
const props = defineProps<{
  files: AppFile[]
  activePath?: string
}>()

const emit = defineEmits<{
  (e: 'select', path: string): void
}>()

interface TreeNode {
  name: string
  path: string
  isDir: boolean
  children: TreeNode[]
}

interface TreeRow {
  key: string
  name: string
  path: string
  isDir: boolean
  depth: number
}

const expanded = ref<Set<string>>(new Set())

function buildTree(files: AppFile[]): TreeNode[] {
  const root: TreeNode = { name: '', path: '', isDir: true, children: [] }
  for (const file of files) {
    const parts = (file.path || '').split('/').filter(Boolean)
    if (!parts.length) continue
    let node = root
    let acc = ''
    parts.forEach((part, index) => {
      acc = acc ? `${acc}/${part}` : part
      const isDir = index < parts.length - 1
      let child = node.children.find((item) => item.name === part && item.isDir === isDir)
      if (!child) {
        child = { name: part, path: acc, isDir, children: [] }
        node.children.push(child)
      }
      node = child
    })
  }
  const sortNodes = (nodes: TreeNode[]): TreeNode[] => {
    nodes.sort((a, b) => {
      if (a.isDir !== b.isDir) return a.isDir ? -1 : 1
      return a.name.localeCompare(b.name)
    })
    nodes.forEach((node) => sortNodes(node.children))
    return nodes
  }
  return sortNodes(root.children)
}

const tree = computed(() => buildTree(props.files))

function ancestorsOf(path?: string) {
  if (!path) return []
  const parts = path.split('/').filter(Boolean)
  const dirs: string[] = []
  let acc = ''
  for (let i = 0; i < parts.length - 1; i += 1) {
    acc = acc ? `${acc}/${parts[i]}` : (parts[i] as string)
    dirs.push(acc)
  }
  return dirs
}

/** 默认展开顶层目录 + 当前选中文件的祖先目录 */
function initExpanded() {
  const next = new Set<string>()
  for (const node of tree.value) {
    if (node.isDir && !node.path.includes('/')) next.add(node.path)
  }
  for (const dir of ancestorsOf(props.activePath)) next.add(dir)
  expanded.value = next
}

watch(
  () => props.files,
  () => initExpanded(),
  { immediate: true },
)

watch(
  () => props.activePath,
  (path) => {
    const dirs = ancestorsOf(path)
    if (!dirs.length) return
    const next = new Set(expanded.value)
    dirs.forEach((dir) => next.add(dir))
    expanded.value = next
  },
)

const rows = computed<TreeRow[]>(() => {
  const out: TreeRow[] = []
  const walk = (nodes: TreeNode[], depth: number) => {
    for (const node of nodes) {
      out.push({ key: `${node.isDir ? 'd' : 'f'}:${node.path}`, name: node.name, path: node.path, isDir: node.isDir, depth })
      if (node.isDir && expanded.value.has(node.path)) {
        walk(node.children, depth + 1)
      }
    }
  }
  walk(tree.value, 0)
  return out
})

function isOpen(path: string) {
  return expanded.value.has(path)
}

function toggleDir(path: string) {
  const next = new Set(expanded.value)
  if (next.has(path)) next.delete(path)
  else next.add(path)
  expanded.value = next
}

function onClick(row: TreeRow) {
  if (row.isDir) {
    toggleDir(row.path)
    return
  }
  emit('select', row.path)
}

function iconClass(row: TreeRow) {
  if (row.isDir) return 'dir'
  const name = row.name.toLowerCase()
  if (name.endsWith('.vue')) return 'vue'
  if (name.endsWith('.css')) return 'css'
  if (name.endsWith('.js') || name.endsWith('.mjs') || name.endsWith('.ts') || name.endsWith('.json')) {
    return 'js'
  }
  if (name.endsWith('.html') || name.endsWith('.htm')) return 'html'
  return 'other'
}
</script>

<template>
  <div class="ft-tree" role="tree" aria-label="工程源码文件树">
    <div v-if="!rows.length" class="ft-empty">暂无文件</div>
    <button
      v-for="row in rows"
      :key="row.key"
      type="button"
      class="ft-row"
      :class="{ dir: row.isDir, active: !row.isDir && row.path === activePath }"
      :style="{ paddingLeft: `${10 + row.depth * 14}px` }"
      role="treeitem"
      :aria-expanded="row.isDir ? isOpen(row.path) : undefined"
      @click="onClick(row)"
    >
      <span class="ft-arrow" :class="{ open: row.isDir && isOpen(row.path) }">
        {{ row.isDir ? (isOpen(row.path) ? '▾' : '▸') : '' }}
      </span>
      <i class="ft-ic" :class="iconClass(row)"></i>
      <span class="ft-name">{{ row.name }}</span>
    </button>
  </div>
</template>
