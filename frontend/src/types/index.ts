/** API 统一返回结构 */
export interface Result<T> {
  code: number;
  message: string;
  data: T;
}

/** 分页结果 */
export interface PageResult<T> {
  records: T[];
  total: number;
  size: number;
  current: number;
  pages: number;
}

/** 激活 Key */
export interface ActivationKey {
  id: number;
  keyValue: string;
  assignedTo: string | null;
  status: number;
  statusText: string;
  usedBy: number | null;
  usedAt: string | null;
  expiresAt: string | null;
  createdAt: string;
}

/** Key 统计 */
export interface KeyStats {
  total: number;
  available: number;
  used: number;
  revoked: number;
}

/** 生成 Key 请求 */
export interface KeyGenerateRequest {
  count: number;
  assignedTo?: string;
  expireDays?: number;
}
