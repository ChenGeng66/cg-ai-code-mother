export type GenerateMode = 'single' | 'multi'

export interface AppInfo {
  id: number
  appName: string
  generateMode: GenerateMode
  createTime?: string | null
  updateTime?: string | null
}

export interface AppFile {
  path: string
  content: string
}

export interface AppDetail extends AppInfo {
  files: AppFile[]
}

/** SSE 事件：阶段状态 */
export interface SseStatus {
  stage: 'GENERATING' | 'VALIDATING' | 'SAVING' | 'RETRY'
  message: string
}

/** SSE 事件：逐字代码增量 */
export interface SseCode {
  path: string
  text: string
}

/** SSE 事件：生成结果 */
export interface SseResult {
  appId: number
  mode: GenerateMode
  summary: string
}

/** SSE 事件：错误 */
export interface SseError {
  code: number
  message: string
}
