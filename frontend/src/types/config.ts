export interface UserConfigDTO {
  hasCustomConfig: number;
  mailDomain?: string;
  cfMailApiBase?: string;
  adminPasswords?: string;
  jwtToken?: string;
  proxyUrl?: string;
  isMasked?: boolean;
}

export interface ProxyTestResponse {
  ok: boolean;
  ip?: string;
  colo?: string;
  loc?: string;
  ts?: string;
  message?: string;
}
