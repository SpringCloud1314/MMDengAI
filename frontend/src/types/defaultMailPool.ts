export interface DefaultMailPoolConfig {
  id: number;
  name: string;
  mailDomain: string;
  cfMailApiBase: string;
  adminPassword: string;
  jwtToken: string;
  weight: number;
  sortOrder: number;
  enabled: boolean;
  remark?: string;
  createdBy?: number;
  updatedBy?: number;
  createdAt?: string;
  updatedAt?: string;
}

export interface DefaultMailPoolConfigSaveRequest {
  name: string;
  mailDomain: string;
  cfMailApiBase: string;
  adminPassword: string;
  jwtToken: string;
  weight: number;
  sortOrder: number;
  enabled: boolean;
  remark?: string;
}
