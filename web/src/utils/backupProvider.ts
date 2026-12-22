export type BackupProvider = 'aws' | 'r2' | 'custom'
export type R2Jurisdiction = 'default' | 'eu' | 'fedramp'

export const AWS_REGIONS = [
  { value: 'ap-east-1', label: 'ap-east-1 · Hong Kong' },
  { value: 'ap-east-2', label: 'ap-east-2 · Taipei' },
  { value: 'ap-northeast-1', label: 'ap-northeast-1 · Tokyo' },
  { value: 'ap-northeast-2', label: 'ap-northeast-2 · Seoul' },
  { value: 'ap-northeast-3', label: 'ap-northeast-3 · Osaka' },
  { value: 'ap-southeast-1', label: 'ap-southeast-1 · Singapore' },
  { value: 'ap-southeast-2', label: 'ap-southeast-2 · Sydney' },
  { value: 'ap-south-1', label: 'ap-south-1 · Mumbai' },
  { value: 'us-east-1', label: 'us-east-1 · N. Virginia' },
  { value: 'us-east-2', label: 'us-east-2 · Ohio' },
  { value: 'us-west-1', label: 'us-west-1 · N. California' },
  { value: 'us-west-2', label: 'us-west-2 · Oregon' },
  { value: 'ca-central-1', label: 'ca-central-1 · Canada' },
  { value: 'eu-central-1', label: 'eu-central-1 · Frankfurt' },
  { value: 'eu-west-1', label: 'eu-west-1 · Ireland' },
  { value: 'eu-west-2', label: 'eu-west-2 · London' },
  { value: 'eu-west-3', label: 'eu-west-3 · Paris' },
  { value: 'eu-north-1', label: 'eu-north-1 · Stockholm' },
  { value: 'sa-east-1', label: 'sa-east-1 · São Paulo' },
]

const R2_ENDPOINT =
  /^(?:https:\/\/)?([0-9a-f]{32})(?:\.(eu|fedramp))?\.r2\.cloudflarestorage\.com\/?$/i

/** 解析 R2 Endpoint；带路径或非 R2 地址返回 null */
export function parseR2Endpoint(
  endpoint: string,
): { accountId: string; jurisdiction: R2Jurisdiction } | null {
  const match = R2_ENDPOINT.exec(endpoint.trim())
  if (!match) return null
  return {
    accountId: match[1]!.toLowerCase(),
    jurisdiction: (match[2]?.toLowerCase() as R2Jurisdiction | undefined) ?? 'default',
  }
}

export function buildR2Endpoint(accountId: string, jurisdiction: R2Jurisdiction): string {
  const suffix = jurisdiction === 'default' ? '' : `.${jurisdiction}`
  return `https://${accountId.trim().toLowerCase()}${suffix}.r2.cloudflarestorage.com`
}

export function isR2AccountId(value: string): boolean {
  return /^[0-9a-f]{32}$/i.test(value.trim())
}

/** 仅当快速表单能完整表达该目标时才归为 aws / r2，否则归为 custom，避免保存时丢失设置 */
export function detectProvider(endpoint: string, region: string): BackupProvider {
  if (!endpoint.trim()) return 'aws'
  return region === 'auto' && parseR2Endpoint(endpoint) ? 'r2' : 'custom'
}
