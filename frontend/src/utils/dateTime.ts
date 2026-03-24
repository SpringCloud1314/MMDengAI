export function parseLocalDateTime(raw: string) {
  const normalized = raw.includes(' ') ? raw.replace(' ', 'T') : raw;
  const match = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?(?:\.\d+)?$/.exec(normalized);
  if (!match) {
    return null;
  }
  const [, y, m, d, hh, mm, ss] = match;
  return new Date(
    Number(y),
    Number(m) - 1,
    Number(d),
    Number(hh),
    Number(mm),
    Number(ss || '0')
  );
}

export function parseDateTime(value?: string | null) {
  if (!value) {
    return null;
  }
  const normalized = value.includes(' ') ? value.replace(' ', 'T') : value;
  let parsed: Date | null = null;
  if (/[zZ]|[+-]\d{2}:?\d{2}$/.test(normalized)) {
    parsed = new Date(normalized);
  } else if (/^\d{4}-\d{2}-\d{2}T/.test(normalized)) {
    parsed = parseLocalDateTime(normalized) || new Date(normalized);
  } else {
    parsed = new Date(value);
  }
  if (!parsed || Number.isNaN(parsed.getTime())) {
    return null;
  }
  return parsed;
}

export function formatDateTime(value?: string | null) {
  if (!value) {
    return '-';
  }
  const parsed = parseDateTime(value);
  if (!parsed) {
    return value;
  }
  return parsed.toLocaleString('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false,
  });
}
