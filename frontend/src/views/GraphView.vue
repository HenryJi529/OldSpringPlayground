<template>
  <div class="graph-layout">
    <header class="graph-header">
      <div class="graph-title">
        <a-button type="text" size="small" aria-label="返回 AI 问数" title="返回 AI 问数" @click="onBack">
          <ArrowLeftOutlined />
        </a-button>
        <span class="graph-brand">本体图</span>
        <span v-if="nodeCount" class="graph-stats">{{ nodeCount }} 节点 · {{ edgeCount }} 边</span>
      </div>
      <div class="graph-actions">
        <div class="graph-legend">
          <span v-for="item in legend" :key="item.type" class="legend-item">
            <i
              class="legend-dot"
              :style="{ background: item.color, width: item.size + 'px', height: item.size + 'px' }"
              aria-hidden="true"
            />
            {{ item.label }}
          </span>
        </div>
        <a-button size="small" :disabled="!graphReady || expandedTables.length === 0" @click="onCollapseAll">
          全部折叠
        </a-button>
        <a-button size="small" :disabled="!graphReady || expandedTables.length === tableCount" @click="onExpandAll">
          全部展开
        </a-button>
        <a-button size="small" :disabled="!graphReady" @click="onFitView">适应画布</a-button>
      </div>
    </header>

    <div class="graph-search">
      <span class="search-field-label">关键词</span>
      <a-input
        v-model:value="searchKeywords"
        class="search-keywords"
        placeholder="逗号分隔，如：客户号,贷款号"
        aria-label="关键词，逗号分隔，如：客户号,贷款号"
        allow-clear
        :status="searchError ? 'error' : undefined"
        @change="onSearchInputChange"
        @pressEnter="onSearch"
      />
      <span class="search-field-label">模糊匹配个数</span>
      <a-input-number
        v-model:value="searchTopK"
        class="search-topk"
        :min="1"
        :max="4"
        :precision="0"
        aria-label="topK，每关键词最多模糊匹配数量，1 到 4"
      />
      <a-button type="primary" size="small" :loading="searchPhase === 'searching'" :disabled="!graphReady || searchPhase !== 'idle'" @click="onSearch">
        搜索
      </a-button>
      <a-button size="small" :disabled="!searchActive" @click="onResetSearch">重置</a-button>
      <span v-if="searchError" class="search-message search-error" role="alert">{{ searchError }}</span>
      <span v-else-if="searchHint" class="search-message search-hint">{{ searchHint }}</span>
    </div>

    <main class="graph-body">
      <div class="graph-canvas-wrap">
        <div
          ref="containerRef"
          class="graph-canvas"
          role="group"
          aria-label="本体关系图，支持拖拽、缩放和节点选择"
        />

        <div v-if="loading" class="graph-overlay" role="status" aria-live="polite">
          <a-spin size="large" />
          <span class="overlay-text">加载本体图…</span>
        </div>
        <div v-else-if="error" class="graph-overlay">
          <a-result status="error" :title="error">
            <template #extra>
              <a-button type="primary" @click="onRetry">重试</a-button>
            </template>
          </a-result>
        </div>
        <div v-if="searchPhase !== 'idle'" class="graph-searching-badge" role="status" aria-live="polite">
          <a-spin size="small" />
          <span>{{ searchPhase === 'searching' ? '正在搜索…' : '正在更新图…' }}</span>
        </div>
      </div>

      <aside class="detail-sidebar" aria-label="节点详情">
        <div v-if="detailLoading" class="detail-loading" role="status" aria-live="polite">
          <a-spin />
          <span class="overlay-text">加载详情…</span>
        </div>
        <a-alert v-else-if="detailError" type="error" :message="detailError" show-icon />
        <template v-else-if="detail">
          <div class="detail-node-header">
            <div class="detail-node-heading">
              <h2 class="detail-node-title">{{ detail.name }}</h2>
              <span
                class="detail-node-type"
                :style="{
                  color: NODE_COLORS[detail.type],
                  backgroundColor: NODE_COLORS[detail.type] + '14',
                }"
              >
                {{ typeLabel(detail.type) }}
              </span>
            </div>
            <div class="detail-node-id">
              <span class="detail-node-id-label">ID</span>
              <code>{{ detail.id }}</code>
            </div>
          </div>

          <section class="detail-block">
            <h3 class="detail-heading">自身属性</h3>
            <a-descriptions class="node-attributes" :column="1" size="small">
              <a-descriptions-item v-if="detail.description" label="说明">{{ detail.description }}</a-descriptions-item>
              <a-descriptions-item label="别名">
                {{ detail.aliases?.length ? detail.aliases.join('、') : '—' }}
              </a-descriptions-item>
              <a-descriptions-item v-if="detail.rows != null" label="行数">{{ detail.rows }}</a-descriptions-item>
              <a-descriptions-item v-if="detail.unit" label="单位">{{ detail.unit }}</a-descriptions-item>
            </a-descriptions>

            <div v-if="detail.definition" class="detail-section">
              <h4 class="detail-subtitle">表结构定义</h4>
              <pre class="detail-ddl" tabindex="0" aria-label="表结构定义，可滚动查看">{{ detail.definition }}</pre>
            </div>
            <div v-if="detail.mappings" class="detail-section">
              <h4 class="detail-subtitle">码值映射</h4>
              <div v-for="(label, code) in detail.mappings" :key="code" class="mapping-row">
                <code class="mapping-code">{{ code }}</code>
                <span>{{ label }}</span>
              </div>
            </div>
          </section>

          <section class="detail-block">
            <h3 class="detail-heading">关联关系</h3>
            <div v-if="relationGroups.length" class="relation-groups">
              <div v-for="group in relationGroups" :key="group.key" class="relation-group">
                <h4 class="relation-group-title">
                  {{ group.label }} <span class="relation-count">{{ group.nodes.length }}</span>
                </h4>
                <ul class="relation-list">
                  <li v-for="node in group.nodes" :key="node.id" class="relation-item">
                    <i
                      class="legend-dot relation-dot"
                      :style="{ background: NODE_COLORS[node.type] }"
                      aria-hidden="true"
                    />
                    <span class="relation-node-type">{{ typeLabel(node.type) }}</span>
                    <button
                      type="button"
                      class="relation-node-name"
                      :disabled="!graphReady"
                      :title="'在图中聚焦：' + node.name"
                      :aria-label="'在图中聚焦：' + node.name"
                      @click="onRelationNodeClick(node.id)"
                    >
                      {{ node.name }}
                    </button>
                  </li>
                </ul>
              </div>
            </div>
            <div v-else class="relation-empty">暂无关联关系</div>
          </section>
        </template>
        <div v-else class="sidebar-empty">点击节点查看详情</div>
      </aside>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowLeftOutlined } from '@ant-design/icons-vue'
import { Graph } from '@antv/g6'
import type { IElementEvent, NodeData, State } from '@antv/g6'
import { fetchGraph, fetchNodeDetail, fetchSearch } from '../api/graph'
import type { EdgeType, GraphData, GraphNodeDetail, GraphNodeSummary, NodeType } from '../api/graph'

const router = useRouter()

const containerRef = ref<HTMLElement | null>(null)
const loading = ref(true)
const error = ref('')
const nodeCount = ref(0)
const edgeCount = ref(0)
const graphReady = ref(false)

// 当前已展开的表 ID；默认空（即骨架态）。响应式，用于按钮禁用与子图计算。
const expandedTables = ref<string[]>([])
// 表总数，用于「全部展开」按钮的禁用判断。
const tableCount = ref(0)

// 搜索调试：关键词、topK、加载态、错误与提示、是否有生效的搜索结果。
const searchKeywords = ref('')
const searchTopK = ref<number | null>(2)
const searchPhase = ref<'idle' | 'searching' | 'rendering'>('idle')
const searchError = ref('')
const searchHint = ref('')
const searchActive = ref(false)

// G6 实例与完整图数据不进响应式，避免 Vue 深度代理内部对象；生命周期手动管理。
let graph: Graph | null = null
let fullData: GraphData | null = null
let nodeById = new Map<string, GraphNodeSummary>()
// 跟踪最近一次布局，关联聚焦必须等布局停止，否则目标会再次移动。
let renderTask: Promise<boolean> = Promise.resolve(false)
let focusSeq = 0
// 当前搜索命中的节点 ID 集合与搜索前折叠快照（不进响应式，避免 Vue 深代理）。
let matchedIds = new Set<string>()
let expandedBeforeSearch: string[] = []

// 当前渲染使用的节点基准直径/文字大小，随展示节点数动态调整；不进响应式，避免触发 Vue 重渲染。
let baseNodeSize = 26
let labelFontSize = 11

const NODE_COLORS: Record<NodeType, string> = {
  TABLE: '#2a78d6',
  COLUMN: '#1baf7a',
  CONCEPT: '#eb6834',
  PROPERTY: '#6250d6',
  ENUM: '#eda100',
}

// 尺寸表达结构层级：骨架节点与明细节点分别等大，最终直径仍随可见节点数动态缩放。
const NODE_SIZE_RATIOS: Record<NodeType, number> = {
  TABLE: 1.25,
  CONCEPT: 1.25,
  COLUMN: 1,
  ENUM: 0.85,
  PROPERTY: 1,
}

const NODE_TYPE_LABELS: Record<NodeType, string> = {
  TABLE: '表',
  COLUMN: '字段',
  CONCEPT: '概念',
  PROPERTY: '属性',
  ENUM: '码值',
}

const legend = (Object.keys(NODE_TYPE_LABELS) as NodeType[]).map((type) => ({
  type,
  label: NODE_TYPE_LABELS[type],
  color: NODE_COLORS[type],
  size: Math.round(9 * NODE_SIZE_RATIOS[type]),
}))

function typeLabel(type: NodeType): string {
  return NODE_TYPE_LABELS[type] ?? type
}

type RelationDirection = 'incoming' | 'outgoing'

interface RelationGroup {
  key: string
  label: string
  nodes: GraphNodeSummary[]
}

/** 关系标题以当前详情节点为视角；同一边类型的入边和出边需要分别表达。 */
const RELATION_LABELS: Record<EdgeType, Record<RelationDirection, string>> = {
  HAS_PROPERTY: { outgoing: '属性', incoming: '所属概念' },
  HAS_COLUMN: { outgoing: '字段', incoming: '所属表' },
  MAPS_TO: { outgoing: '映射属性', incoming: '物理字段' },
  REALIZES: { outgoing: '概念', incoming: '实现表' },
  USE_ENUM: { outgoing: '使用码值', incoming: '使用字段' },
  IS_A: { outgoing: '父概念', incoming: '子概念' },
}

onMounted(async () => {
  try {
    const data = await fetchGraph()
    await nextTick()
    initGraph(data)
  } catch (e) {
    error.value = (e as Error).message || '加载失败'
  } finally {
    loading.value = false
  }
})

/** 后端摘要 → G6 数据：业务 type 放进 data.category，G6 的 type 只用于内置图形。 */
function toG6Data(data: GraphData) {
  return {
    nodes: data.nodes.map((node) => ({
      id: node.id,
      data: { category: node.type, name: node.name },
    })),
    edges: data.edges.map((edge) => ({
      source: edge.source,
      target: edge.target,
      data: { relation: edge.type },
    })),
  }
}

function initGraph(data: GraphData) {
  const container = containerRef.value
  if (!container) return

  fullData = data
  nodeById = new Map<string, GraphNodeSummary>()
  for (const node of data.nodes) nodeById.set(node.id, node)
  tableCount.value = data.nodes.filter((node) => node.type === 'TABLE').length

  // 按当前展开的表决定可见子图，再据此定节点/文字大小。
  const view = visibleData(data, new Set(expandedTables.value))
  applySizes(view.nodes.length)
  updateCounts(view)

  graph = new Graph({
    container,
    autoResize: true,
    data: toG6Data(view),
    node: {
      type: 'circle',
      style: (data: NodeData) => {
        const type = (data.data?.category ?? 'CONCEPT') as NodeType
        return {
          fill: NODE_COLORS[type],
          labelText: data.data?.name as string,
          labelFill: '#4e5969',
          labelFontSize,
          size: Math.round(Math.min(40, Math.max(12, baseNodeSize * NODE_SIZE_RATIOS[type]))),
          stroke: '#fff',
          lineWidth: 2,
          cursor: 'pointer',
        }
      },
      state: {
        selected: { stroke: '#1677ff', lineWidth: 3 },
        dimmed: { fill: '#e3e7ec', labelFill: '#b0b6be', lineWidth: 1 },
      },
    },
    edge: {
      type: 'line',
      style: { stroke: '#d5dbe3', lineWidth: 1, endArrow: true },
    },
    // 仅收紧视觉距离；动画、迭代和收敛策略保持 G6 默认。
    layout: { type: 'force', linkDistance: 120 },
    behaviors: ['drag-canvas', 'zoom-canvas', 'drag-element', 'click-select'],
  })

  graph.on('node:click', (event: IElementEvent) => {
    onNodeClick(event.target.id)
  })

  const instance = graph
  renderTask = instance
    .render()
    .then(async () => {
      if (graph !== instance) return false
      // 仅首次渲染后适配一次；后续展开/折叠不再自动 fitView，保留用户的缩放/平移。
      await instance.fitView()
      if (graph !== instance) return false
      graphReady.value = true
      return true
    })
    .catch((e: unknown) => {
      if (graph === instance) error.value = (e as Error).message || '渲染失败'
      return false
    })
}

function onFitView() {
  focusSeq++
  searchPhase.value = 'idle'
  graph?.fitView()
}

function pushMap(map: Map<string, string[]>, key: string, value: string) {
  const list = map.get(key)
  if (list) list.push(value)
  else map.set(key, [value])
}

/** 可见子图：骨架(全部 TABLE/CONCEPT) + 每个已展开表的列及其 property/enum；边取两端都可见的。 */
function visibleData(data: GraphData, expanded: Set<string>): GraphData {
  const visible = new Set<string>()
  for (const node of data.nodes) {
    if (node.type === 'TABLE' || node.type === 'CONCEPT') visible.add(node.id)
  }

  const columnsByTable = new Map<string, string[]>()
  const enumsByColumn = new Map<string, string[]>()
  const propsByColumn = new Map<string, string[]>()
  for (const edge of data.edges) {
    if (edge.type === 'HAS_COLUMN') pushMap(columnsByTable, edge.source, edge.target)
    else if (edge.type === 'USE_ENUM') pushMap(enumsByColumn, edge.source, edge.target)
    else if (edge.type === 'MAPS_TO') pushMap(propsByColumn, edge.source, edge.target)
  }

  for (const tableId of expanded) {
    for (const columnId of columnsByTable.get(tableId) ?? []) {
      visible.add(columnId)
      for (const enumId of enumsByColumn.get(columnId) ?? []) visible.add(enumId)
      for (const propId of propsByColumn.get(columnId) ?? []) visible.add(propId)
    }
  }

  return {
    nodes: data.nodes.filter((node) => visible.has(node.id)),
    edges: data.edges.filter((edge) => visible.has(edge.source) && visible.has(edge.target)),
  }
}

/** 节点越多，基准直径与文字越小：基准直径按 1/√count 平滑缩放并夹在 [16,28]，字号随基准直径等比（约 0.42）夹在 [10,12]。
 *  各常数为纯视觉参数，与具体数据集规模无关（数据库增删表后无需改这里）。 */
function sizesForNodeCount(count: number) {
  const size = Math.round(Math.min(28, Math.max(16, 330 / Math.sqrt(Math.max(count, 1)))))
  const labelFontSize = Math.round(Math.min(12, Math.max(10, size * 0.42)))
  return { size, labelFontSize }
}

/** 渲染前，按展示节点数更新 baseNodeSize / labelFontSize。 */
function applySizes(count: number) {
  const sizes = sizesForNodeCount(count)
  baseNodeSize = sizes.size
  labelFontSize = sizes.labelFontSize
}

/** 同步 header 上的节点/边统计为当前可见子图数量。 */
function updateCounts(view: GraphData) {
  nodeCount.value = view.nodes.length
  edgeCount.value = view.edges.length
}

/** 用公开的 setData + render 切换数据子集（展开/折叠），并允许聚焦流程等待布局结束。 */
function applyData(data: GraphData): Promise<boolean> {
  const instance = graph
  if (!instance) return Promise.resolve(false)

  applySizes(data.nodes.length)
  updateCounts(data)
  // 切换子图前停止旧布局，避免力导回调继续更新已移除的节点。
  instance.stopLayout()
  instance.setData(toG6Data(data))
  const task = instance
    .render()
    .then(() => graph === instance)
    .catch((e: unknown) => {
      if (graph === instance) error.value = (e as Error).message || '渲染失败'
      return false
    })
  renderTask = task
  return task
}

/** 用可见子图重渲染，并在存在生效搜索时重放灰显，避免手动展开/折叠后高亮静默消失。 */
async function rerenderView(next: string[]) {
  if (!fullData) return false
  const ok = await applyData(visibleData(fullData, new Set(next)))
  if (ok && searchActive.value) await applySearchDim()
  return ok
}

/** 对当前可见节点应用灰显：命中节点保持原色，其余节点追加 dimmed 状态。 */
async function applySearchDim() {
  const instance = graph
  if (!instance || !fullData) return
  const view = visibleData(fullData, new Set(expandedTables.value))
  const states: Record<string, State[]> = {}
  for (const node of view.nodes) {
    const current = instance.getElementState(node.id).filter((state) => state !== 'dimmed')
    states[node.id] = matchedIds.has(node.id) ? current : [...current, 'dimmed']
  }
  await instance.setElementState(states, false)
}

/** 清除所有节点的 dimmed 状态（重置或兜底清理时用）。 */
async function clearSearchDim() {
  const instance = graph
  if (!instance) return
  const states: Record<string, State[]> = {}
  for (const node of instance.getElementDataByState('node', 'dimmed')) {
    states[node.id] = instance.getElementState(node.id).filter((state) => state !== 'dimmed')
  }
  if (Object.keys(states).length) await instance.setElementState(states, false)
}

interface SearchInput {
  keywords: string[]
  topK: number
}

/** 校验关键词（严格逗号分隔，每项非空）与 topK；通过返回解析结果，否则写入错误提示并返回 null。 */
function validateSearchInput(): SearchInput | null {
  const raw = searchKeywords.value.trim()
  if (!raw) {
    searchError.value = '请输入至少一个关键词'
    return null
  }
  const parts = raw.split(/[,，]/)
  if (parts.some((part) => part.trim() === '')) {
    searchError.value = '关键词需以逗号分隔，且每项不能为空'
    return null
  }
  const topK = searchTopK.value
  if (typeof topK !== 'number' || !Number.isInteger(topK) || topK < 1 || topK > 4) {
    searchError.value = 'topK 需为 1～4 的整数'
    return null
  }
  return { keywords: parts.map((part) => part.trim()), topK }
}

function onSearchInputChange() {
  searchError.value = ''
  searchHint.value = ''
}

async function onSearch() {
  const input = validateSearchInput()
  if (!input) return
  searchError.value = ''
  searchHint.value = ''
  searchPhase.value = 'searching'
  const mySeq = ++focusSeq
  try {
    const res = await fetchSearch(input.keywords.join(','), input.topK)
    if (mySeq !== focusSeq || !graph || !fullData) return
    searchPhase.value = 'rendering'
    matchedIds = new Set([...res.conceptIds, ...res.propertyIds, ...res.tableIds, ...res.columnIds, ...res.enumIds])
    if (!searchActive.value) expandedBeforeSearch = [...expandedTables.value]

    // 自动展开命中表（用户已确认），随后重渲染，再应用灰显（setData 会清空旧状态）。
    // 二次搜索回退到搜索前折叠基线再展开本次命中表（替换而非累加），避免旧结果残留。
    const next = [...new Set([...expandedBeforeSearch, ...res.tableIds])]
    if (next.join(',') !== expandedTables.value.join(',')) {
      expandedTables.value = next
      const ok = await applyData(visibleData(fullData, new Set(next)))
      if (!ok || mySeq !== focusSeq || !graph) return
    }

    await applySearchDim()
    searchActive.value = true
    if (res.unmatchedKeywords.length) searchHint.value = `未命中：${res.unmatchedKeywords.join('、')}`
  } catch (e) {
    if (mySeq === focusSeq) searchError.value = (e as Error).message || '搜索失败'
  } finally {
    if (mySeq === focusSeq) searchPhase.value = 'idle'
  }
}

async function onResetSearch() {
  focusSeq++
  searchPhase.value = 'idle'
  searchError.value = ''
  searchHint.value = ''
  searchKeywords.value = ''
  searchTopK.value = 2
  matchedIds = new Set()

  if (graph && fullData) {
    const prev = expandedBeforeSearch.filter((id) => fullData!.nodes.some((node) => node.id === id))
    if (prev.join(',') !== expandedTables.value.join(',')) {
      expandedTables.value = prev
      const ok = await applyData(visibleData(fullData, new Set(prev)))
      if (!ok || !graph) {
        searchActive.value = false
        return
      }
    }
    await clearSearchDim()
  }
  searchActive.value = false
}

function onCollapseAll() {
  if (!graph || !fullData) return
  focusSeq++
  searchPhase.value = 'idle'
  expandedTables.value = []
  rerenderView([])
}

function onExpandAll() {
  if (!graph || !fullData) return
  focusSeq++
  searchPhase.value = 'idle'
  const all = fullData.nodes.filter((node) => node.type === 'TABLE').map((node) => node.id)
  expandedTables.value = all
  rerenderView(all)
}

function onNodeClick(id: string) {
  focusSeq++
  const type = nodeById.get(id)?.type
  if (type === 'TABLE' && fullData) {
    const next = expandedTables.value.includes(id)
      ? expandedTables.value.filter((t) => t !== id)
      : [...expandedTables.value, id]
    expandedTables.value = next
    rerenderView(next)
  }
  openDetail(id)
}

function isNodeVisible(id: string): boolean {
  if (!fullData) return false
  const view = visibleData(fullData, new Set(expandedTables.value))
  return view.nodes.some((node) => node.id === id)
}

/** 找到一张能把目标带入可见子图的 TABLE；只走实际参与展开规则的反向边。 */
function findRevealingTable(nodeId: string): string | null {
  const target = nodeById.get(nodeId)
  if (!target || !fullData) return null

  let columnId: string | undefined
  if (target.type === 'COLUMN') {
    columnId = nodeId
  } else {
    const edgeType = target.type === 'PROPERTY' ? 'MAPS_TO' : target.type === 'ENUM' ? 'USE_ENUM' : null
    if (!edgeType) return null
    columnId = fullData.edges.find((edge) => edge.type === edgeType && edge.target === nodeId)?.source
  }

  if (!columnId || nodeById.get(columnId)?.type !== 'COLUMN') return null
  const tableId = fullData.edges.find(
    (edge) => edge.type === 'HAS_COLUMN' && edge.target === columnId,
  )?.source
  return tableId && nodeById.get(tableId)?.type === 'TABLE' ? tableId : null
}

async function selectNode(instance: Graph, id: string) {
  const states: Record<string, State[]> = {}
  for (const node of instance.getElementDataByState('node', 'selected')) {
    states[node.id] = instance.getElementState(node.id).filter((state) => state !== 'selected')
  }
  states[id] = [...instance.getElementState(id).filter((state) => state !== 'selected'), 'selected']
  await instance.setElementState(states, false)
}

async function onRelationNodeClick(id: string) {
  const mySeq = ++focusSeq
  const instance = graph
  if (!instance || !fullData || !nodeById.has(id)) return

  // 与画布点击一致，右侧同步切换到目标节点；但 TABLE 不触发展开/折叠切换。
  openDetail(id)

  // PROPERTY / ENUM 可能已通过另一张展开的表可见；只有不可见时才补充最小展开。
  if (!isNodeVisible(id)) {
    const tableId = findRevealingTable(id)
    if (!tableId) return
    const next = expandedTables.value.includes(tableId)
      ? expandedTables.value
      : [...expandedTables.value, tableId]
    expandedTables.value = next
    rerenderView(next)
  }

  // 若等待期间又触发了新渲染，继续等待最新一次，避免布局在聚焦后再次移动目标。
  while (true) {
    const task = renderTask
    const rendered = await task
    if (!rendered || mySeq !== focusSeq || graph !== instance) return
    if (task === renderTask) break
  }

  if (!isNodeVisible(id)) return
  try {
    // 与画布点击一致显示蓝色选中描边，再平移目标至视口中心；保留当前缩放。
    await selectNode(instance, id)
    if (mySeq !== focusSeq || graph !== instance) return
    await instance.focusElement(id)
  } catch (e) {
    if (mySeq === focusSeq && graph === instance) console.warn('定位关联节点失败', e)
  }
}

function onBack() {
  router.push({ name: 'chat' })
}

function onRetry() {
  focusSeq++
  error.value = ''
  loading.value = true
  expandedTables.value = []
  searchActive.value = false
  matchedIds = new Set()
  expandedBeforeSearch = []
  searchError.value = ''
  searchHint.value = ''
  searchKeywords.value = ''
  searchTopK.value = 2
  fetchGraph()
    .then((data) => {
      // 重建前先销毁旧实例，避免同一容器挂多个 canvas。
      graph?.destroy()
      graph = null
      graphReady.value = false
      initGraph(data)
    })
    .catch((e: unknown) => {
      error.value = (e as Error).message || '加载失败'
    })
    .finally(() => {
      loading.value = false
    })
}

onBeforeUnmount(() => {
  seq++
  focusSeq++
  searchActive.value = false
  matchedIds = new Set()
  graph?.destroy()
  graph = null
})

/* ---------- 右侧侧边栏详情 ---------- */

const detail = ref<GraphNodeDetail | null>(null)
const detailLoading = ref(false)
const detailError = ref('')

// 请求序号：连续点击/卸载时让迟到响应失效，避免旧结果覆盖新节点。
let seq = 0

/** 从全量图计算当前节点的一跳关系；不能使用可见子图，否则折叠后会漏掉关联节点。 */
function buildRelationGroups(nodeId: string): RelationGroup[] {
  if (!fullData) return []

  const groups = new Map<string, RelationGroup>()
  for (const edge of fullData.edges) {
    let direction: RelationDirection
    let relatedId: string
    if (edge.source === nodeId) {
      direction = 'outgoing'
      relatedId = edge.target
    } else if (edge.target === nodeId) {
      direction = 'incoming'
      relatedId = edge.source
    } else {
      continue
    }

    const relatedNode = nodeById.get(relatedId)
    if (!relatedNode) continue

    // IS_A 的入边/出边必须分组，才能把子概念和父概念分别展示。
    const key = `${edge.type}:${direction}:${relatedNode.type}`
    let group = groups.get(key)
    if (!group) {
      group = {
        key,
        label: RELATION_LABELS[edge.type]?.[direction] ?? typeLabel(relatedNode.type),
        nodes: [],
      }
      groups.set(key, group)
    }
    if (!group.nodes.some((node) => node.id === relatedNode.id)) group.nodes.push(relatedNode)
  }
  return Array.from(groups.values())
}

// 以通过 seq 校验后的 detail.id 为唯一响应式来源，保证自身属性和关系属于同一节点。
const relationGroups = computed(() =>
  detail.value ? buildRelationGroups(detail.value.id) : [],
)

async function openDetail(id: string) {
  const mySeq = ++seq
  detail.value = null
  detailError.value = ''
  detailLoading.value = true
  try {
    const data = await fetchNodeDetail(id)
    if (mySeq !== seq) return
    detail.value = data
  } catch (e) {
    if (mySeq !== seq) return
    detailError.value = (e as Error).message || '加载失败'
  } finally {
    if (mySeq === seq) detailLoading.value = false
  }
}
</script>

<style scoped>
.graph-layout {
  display: flex;
  flex-direction: column;
  height: 100vh;
  height: 100dvh;
  background: #f7f7f8;
}

.graph-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  box-sizing: border-box;
  min-height: 56px;
  padding: 10px 20px;
  border-bottom: 1px solid #e8ebef;
  background: #fff;
}

.graph-title {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.graph-brand {
  color: #1f2329;
  font-size: 16px;
  font-weight: 600;
  white-space: nowrap;
}

.graph-stats {
  margin-left: 4px;
  color: #666;
  font-size: 12px;
  white-space: nowrap;
}

.graph-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  min-width: 0;
}

.graph-actions :deep(.ant-btn) {
  box-shadow: none;
}

.graph-search {
  display: flex;
  align-items: center;
  gap: 10px;
  box-sizing: border-box;
  padding: 8px 20px;
  border-bottom: 1px solid #e8ebef;
  background: #fff;
}

.graph-search .search-keywords {
  width: 320px;
  max-width: 46vw;
}

.graph-search .search-topk {
  width: 120px;
}

.graph-search .search-field-label {
  margin-right: -4px;
  color: #595959;
  font-size: 12px;
  white-space: nowrap;
}

.search-message {
  min-width: 0;
  font-size: 12px;
  overflow-wrap: anywhere;
}

.search-error {
  color: #cf1322;
}

.search-hint {
  color: #d48806;
}

.graph-legend {
  display: flex;
  align-items: center;
  gap: 14px;
  padding-right: 16px;
  border-right: 1px solid #e8ebef;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: #595959;
  font-size: 12px;
  white-space: nowrap;
}

.legend-dot {
  display: inline-block;
  flex-shrink: 0;
  width: 9px;
  height: 9px;
  border-radius: 50%;
}

.graph-body {
  display: flex;
  flex: 1;
  min-height: 0;
}

.graph-canvas-wrap {
  position: relative;
  flex: 1;
  min-width: 0;
}

.graph-canvas {
  /* G6 会内联 relative；保持绝对定位才能让 autoResize 跟随父容器收缩。 */
  position: absolute !important;
  inset: 0;
}

.graph-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  padding: 24px;
  background: #f7f7f8;
  text-align: center;
}

.graph-searching-badge {
  position: absolute;
  top: 12px;
  right: 12px;
  z-index: 5;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border-radius: 6px;
  background: #fff;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.08);
  font-size: 12px;
  line-height: 1;
  color: #595959;
  pointer-events: none;
}

/* antd 的 Spin 容器带 line-height，图标会随 inline-block 基线偏高；转成 flex 让圆点与文本真正垂直居中。 */
.graph-searching-badge :deep(.ant-spin) {
  display: inline-flex;
  align-items: center;
  line-height: 1;
}

.overlay-text {
  color: #666;
  font-size: 13px;
}

.detail-sidebar {
  box-sizing: border-box;
  width: 380px;
  min-width: 0;
  flex-shrink: 0;
  padding: 20px;
  overflow-y: auto;
  border-left: 1px solid #e8ebef;
  background: #fff;
  scrollbar-color: #d9dee5 transparent;
  scrollbar-width: thin;
}

.detail-node-header {
  margin-bottom: 22px;
}

.detail-node-heading {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
}

.detail-node-title {
  min-width: 0;
  margin: 0;
  color: #1f2329;
  font-size: 18px;
  font-weight: 600;
  line-height: 1.4;
  overflow-wrap: anywhere;
}

.detail-node-type {
  display: inline-flex;
  align-items: center;
  min-height: 22px;
  padding: 1px 8px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
  white-space: nowrap;
}

.detail-node-id {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  min-width: 0;
  margin-top: 7px;
  color: #666;
  font-size: 12px;
  line-height: 1.5;
}

.detail-node-id-label {
  flex-shrink: 0;
  padding-top: 1px;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.04em;
}

.detail-node-id code {
  min-width: 0;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11px;
  overflow-wrap: anywhere;
  user-select: text;
}

.detail-block + .detail-block {
  margin-top: 24px;
  padding-top: 24px;
  border-top: 1px solid #f0f0f0;
}

.detail-heading {
  margin: 0 0 14px;
  color: #262626;
  font-size: 14px;
  font-weight: 600;
}

.node-attributes :deep(.ant-descriptions-item) {
  padding-bottom: 12px;
}

.node-attributes :deep(.ant-descriptions-item-label) {
  min-width: 56px;
  color: #666;
  font-size: 13px;
  line-height: 1.6;
  white-space: nowrap;
}

.node-attributes :deep(.ant-descriptions-item-content) {
  min-width: 0;
  color: #262626;
  line-height: 1.6;
  overflow-wrap: anywhere;
}

.detail-section {
  margin-top: 20px;
}

.detail-subtitle {
  margin: 0 0 8px;
  color: #595959;
  font-size: 13px;
  font-weight: 600;
}

.detail-ddl {
  max-height: 320px;
  margin: 0;
  padding: 12px 14px;
  overflow: auto;
  border: 0;
  border-radius: 6px;
  background: #f6f8fa;
  color: #374151;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
  line-height: 1.65;
  white-space: pre;
}

.detail-ddl:focus-visible {
  outline: 2px solid #91caff;
  outline-offset: 2px;
}

.mapping-row {
  display: grid;
  grid-template-columns: minmax(72px, 96px) minmax(0, 1fr);
  align-items: start;
  gap: 12px;
  padding: 8px 0;
  border-bottom: 1px solid #f5f5f5;
  font-size: 13px;
  line-height: 1.6;
}

.mapping-row:last-child {
  border-bottom: 0;
}

.mapping-row > span {
  min-width: 0;
  color: #434343;
  overflow-wrap: anywhere;
}

.mapping-code {
  min-width: 0;
  padding: 1px 6px;
  border-radius: 4px;
  background: #f5f5f5;
  color: #595959;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
  overflow-wrap: anywhere;
}

.relation-groups {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.relation-group-title {
  display: flex;
  align-items: center;
  gap: 7px;
  margin: 0 0 6px;
  color: #595959;
  font-size: 13px;
  font-weight: 600;
}

.relation-count {
  color: #666;
  font-size: 12px;
  font-weight: 400;
  font-variant-numeric: tabular-nums;
}

.relation-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.relation-item {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  padding: 5px 0;
  font-size: 13px;
  line-height: 20px;
}

.relation-dot,
.relation-node-type {
  flex-shrink: 0;
}

.relation-dot {
  width: 7px;
  height: 7px;
}

.relation-node-type {
  min-width: 24px;
  color: #666;
  font-size: 12px;
}

.relation-node-name {
  flex: 1;
  min-width: 0;
  min-height: 24px;
  padding: 0;
  border: 0;
  background: transparent;
  color: #262626;
  font: inherit;
  text-align: left;
  cursor: pointer;
  overflow-wrap: anywhere;
}

.relation-node-name:hover {
  color: #1677ff;
  text-decoration: underline;
}

.relation-node-name:focus-visible {
  border-radius: 2px;
  outline: 2px solid #1677ff;
  outline-offset: 2px;
  color: #1677ff;
}

.relation-node-name:disabled {
  color: #999;
  cursor: not-allowed;
  text-decoration: none;
}

.relation-empty {
  padding: 12px 0;
  color: #666;
  font-size: 13px;
}

.sidebar-empty,
.detail-loading {
  display: flex;
  box-sizing: border-box;
  align-items: center;
  justify-content: center;
  min-height: 200px;
  padding: 24px;
  color: #666;
  font-size: 13px;
  text-align: center;
}

.detail-loading {
  gap: 10px;
}

.detail-sidebar :deep(.ant-alert) {
  overflow-wrap: anywhere;
}

@media (max-width: 1100px) {
  .graph-header {
    gap: 12px;
    padding-inline: 16px;
  }

  .graph-legend {
    gap: 10px;
    padding-right: 12px;
  }

  .detail-sidebar {
    width: 340px;
    padding: 18px;
  }
}

@media (max-width: 768px) {
  .graph-layout {
    height: auto;
    min-height: 100vh;
    min-height: 100dvh;
  }

  .graph-header {
    flex-direction: column;
    align-items: flex-start;
    gap: 12px;
    padding: 12px 16px;
  }

  .graph-title {
    width: 100%;
  }

  .graph-actions {
    width: 100%;
    flex-wrap: wrap;
    justify-content: flex-start;
    gap: 8px 12px;
  }

  .graph-search {
    flex-wrap: wrap;
    padding: 8px 16px;
  }

  .graph-search .search-keywords {
    flex: 1 1 100%;
    max-width: none;
  }

  .graph-legend {
    order: 2;
    flex: 1 1 100%;
    flex-wrap: wrap;
    gap: 8px 14px;
    padding: 4px 0 0;
    border-right: 0;
  }

  .graph-body {
    display: block;
  }

  .graph-canvas-wrap {
    width: 100%;
    height: 52vh;
    height: 52dvh;
    min-height: 320px;
  }

  .detail-sidebar {
    width: 100%;
    padding: 20px;
    overflow: visible;
    border-top: 1px solid #e8ebef;
    border-left: 0;
  }

  .sidebar-empty,
  .detail-loading {
    min-height: 160px;
  }
}
</style>
