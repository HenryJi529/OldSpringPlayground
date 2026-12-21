import { request } from './http'

/** 五类本体节点（与后端 QuestEndpoint.NodeType 一致） */
export type NodeType = 'TABLE' | 'COLUMN' | 'CONCEPT' | 'PROPERTY' | 'ENUM'

/** 六类有向边（与后端 QuestEndpoint.EdgeType 一致） */
export type EdgeType =
  | 'HAS_COLUMN'
  | 'USE_ENUM'
  | 'HAS_PROPERTY'
  | 'REALIZES'
  | 'MAPS_TO'
  | 'IS_A'

/** 图摘要节点：只含类型和名称，不含描述等细节 */
export interface GraphNodeSummary {
  id: string
  type: NodeType
  name: string
}

/** 图摘要边 */
export interface GraphEdgeSummary {
  source: string
  target: string
  type: EdgeType
}

/** GET /demo/quest/graph 的 data */
export interface GraphData {
  nodes: GraphNodeSummary[]
  edges: GraphEdgeSummary[]
}

/**
 * 节点详情：公共字段 + 按子类补充的字段（table→definition/rows，column→unit，enum→mappings）。
 * 描述/别名可能为 null（后端未配置时）。
 */
export interface GraphNodeDetail {
  id: string
  type: NodeType
  name: string
  description?: string | null
  aliases?: string[] | null
  definition?: string | null
  rows?: number | null
  unit?: string | null
  mappings?: Record<string, string> | null
}

/** 拉取整图摘要 */
export function fetchGraph(): Promise<GraphData> {
  return request<GraphData>('/demo/quest/graph')
}

/** 按完整节点 ID 拉取详情（ID 含 `:`/`.`，走 query 参数并编码） */
export function fetchNodeDetail(id: string): Promise<GraphNodeDetail> {
  return request<GraphNodeDetail>(`/demo/quest/node?id=${encodeURIComponent(id)}`)
}

/** GET /demo/quest/search 的 data：命中的五类节点 ID 与未命中关键词 */
export interface SearchIds {
  conceptIds: string[]
  propertyIds: string[]
  tableIds: string[]
  columnIds: string[]
  enumIds: string[]
  unmatchedKeywords: string[]
}

/** 搜索本体子图：逗号分隔关键词 + topK（1~4），返回命中节点 ID 集合 */
export function fetchSearch(keywords: string, topK: number): Promise<SearchIds> {
  return request<SearchIds>(`/demo/quest/search?keywords=${encodeURIComponent(keywords)}&topK=${topK}`)
}
